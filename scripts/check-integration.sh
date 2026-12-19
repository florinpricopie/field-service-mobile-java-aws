#!/usr/bin/env bash
set -euo pipefail

export TEST_API_URL=http://127.0.0.1:3001
export TEST_MONGO_URI=mongodb://127.0.0.1:27018/field_service_reports_test
export TEST_SAM_ENV_FILE=scripts/sam-test-env.json

template=${1:-.aws-sam/build/template.yaml}
architecture=${SAM_LAMBDA_ARCHITECTURE:-arm64}
sam_log=$(mktemp)
sam_pid=''

cleanup() {
  local status=$?
  if [[ -n "$sam_pid" ]]; then
    kill "$sam_pid" 2>/dev/null || true
    wait "$sam_pid" 2>/dev/null || true
  fi
  if (( status != 0 )); then
    cat "$sam_log"
  fi
  rm -f "$sam_log"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

curl --silent --show-error --fail --max-time 3 --retry 15 --retry-all-errors --retry-delay 1 \
  'http://127.0.0.1:19090/field-service-test-reports?list-type=2' >/dev/null
npm run test:migrations
MONGODB_URI="$TEST_MONGO_URI" npm run seed:demo

sam local start-api --template "$template" --port 3001 --docker-network field-service-java-local \
  --env-vars "$TEST_SAM_ENV_FILE" --parameter-overrides "LambdaArchitecture=$architecture" >"$sam_log" 2>&1 &
sam_pid=$!

for attempt in {1..30}; do
  if ! kill -0 "$sam_pid" 2>/dev/null; then
    echo 'SAM local exited before it was ready.' >&2
    exit 1
  fi
  if grep -Fq "Running on $TEST_API_URL" "$sam_log" && curl --silent --fail --max-time 20 "$TEST_API_URL/health" >/dev/null; then
    npm run test:login
    npm run test:workflow
    npm run test:reports
    exit 0
  fi
  sleep 1
done

echo 'SAM local did not become ready.' >&2
exit 1
