# ADR 0001 — Java module boundaries

[ADR 0007](0007-hexagonal-boundaries.md) supersedes the original wiring and visibility rules. The description below reflects the current implementation.

## Context

The Java API uses a single Maven project for its Lambda handlers. The module boundaries keep use cases, HTTP adapters, and persistence dependencies explicit within that project.

## Decision

ADR 0006 records the current domain packages and the six Lambda entry points. [Java package conventions and module APIs](0006-java-package-conventions.md)

Keep one Maven project and the existing Lambda functions. `LambdaComposition` assembles dependencies. HTTP adapters parse and serialize the REST contract and invoke inbound ports. Auth supplies typed identity and role checks. The `workorders` application code owns lifecycle rules and manager, technician and report use cases. MongoDB repositories implement persistence, and the R2 storage adapter handles uploads, deletion and signed reads. [REST contract](../api-contract.md)

Use cases depend on domain types and the repository and photo interfaces they need. The application and domain layers stay free of Lambda events, Jackson DTO annotations, BSON and the S3 SDK. HTTP response mapping stays at the HTTP boundary and document mapping stays with persistence.

The current packages follow this dependency direction. ArchUnit checks the production package graph, application and domain dependencies, HTTP types, handler data access and query dependencies. [Java boundaries](../architecture.md#java-boundaries) · [Architecture tests](../../apps/api/src/test/java/io/fieldservice/api/architecture/ArchitectureTest.java)
