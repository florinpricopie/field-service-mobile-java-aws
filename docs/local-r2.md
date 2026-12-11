# Local setup with Cloudflare R2

Use this setup to run the API locally against a private R2 bucket. The [quick start](../README.md#run-the-demo) uses S3Mock instead.

## Start the API

Install the Node dependencies, start MongoDB, and seed the demo database from the repository root.

```sh
npm ci
docker compose up -d --wait mongo
npm run seed:demo
```

Create `sam-env.json` in the repository root. Git ignores this file. Generate a value for `JWT_SECRET` with `openssl rand -hex 32`. In both function entries, use the bucket's S3 API endpoint, its name, and credentials scoped to the bucket.

```json
{
  "Parameters": {
    "MONGODB_URI": "mongodb://mongo:27017/field_service_mobile",
    "JWT_SECRET": "<generated secret>"
  },
  "CompleteWorkOrderFunction": {
    "R2_ENDPOINT": "https://<account-id>.r2.cloudflarestorage.com",
    "R2_BUCKET": "<bucket name>",
    "R2_ACCESS_KEY_ID": "<access key ID>",
    "R2_SECRET_ACCESS_KEY": "<secret access key>"
  },
  "ReportPhotoGetFunction": {
    "R2_ENDPOINT": "https://<account-id>.r2.cloudflarestorage.com",
    "R2_BUCKET": "<bucket name>",
    "R2_ACCESS_KEY_ID": "<access key ID>",
    "R2_SECRET_ACCESS_KEY": "<secret access key>"
  }
}
```

Set `architecture=x86_64` for Intel and AMD hosts.

```sh
architecture=arm64
sam build --parameter-overrides "LambdaArchitecture=$architecture"
sam local start-api --docker-network field-service-java-local --env-vars sam-env.json \
  --parameter-overrides "LambdaArchitecture=$architecture"
```

## Start Expo

Start Expo in a second terminal. Use `http://127.0.0.1:3000` for the iOS simulator or `http://10.0.2.2:3000` for the Android emulator.

```sh
EXPO_PUBLIC_API_URL=http://127.0.0.1:3000 npm run dev:mobile -- --go
```

Press `i` to open the iOS simulator or `a` to open the Android emulator.
