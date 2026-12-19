# Local development

Use Node.js 24.3 or later in the 24.x series, Java 21, Maven, AWS SAM CLI and Docker with the Compose plugin. Start Docker and install Expo Go for SDK 58 on an iOS simulator or Android emulator. The Android emulator requires the Android SDK and `adb`. The iOS simulator requires macOS and Xcode. [Mobile testing prerequisites](mobile-testing.md#maestro-with-expo-go)

Run the commands below from the repository root.

## Run the demo

```sh
npm ci --ignore-scripts
npm run start:demo
```

The demo starts MongoDB and S3Mock, seeds `field_service_local_demo`, builds the root SAM template and starts Expo Go. It defaults to iOS on macOS and Android on Linux. Use `npm run start:demo -- --android` for Android on macOS. Set `DEMO_API_PORT` when port `3000` is in use. MongoDB is available on host port `27018`, and S3Mock is available on host port `19090`.

Sign in with **Manager demo** to claim a request and assign it to Alex. Sign out and choose **Technician demo** to start the assigned job and submit a report. **Attach demo photo** is available in the development bundle for simulators without a camera. Reopen the job to view the saved report and photo.

Press Ctrl+C to stop Expo and SAM. The demo keeps its Compose services and volumes available for later runs. Seeding preserves existing work progress. [Demo runner](../scripts/start-demo.sh) · [Demo seed](../scripts/seed-demo.ts)

## Run the app against an existing API

Set `EXPO_PUBLIC_API_URL` to the API origin, with the port if needed. The app supplies the `/api/v1` path. `EXPO_PUBLIC_*` values are part of the client bundle, so use them for public configuration.

| Target | Local API origin on the default port |
| --- | --- |
| iOS simulator | `http://127.0.0.1:3000` |
| Android emulator | `http://10.0.2.2:3000` |
| Physical device on the same network | `http://<computer-lan-ip>:3000` |

Set the value in `apps/mobile/.env` or pass it when starting Metro. For a physical device, the API must listen on an address the device can reach.

```sh
EXPO_PUBLIC_API_URL=http://127.0.0.1:3000 npm run dev:mobile -- --go
```

Press `i` or `a` in Metro to open the corresponding simulator or emulator. On a physical device, scan the Expo QR code. [Environment example](../apps/mobile/.env.example)

## Initialize or upgrade MongoDB

Install the Node dependencies, start the local MongoDB service and apply the database migrations before starting the API.

```sh
npm ci --ignore-scripts
docker compose up -d --wait mongo
MONGODB_URI=mongodb://127.0.0.1:27018/field_service_mobile npm run db:migrate
```

The migration CLI reads the URI from `MONGODB_URI` in the process environment and requires the target database in the URI path. For a database that requires credentials, supply the variable through your environment or deployment secret store. The same entry point is available as `node scripts/migrate-db.ts`.

Version 1 creates the existing five application indexes, including the unique user email index. MongoDB records completed versions and their names in `schemaMigrations`. Run migrations serially against each target database. Each migration must use idempotent operations so a rerun can complete after a partial failure. The runner records a version after all its operations succeed and rejects a conflicting name for a recorded version. A failed index build leaves existing records and any earlier successful index builds in place. Resolve the reported conflict and rerun the same command. [Migration runner](../scripts/migrations.ts)

The migration command works on an empty database or an existing seeded database. To add demo accounts and work orders, run the optional seed. It applies pending migrations first, including when invoked directly as `node scripts/seed-demo.ts` with `MONGODB_URI` set.

```sh
MONGODB_URI=mongodb://127.0.0.1:27018/field_service_mobile npm run seed:demo
```

## Local API configuration

The local SAM build uses `LambdaArchitecture=arm64` on ARM64 hosts and `LambdaArchitecture=x86_64` on Intel or AMD hosts. Use the same architecture for the build and the local API launch.

For a manual SAM launch, pass a local `sam-env.json` with `--env-vars`. Put `MONGODB_URI` and `JWT_SECRET` under `Parameters`. The MongoDB URI must name a database. With the provided Compose services, use `mongo:27017` in the Lambda URI and pass `--docker-network field-service-java-local` to SAM.

Set `R2_ENDPOINT`, `R2_BUCKET`, `R2_ACCESS_KEY_ID` and `R2_SECRET_ACCESS_KEY` in the `WorkOrderFunction` section. When storage is reachable only from Docker, set `R2_PRESIGN_ENDPOINT` on `WorkOrderFunction` to the storage origin reachable from the client. For local S3Mock, use `http://s3mock:9090` for storage and `http://127.0.0.1:19090` on iOS or `http://10.0.2.2:19090` on Android for signing. A physical device can use an HTTPS storage origin reachable from the device. Keep credentials and the JWT secret in the local environment file. [Root SAM template](../template.yaml) · [S3Mock test configuration](../scripts/sam-test-env.json)

```sh
export SAM_LAMBDA_ARCHITECTURE=arm64
sam build --parameter-overrides "LambdaArchitecture=$SAM_LAMBDA_ARCHITECTURE"
sam local start-api --docker-network field-service-java-local --env-vars sam-env.json \
  --parameter-overrides "LambdaArchitecture=$SAM_LAMBDA_ARCHITECTURE"
```

In this example, the Lambda URI in `sam-env.json` is `mongodb://mongo:27017/field_service_mobile`. Run the matching mobile client and SAM build together so both use the same signed-photo contract.

## Existing demo data

The seed has compatibility updates for three work orders with their original Romanian text and for seeded technicians and orders without a company. Fresh databases receive the current values directly. A seed rerun still uses those updates for matching records in persisted demo volumes. [Demo seed](../scripts/seed-demo.ts)

The demo account backfill matches a missing role or an explicit `technician` role. A seeded account with an explicitly null role can sign in as a legacy technician, while the dispatch roster requires an explicit technician role and a company match. This matters when reusing an older local database. [Access rules](decisions/0002-work-order-lifecycle-and-access.md)

## Checks

| Command | Coverage |
| --- | --- |
| `npm run lint` | Mobile ESLint and feature import boundaries |
| `npm run typecheck` | TypeScript for the mobile app and its tests |
| `npm run test:mobile` | Mobile unit and integration tests in Jest |
| `mvn -f apps/api/pom.xml verify` | Java unit, handler invocation and ArchUnit checks |
| `mvn -B -ntp -f apps/api/pom.xml -Pintegration-tests clean verify` | Java checks plus operation and focused repository tests on MongoDB with Testcontainers |
| `sam validate --lint --template-file template.yaml` | Root SAM template validation |
| `sam build --parameter-overrides "LambdaArchitecture=$SAM_LAMBDA_ARCHITECTURE"` | Lambda build for the selected architecture |
| `npm run test:migrations` | Migration, upgrade, rerun and failure cases in temporary databases on MongoDB |
| `bash scripts/check-integration.sh` | MongoDB migration tests and 19 HTTP cases against SAM, MongoDB and S3Mock after service setup |
| `npm run test:e2e` | The manager-to-technician flow on a simulator or emulator |

For the migration suite alone, start MongoDB with `docker compose up -d --wait mongo` and run `npm run test:migrations`. The suite defaults to the Compose MongoDB on port `27018`. Set `TEST_MONGO_URI` to use another test server where the suite can create and drop its temporary databases.

See the test guides for service setup, the backend compatibility comparison, device selection and CI. [Java testing](java-testing.md) · [Mobile testing](mobile-testing.md)
