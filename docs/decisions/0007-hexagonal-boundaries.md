# ADR 0007 — Application ports and Lambda composition

Accepted. This decision supersedes the wiring and visibility guidance in [ADR 0001](0001-java-module-boundaries.md) and [ADR 0006](0006-java-package-conventions.md). Their deployment constraints, operation map and compatibility requirements remain in force.

## Context

Previously, company detail and assignment received the technician repository directly. Both consumers then had to understand the internal profile, map it and choose a company ID. Handlers also selected database, password, token and photo implementations. These dependencies made changes to adapters visible in unrelated features and required exceptions in the module checks.

## Decision

Keep one Java 21 Maven project. Enforce the four business modules through package dependencies and explicit exports. A public Java constructor allows the composition root to instantiate a class. Only an explicit `@ModuleApi` makes a contract available across a business boundary.

- Domain types depend on their own domain and selected JDK packages. Commands and queries own orchestration. Each operation stays with its rules and implements an inbound interface.
- HTTP accepts inbound interfaces and translates transport data to exported requests and results. The existing `TechnicianDirectory` contract serves both the roster endpoint and other modules. It takes a verified manager identity so every lookup has the same scope.
- Each application owns its outbound interfaces. Concrete adapters implement them and keep BSON, SDK types and credential implementations outside the core. The report detail query can sign a key. Only the completion command receives the additional upload and deletion capabilities.
- The no-argument Lambda constructors delegate to named factories in [LambdaComposition](../../apps/api/src/main/java/io/fieldservice/api/composition/LambdaComposition.java). The alternative constructors accept ports directly. Health uses a `Runnable` probe and the fallback requires no factory. This preserves the SAM entry points without a container or a request-time service locator.

## Consequences

An operation adds a small interface alongside its implementation. It can be exercised with in-memory dependencies, and a handler can be tested independently of its use cases. A new outbound implementation needs explicit approval in the factory rules. The database handle remains cached per runtime. The work-order factory shares one lazy R2 adapter between signing and completion.

[ArchitectureTest](../../apps/api/src/test/java/io/fieldservice/api/architecture/ArchitectureTest.java) checks inward dependencies, cycles, rule purity and query capabilities. [ModuleBoundariesTest](../../apps/api/src/test/java/io/fieldservice/api/architecture/ModuleBoundariesTest.java) checks exports, signatures, member access and construction. These checks cover static bytecode dependencies. Integration and HTTP tests verify runtime scope, atomic writes and [report consistency](0004-report-photo-consistency.md).

See the [dependency diagrams](../architecture.md#dependency-direction) and [completion walkthrough](../architecture.md#completing-a-report).
