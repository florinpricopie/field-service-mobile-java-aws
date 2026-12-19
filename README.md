# Field Service Mobile · Java on AWS

An Expo app for dispatching field service requests and completing work orders. Managers claim requests and assign technicians. Technicians start work and submit a report with a note and photo.

- [Mobile app](apps/mobile) · Expo and React Native.
- [API](apps/api) · Java 21 Lambda functions behind an API Gateway HTTP API. MongoDB stores work orders and reports. Cloudflare R2 stores report photos, which the API serves through short-lived signed URLs.

## Hexagonal architecture

One Java 21 Maven project serves six Lambda entry points. The `auth`, `company`, `technician` and `workorders` modules group operations by feature. HTTP handlers invoke inbound interfaces. MongoDB, R2, JWT and scrypt adapters implement application-owned outbound ports. [LambdaComposition](apps/api/src/main/java/io/fieldservice/api/composition/LambdaComposition.java) connects them through constructors.

[Package map and dependency diagrams](docs/architecture.md#java-boundaries) · [Architecture decision](docs/decisions/0007-hexagonal-boundaries.md) · [Java tests](docs/java-testing.md)

[Report completion](docs/architecture.md#completing-a-report) illustrates the failure policy. The command uploads a unique photo before the conditional MongoDB update. It deletes the photo on a confirmed write miss and retains it if the outcome is uncertain. A committed report can issue a fresh signed URL on the next authorized read.

## Run the demo

Install Node.js 24 (24.3 or later), Java 21, Maven, AWS SAM CLI, and Docker with Compose. Start Docker and set up Expo Go for SDK 58 on an iOS simulator or Android emulator. The iOS simulator requires macOS and Xcode.

Run this command from the repository root.

```sh
npm run start:demo
```

The launcher installs Node dependencies, starts MongoDB and S3Mock, seeds demo data, builds the API with SAM, and opens Expo Go. The demo uses local services and requires no AWS or Cloudflare credentials.

The launcher defaults to iOS on macOS and Android on Linux. Use `npm run start:demo -- --android` to select Android on macOS. If port 3000 is already in use, run `DEMO_API_PORT=3002 npm run start:demo`. Press Ctrl+C to stop Expo and SAM. The Docker services keep their demo data for the next run.

### Try a work order

1. Select **Manager demo** and sign in as Jamie Demo. Claim a request from **Available requests**.
2. Open it under **Company work** and assign it to Alex Demo.
3. Sign out, select **Technician demo**, and sign in as Alex. Open the assigned order and tap **Start work**.
4. Add a note and select **Attach demo photo**. Tap **Complete work**, then reopen the order to view the saved report.

## Run the checks

```sh
npm ci --ignore-scripts
npm run lint
npm run typecheck
npm run test:mobile
mvn -f apps/api/pom.xml verify
sam validate --lint
```

With Docker running, `mvn -B -ntp -f apps/api/pom.xml -Pintegration-tests clean verify` adds MongoDB integration tests. The [mobile testing guide](docs/mobile-testing.md#maestro-with-expo-go) covers the Maestro workflow.

For the HTTP integration tests, set `architecture` to `arm64` on Apple Silicon or `x86_64` on Intel and AMD.

```sh
architecture=arm64
sam build --parameter-overrides "LambdaArchitecture=$architecture"
docker compose -f compose.yaml -f compose.test.yaml up -d --wait mongo s3mock
SAM_LAMBDA_ARCHITECTURE="$architecture" bash scripts/check-integration.sh
```

The tests cover sign-in, dispatch, work orders, and report photos using an isolated MongoDB database and S3Mock. [GitHub Actions](.github/workflows/ci.yml) runs the checks for public repositories.

## Reference

- [Architecture](docs/architecture.md)
- [REST API](docs/api-contract.md)
- [Local development and database migrations](docs/development.md)
- [Java and HTTP testing](docs/java-testing.md)
- [Mobile testing](docs/mobile-testing.md)
- [Local setup with Cloudflare R2](docs/local-r2.md)

The Expo app and demo data are based on [Field Service Mobile](https://github.com/florinpricopie/field-service-mobile/tree/6c54ef381aa839fff177ef31ca188c228a0926ec).

## License

[MIT](LICENSE)
