# Java API testing

Run the Java checks from the repository root with Java 21 and Maven.

```sh
mvn -f apps/api/pom.xml verify
```

Surefire runs the unit tests, simulated API Gateway handler tests and ArchUnit checks without Docker. ArchUnit checks the production dependency graph, module exports and generic signatures, runtime wiring, feature HTTP isolation, adapter boundaries and the separation between queries and write operations.

Start Docker and opt in to the Java operation integration tests with the `integration-tests` profile.

```sh
mvn -B -ntp -f apps/api/pom.xml -Pintegration-tests clean verify
```

With the profile active, Maven Failsafe runs the `*IT` cases with a shared disposable MongoDB 8.0 container managed by Testcontainers. Each test creates and drops its own database. The suite exercises sign-in with scrypt and signed JWTs, company and technician visibility, concurrent work-order transitions, and persisted work history and reports. The report tests use in-memory photo storage and the real offline presigner and cover recovery after a signing failure. Focused repository tests check MongoDB projections and account lookups. The profile is opt-in, so Java builds invoked by SAM have no Testcontainers runtime requirement. [Maven Failsafe](https://maven.apache.org/surefire/maven-failsafe-plugin/)

## SAM HTTP contracts

The HTTP suite has 19 tests and runs against the six Lambda functions in SAM. The six login tests cover health, session payloads, JWT signing and authentication errors. The seven workflow tests cover role and resource scope, list and detail shapes, ordering, and claim, assignment and start under contention. The six report tests cover multipart validation, upload limits, completion conflicts, private signed URL responses, direct download without a bearer token, renewal by reading detail, legacy reports and the removed photo route. [Login suite](../scripts/login.test.mjs) · [Workflow suite](../scripts/workflow.test.mjs) · [Reports suite](../scripts/reports.test.mjs)

From the repository root, start Docker and use the Lambda architecture matching the host. This example uses `arm64`. Set `SAM_LAMBDA_ARCHITECTURE=x86_64` on Intel or AMD.

```sh
npm ci --ignore-scripts
export SAM_LAMBDA_ARCHITECTURE=arm64
sam validate --lint --template-file template.yaml
sam build --parameter-overrides "LambdaArchitecture=$SAM_LAMBDA_ARCHITECTURE"
docker compose -f compose.yaml -f compose.test.yaml up -d --wait mongo s3mock
bash scripts/check-integration.sh
```

The runner waits for S3Mock, runs the seven migration tests in temporary databases, seeds `field_service_reports_test`, and starts SAM on port `3001`. It then runs `npm run test:login`, `npm run test:workflow` and `npm run test:reports` in order and stops SAM on exit. Compose manages the service and volume lifetime. The developer demo and the HTTP runner use different databases and buckets on the shared Compose services, so removing the shared volumes also removes demo data. [HTTP runner](../scripts/check-integration.sh) · [Test environment](../scripts/sam-test-env.json)
