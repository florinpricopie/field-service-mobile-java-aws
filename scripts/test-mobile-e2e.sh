#!/usr/bin/env bash
set -euo pipefail

cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.."
repo=$(pwd -P)

fail() {
  echo "$*" >&2
  exit 1
}

usage() {
  echo 'Usage: npm run test:e2e -- [--ios|--android]'
  echo 'Defaults to iOS on macOS and Android on Linux.'
  echo 'See docs/mobile-testing.md for prerequisites and device selection.'
}

if (( $# > 1 )); then usage >&2; exit 1; fi
case "${1:-}" in
  -h|--help) usage; exit 0 ;;
  --ios) platform=ios ;;
  --android) platform=android ;;
  '')
    platform=android
    if [[ $(uname -s) == Darwin ]]; then platform=ios; fi
    ;;
  *) usage >&2; exit 1 ;;
esac

for tool in node mvn sam docker curl maestro; do
  command -v "$tool" >/dev/null || fail "Missing $tool. See docs/mobile-testing.md."
done
node -e 'const [major, minor] = process.versions.node.split(".").map(Number);
  if (major !== 24 || minor < 3) throw new Error("Node 24.3 or later in the 24.x series is required.");'
[[ -f node_modules/expo/bin/cli && -d node_modules/mongodb ]] || fail 'Run npm ci from the repository root first.'
maven_version=$(mvn -version)
[[ $maven_version =~ Java[[:space:]]version:[[:space:]]21([.,]|[[:space:]]|$) ]] || fail 'Maven must use Java 21.'
maestro_version=$(MAESTRO_CLI_NO_ANALYTICS=1 maestro --version)
[[ $maestro_version =~ (^|[[:space:]])2\.14\.0([[:space:]]|$) ]] || fail 'Install Maestro CLI 2.14.0.'
docker info --format '{{.ServerVersion}}' >/dev/null
docker compose version >/dev/null
case "$(uname -m)" in
  arm64|aarch64) architecture=arm64 ;;
  x86_64|amd64) architecture=x86_64 ;;
  *) fail 'SAM local needs an ARM64 or x86-64 Docker host.' ;;
esac

