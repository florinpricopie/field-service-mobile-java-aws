#!/usr/bin/env bash
set -euo pipefail

cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.."

usage() {
  echo 'Usage: npm run start:demo -- [--ios|--android]'
  echo 'Set DEMO_API_PORT to use a host port other than 3000.'
}

case "${1:-}" in
  -h|--help) usage; exit 0 ;;
  --ios|--android) platform=$1 ;;
  '')
    platform=--android
    if [[ $(uname -s) == Darwin ]]; then platform=--ios; fi
    ;;
  *) usage >&2; exit 1 ;;
esac
if (( $# > 1 )); then usage >&2; exit 1; fi
if [[ $platform == --ios && $(uname -s) != Darwin ]]; then
  echo 'The iOS simulator requires macOS and Xcode.' >&2
  exit 1
fi

for tool in node npm mvn sam docker curl; do
  if ! command -v "$tool" >/dev/null; then
    echo "Missing $tool. See the prerequisites in README.md." >&2
    exit 1
  fi
done
node --input-type=module -e '
  const [major, minor] = process.versions.node.split(".").map(Number);
  if (major !== 24 || minor < 3) throw new Error("Node.js 24.3 or later in the 24.x series is required.");
'
docker compose version >/dev/null
docker info --format '{{.ServerVersion}}' >/dev/null

api_port=${DEMO_API_PORT:-3000}
if ! [[ $api_port =~ ^[1-9][0-9]{0,4}$ ]] || (( api_port > 65535 )); then
  echo 'DEMO_API_PORT must be a port number from 1 to 65535.' >&2
  exit 1
fi
client_host=127.0.0.1
if [[ $platform == --android ]]; then client_host=10.0.2.2; fi
case "$(uname -m)" in
  arm64|aarch64) architecture=arm64 ;;
  x86_64|amd64) architecture=x86_64 ;;
  *) echo 'The local demo requires an ARM64 or x86-64 host.' >&2; exit 1 ;;
esac

node --input-type=module - "$api_port" <<'NODE'
import { createServer } from 'node:net';
const port = Number(process.argv[2]);
const socket = createServer();
socket.once('error', error => {
  console.error(`Cannot use port ${port} (${error.code}). Set DEMO_API_PORT to a free port.`);
  process.exitCode = 1;
});
socket.listen(port, '127.0.0.1', () => socket.close());
NODE

if [[ ! -x node_modules/.bin/expo || package-lock.json -nt node_modules/.package-lock.json ]]; then
  npm ci
fi

docker compose -f compose.yaml -f compose.test.yaml up -d --wait mongo s3mock
curl --silent --show-error --fail --max-time 3 --retry 15 --retry-all-errors --retry-delay 1 \
  'http://127.0.0.1:19090/field-service-demo-reports?list-type=2' >/dev/null
MONGODB_URI=mongodb://127.0.0.1:27018/field_service_local_demo npm run seed:demo

demo_dir=.aws-sam/demo
mkdir -p "$demo_dir"
run_dir=$(mktemp -d "$demo_dir/run.XXXXXX")
sam_env=$run_dir/env.json
sam_log=$run_dir/sam.log
sam_pid=''
cleanup() {
  local status=$?
  if [[ -n "$sam_pid" ]]; then
    kill "$sam_pid" 2>/dev/null || true
    wait "$sam_pid" 2>/dev/null || true
  fi
  if (( status != 0 && status != 130 && status != 143 )) && [[ -f $sam_log ]]; then
    cat "$sam_log"
  fi
  rm -f -- "$sam_env" "$sam_log"
  rmdir -- "$run_dir"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

node --input-type=module - "$demo_dir/jwt-secret" "$sam_env" "$client_host" <<'NODE'
import { randomBytes } from 'node:crypto';
import { readFileSync, writeFileSync } from 'node:fs';
const [secretPath, configPath, host] = process.argv.slice(2);
try {
  writeFileSync(secretPath, randomBytes(32).toString('hex'), { mode: 0o600, flag: 'wx' });
} catch (error) {
  if (error.code !== 'EEXIST') throw error;
}
const storage = {
  R2_ENDPOINT: 'http://s3mock:9090',
  R2_BUCKET: 'field-service-demo-reports',
  R2_ACCESS_KEY_ID: 'local-demo',
  R2_SECRET_ACCESS_KEY: 'local-demo',
};
const config = {
  Parameters: {
    MONGODB_URI: 'mongodb://mongo:27017/field_service_local_demo',
    JWT_SECRET: readFileSync(secretPath, 'utf8'),
  },
  CompleteWorkOrderFunction: storage,
  ReportPhotoGetFunction: { ...storage, R2_PRESIGN_ENDPOINT: `http://${host}:19090` },
};
writeFileSync(configPath, JSON.stringify(config), { mode: 0o600, flag: 'wx' });
NODE

export SAM_CLI_TELEMETRY=${SAM_CLI_TELEMETRY:-0}
export AWS_DEFAULT_REGION=${AWS_DEFAULT_REGION:-us-east-1}
export AWS_EC2_METADATA_DISABLED=true
sam build --cached --cache-dir "$demo_dir/cache" --build-dir "$demo_dir/build" \
  --parameter-overrides "LambdaArchitecture=$architecture"
sam local start-api --template "$demo_dir/build/template.yaml" --port "$api_port" \
  --docker-network field-service-java-local --env-vars "$sam_env" \
  --parameter-overrides "LambdaArchitecture=$architecture" >"$sam_log" 2>&1 &
sam_pid=$!

api_url=http://127.0.0.1:$api_port
for attempt in {1..30}; do
  if ! kill -0 "$sam_pid" 2>/dev/null; then
    echo 'SAM local exited before it was ready.' >&2
    exit 1
  fi
  if grep -Fq "Running on $api_url" "$sam_log" && curl --silent --fail --max-time 20 "$api_url/health" >/dev/null; then
    echo "Demo API ready at $api_url. Starting Expo."
    EXPO_PUBLIC_API_URL="http://$client_host:$api_port" npm run dev:mobile -- --go --localhost "$platform"
    exit 0
  fi
  sleep 1
done

echo 'SAM local did not become ready.' >&2
exit 1