if [[ $platform == ios ]]; then
  [[ $(uname -s) == Darwin ]] || fail 'The iOS simulator requires macOS and Xcode.'
  app_id=host.exp.Exponent
  client_host=127.0.0.1
  device=$(xcrun simctl list devices booted --json | node --input-type=module -e '
    import { readFileSync } from "node:fs";
    const wanted = process.env.E2E_DEVICE;
    const devices = Object.values(JSON.parse(readFileSync(0, "utf8")).devices).flat();
    const matches = devices.filter((d) => d.state === "Booted" &&
      (wanted ? d.udid === wanted : d.name === "iPhone 17 Pro"));
    if (matches.length !== 1) {
      console.error("Boot an iPhone 17 Pro or set E2E_DEVICE to the UDID of a booted simulator.");
      process.exit(1);
    }
    console.log(matches[0].udid);
  ')
  expo_app=$(xcrun simctl get_app_container "$device" "$app_id" app) || fail 'Install Expo Go 58 on the selected simulator.'
  expo_version=$(/usr/libexec/PlistBuddy -c 'Print CFBundleShortVersionString' "$expo_app/Info.plist")
else
  command -v adb >/dev/null || fail 'Install Android SDK platform-tools and boot an Android emulator.'
  app_id=host.exp.exponent
  client_host=10.0.2.2
  device=${E2E_DEVICE:-${ANDROID_SERIAL:-}}
  if [[ -z "$device" ]]; then
    devices=$(adb devices | awk '$1 ~ /^emulator-[0-9]+$/ && $2 == "device" { print $1 }')
    [[ $devices =~ ^emulator-[0-9]+$ ]] || fail 'Boot a single Android emulator or set E2E_DEVICE to its serial.'
    device=$devices
  fi
  [[ $device =~ ^emulator-[0-9]+$ ]] || fail 'Android E2E requires an emulator serial.'
  [[ $(adb -s "$device" shell getprop sys.boot_completed | tr -d '\r') == 1 ]] || fail 'Wait for the Android emulator to finish booting.'
  expo_version=$(adb -s "$device" shell dumpsys package "$app_id" | awk -F= '/versionName=/ && !seen++ {gsub(/\r/, "", $2); print $2}')
fi
[[ $expo_version =~ ^58\.[0-9]+\.[0-9]+ ]] || fail "Expo Go 58 is required on $device (found ${expo_version:-none})."

temp_root=${TMPDIR:-/tmp}
artifacts_root=${E2E_ARTIFACTS_DIR:-$temp_root}
mkdir -p -- "$artifacts_root"
artifacts=$(mktemp -d "${artifacts_root%/}/field-service-e2e-results.XXXXXXXX")
artifacts=$(cd "$artifacts" && pwd -P)
run_dir=$(mktemp -d "${temp_root%/}/field-service-e2e.XXXXXXXX")
run_dir=$(cd "$run_dir" && pwd -P)

run_id=$(node --input-type=module -e 'import { randomBytes } from "node:crypto"; console.log(randomBytes(8).toString("hex"));')
export E2E_PROJECT="field-service-e2e-$run_id"
export E2E_BUCKET="field-service-e2e-$run_id"
database="field_service_e2e_$run_id"
compose=(docker compose --env-file "$run_dir/compose.env" -p "$E2E_PROJECT"
  -f compose.yaml -f compose.test.yaml -f scripts/compose.e2e.yaml)
services_started=false
sam_pid=''
metro_pid=''

cleanup() {
  local status=$? cleanup_failed=false lambdas
  trap '' INT TERM
  for pid in "$metro_pid" "$sam_pid"; do
    if [[ -n "$pid" ]]; then
      kill "$pid" 2>/dev/null || true
      wait "$pid" 2>/dev/null || true
    fi
  done
  if [[ $services_started == true ]]; then
    "${compose[@]}" logs --no-color >"$artifacts/services.log" 2>&1 || true
    # A cancelled SAM request can leave its Lambda container on this run's network.
    if lambdas=$(docker ps -aq --filter "network=$E2E_PROJECT" --filter "label=sam.cli.container.type=lambda"); then
      if [[ -n "$lambdas" ]]; then
        while IFS= read -r container; do
          docker rm -f "$container" >/dev/null || cleanup_failed=true
        done <<< "$lambdas"
      fi
    else
      cleanup_failed=true
    fi
    "${compose[@]}" down --volumes || cleanup_failed=true
  fi
  rm -rf -- "$run_dir" || cleanup_failed=true
  echo "Mobile E2E artifacts: $artifacts"
  if [[ $cleanup_failed == true ]]; then
    echo "Cleanup failed for E2E project $E2E_PROJECT." >&2
    if (( status == 0 )); then status=1; fi
  fi
  exit "$status"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
: >"$run_dir/compose.env"

"${compose[@]}" config --quiet || fail 'The E2E overrides require Docker Compose 2.24.4 or newer.'
services_started=true
"${compose[@]}" up -d --wait --wait-timeout 120 mongo s3mock
mongo_address=$("${compose[@]}" port mongo 27017)
s3_address=$("${compose[@]}" port s3mock 9090)
curl -fsS --noproxy '*' --max-time 5 --retry 20 --retry-delay 1 --retry-all-errors \
  "http://$s3_address/$E2E_BUCKET?list-type=2" >/dev/null
MONGODB_URI="mongodb://$mongo_address/$database" node scripts/seed-demo.ts

read -r api_port metro_port < <(node --input-type=module <<'JS'
import { createServer } from 'node:net';
import { once } from 'node:events';
const servers = [createServer().listen(0, '127.0.0.1'), createServer().listen(0, '127.0.0.1')];
await Promise.all(servers.map((server) => once(server, 'listening')));
console.log(servers.map((server) => server.address().port).join(' '));
servers.forEach((server) => server.close());
JS
)

node --input-type=module - "$run_dir/sam-env.json" "$database" "$client_host" "${s3_address##*:}" <<'JS'
import { randomBytes } from 'node:crypto';
import { writeFileSync } from 'node:fs';
const [file, database, host, port] = process.argv.slice(2);
const storage = {
  R2_ENDPOINT: 'http://s3mock:9090',
  R2_BUCKET: process.env.E2E_BUCKET,
  R2_ACCESS_KEY_ID: 'local-e2e',
  R2_SECRET_ACCESS_KEY: 'local-e2e',
};
writeFileSync(file, JSON.stringify({
  Parameters: {
    MONGODB_URI: `mongodb://mongo:27017/${database}`,
    JWT_SECRET: randomBytes(32).toString('hex'),
  },
  WorkOrderFunction: { ...storage, R2_PRESIGN_ENDPOINT: `http://${host}:${port}` },
}), { mode: 0o600, flag: 'wx' });
JS

printf 'version = 0.1\n' >"$run_dir/samconfig.toml"
unset AWS_PROFILE AWS_DEFAULT_PROFILE AWS_SESSION_TOKEN AWS_SECURITY_TOKEN
export SAM_CLI_TELEMETRY=0 AWS_DEFAULT_REGION=us-east-1 AWS_REGION=us-east-1 AWS_EC2_METADATA_DISABLED=true
export AWS_ACCESS_KEY_ID=local-e2e AWS_SECRET_ACCESS_KEY=local-e2e
export AWS_CONFIG_FILE="$run_dir/aws-config" AWS_SHARED_CREDENTIALS_FILE="$run_dir/aws-credentials"
sam build --config-file "$run_dir/samconfig.toml" --template-file "$repo/template.yaml" --build-dir "$run_dir/build" \
  --parameter-overrides "LambdaArchitecture=$architecture" >"$artifacts/sam-build.log" 2>&1 ||
  fail "SAM build failed. See $artifacts/sam-build.log."
sam local start-api --config-file "$run_dir/samconfig.toml" --template "$run_dir/build/template.yaml" \
  --host 127.0.0.1 --port "$api_port" --docker-network "$E2E_PROJECT" \
  --env-vars "$run_dir/sam-env.json" --parameter-overrides "LambdaArchitecture=$architecture" \
  >"$artifacts/sam.log" 2>&1 &
sam_pid=$!

wait_ready() {
  local name=$1 pid=$2 url=$3 log=$4 marker=$5 attempt
  for (( attempt=0; attempt<60; attempt++ )); do
    kill -0 "$pid" 2>/dev/null || fail "$name exited before it was ready. See $log."
    if grep -Fq -- "$marker" "$log" && curl -fsS --noproxy '*' --max-time 15 "$url" >/dev/null 2>&1; then
      return
    fi
    sleep 1
  done
  fail "$name did not become ready. See $log."
}
wait_ready SAM "$sam_pid" "http://127.0.0.1:$api_port/health" "$artifacts/sam.log" "Running on http://127.0.0.1:$api_port"

# A fresh Expo project directory isolates CLI caches and the Expo Go secure-store scope.
mobile="$run_dir/mobile"
mkdir -p "$mobile" "$run_dir/metro-tmp"
cp -R apps/mobile/src "$mobile/src"
cp apps/mobile/tsconfig.json "$mobile/"
ln -s "$repo/node_modules" "$mobile/node_modules"
node --input-type=module - "$mobile" <<'JS'
import { readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
const project = process.argv[2];
const config = JSON.parse(readFileSync('apps/mobile/app.json', 'utf8'));
config.expo.slug = process.env.E2E_PROJECT;
writeFileSync(join(project, 'app.json'), JSON.stringify(config));

// Keep the manifest's bundle path inside the temporary project.
const pkg = JSON.parse(readFileSync('apps/mobile/package.json', 'utf8'));
writeFileSync(join(project, 'index.js'), `import ${JSON.stringify(pkg.main)};\n`);
writeFileSync(join(project, 'package.json'), JSON.stringify({ ...pkg, main: './index.js' }));
JS
cat >"$mobile/metro.config.cjs" <<'JS'
const { realpathSync } = require('node:fs');
const { join } = require('node:path');
const { getDefaultConfig } = require('expo/metro-config');
const config = getDefaultConfig(__dirname);
const dependencies = realpathSync(join(__dirname, 'node_modules'));
config.watchFolders.push(dependencies);
config.resolver.nodeModulesPaths = [dependencies, ...config.resolver.nodeModulesPaths];
module.exports = config;
JS

echo "Starting Expo Go E2E for $platform on $device."
(
  cd "$mobile"
  export CI=1 EXPO_OFFLINE=1 EXPO_NO_TELEMETRY=1 EXPO_NO_DOTENV=1 EXPO_NO_TYPESCRIPT_SETUP=1 EXPO_NO_DEV_MENU=1
  export __UNSAFE_EXPO_HOME_DIRECTORY="$run_dir/expo-home" TMPDIR="$run_dir/metro-tmp"
  export EXPO_PUBLIC_API_URL="http://$client_host:$api_port" EXPO_PACKAGER_PROXY_URL="http://$client_host:$metro_port"
  unset EXPO_TOKEN
  exec node "$repo/node_modules/expo/bin/cli" start --go --localhost --port "$metro_port"
) >"$artifacts/metro.log" 2>&1 &
metro_pid=$!
wait_ready Metro "$metro_pid" "http://127.0.0.1:$metro_port/status" "$artifacts/metro.log" 'Waiting on '

launch_url="exp://$client_host:$metro_port?__expo_disable_onboarding=1&__expo_disable_fab=1&__expo_disable_auto_launch=1"
MAESTRO_CLI_NO_ANALYTICS=1 maestro --platform "$platform" --device "$device" test \
  --format JUNIT --output "$artifacts/maestro.xml" \
  --test-output-dir "$artifacts" --debug-output "$artifacts/maestro-debug" \
  -e "EXPO_GO_APP_ID=$app_id" -e "EXPO_GO_URL=$launch_url" \
  .maestro/manager-to-technician.yml
