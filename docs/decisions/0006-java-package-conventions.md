# ADR 0006 — Java package conventions and module APIs

[ADR 0007](0007-hexagonal-boundaries.md) supersedes the original wiring and visibility rules. The description below reflects the current implementation.

## Decision

Keep one Java 21 Maven project with six Lambda functions. Under `io.fieldservice.api`, `auth` owns account state, credentials, sign-in, token verification and resolution of current identities. `company` owns company-scoped order views. `technician` owns the company roster. `workorders` owns the inbox, technician work views, lifecycle transitions and completion reports. HTTP and runtime composition sit at the application boundary. [Current Java boundaries](../architecture.md#current-implementation) · [ADR 0001](0001-java-module-boundaries.md)

The package and route tables describe the implemented layout. The migration sequence records how the backend reached this layout.

## Visibility and dependencies

- Mark inbound application operations and public contract types explicitly with `@ModuleApi`. Each nested contract opts in independently and must be publicly reachable. Each module places inputs under `contract.request` and DTOs under `contract.dto`. Use package-private visibility where possible. A type that requires `public` for internal cross-package access remains internal unless exported.
- Public operation methods use JDK types and approved exported types in parameters, results, generic arguments and declared failures. Keep domain types, internal projections, persistence interfaces and adapters out of these signatures. HTTP calls exported interfaces in `application.port.in` and the shared roster contract `technician.contract.TechnicianDirectory`. Concrete commands and queries stay internal.
- HTTP handlers consume exported operations and data contracts. Company, technician and work orders use only the manager and technician identities from `auth`. Company uses the work-order summary and work-order failure contracts. The only technician exports available to company and work orders are `technician.contract.TechnicianDirectory` and `technician.contract.dto.Technician`. Auth depends on none of the other business modules. All four modules are independent of HTTP and runtime composition.
- Application code depends on domain types, approved contracts and persistence or storage interfaces. Keep Lambda and API Gateway events, Jackson, MongoDB and BSON, AWS SDK and network clients, JWT and password libraries, and multipart and image decoding at their adapter boundaries.
- The no-argument constructor of each handler with dependencies calls its own factory in `composition.LambdaComposition`. The factory returns an inbound interface or a record of interfaces. Injectable constructors accept the individual ports. The constructor allowlist binds implementation types and parameter lists to specific factory methods.
- Protected functions share the private authorization factory. The work-order factory gives one `R2StorageService` to the state query as a `PhotoLinkSigner` and to completion as a `PhotoStorage`. The adapter reads settings and initializes each client on first use.
- ArchUnit checks cross-module dependencies in production code, including generic signatures and member access. The rules also enforce module and package acyclicity, local rule purity, separation of queries from writes and the confinement of driver and SDK types to the appropriate adapters and MongoDB composition. Positive and negative fixtures cover the public boundary and wiring restrictions. [Layer checks](../../apps/api/src/test/java/io/fieldservice/api/architecture/ArchitectureTest.java) · [Module checks](../../apps/api/src/test/java/io/fieldservice/api/architecture/ModuleBoundariesTest.java)

## Technician reads

The technician directory encapsulates the repository, domain profile and mapper, so consumers share company scoping and mapping.

The directory accepts a verified `ManagerIdentity` for both `list` and `find`. It owns company scope and DTO mapping. Its internal implementation replaces the previous list query, so all three callers share the same mapping. A missing or ineligible assignee yields an empty optional. Company detail renders a null technician, while assignment rejects the target before the conditional write. Assignment always performs a fresh lookup.

The private directory factory assembles the directory and its MongoDB repository for company, technician and work-order functions. ArchUnit rejects access to the implementation from the consuming business modules and prevents construction outside the approved wiring sites.

## Application, domain and DTO rules

- Group application commands by operation. Use `List...Query` for collections and `State...Query` for one detail. Commands coordinate validation, scope, conditional writes and side effects. Work orders use an internal read repository and a separate write repository. The state query uses the storage service to sign read URLs. Keep rules that decide from supplied values free of repository calls and I/O.
- Keep lifecycle state and invariants in `workorders.domain`. `WorkOrderHeader` carries the current `WorkOrderStatus` in technician detail, dispatch results and assigned lists. `WorkOrderState` also carries the saved report with its private object key. History and company reads retain stored status strings, including legacy values. The company projection carries the raw assignee ID for the roster lookup.
- Auth sign-in receives a `SignInRequest`. Claim, assign, start and complete receive their own request records with the order ID and operation data. The verified identity is a separate argument. The combined work-order list uses a typed request with a manager identity for the inbox or a technician identity for assigned work. HTTP owns JSON field names, nullable fields and timestamp formatting. The state query and completion command return the signed `report.photoUrl` through the public report DTO.
- The completion command enforces the trimmed note length of 1–1,000 Unicode code points and requires a nonempty photo before storage or a database write, including when invoked directly. The handler uses the same note rule after multipart parsing and before validating JPEG media type, markers and header dimensions. The HTTP adapter owns multipart size checks and Base64 handling. [Report photo consistency](0004-report-photo-consistency.md)
- The auth application normalizes sign-in email, verifies credentials through its password port, issues a session and resolves identities against the current account on protected requests. The HTTP adapter parses the bearer header, the JWT adapter verifies the token, and the auth application checks typed roles and manager company membership. `SessionMapper` builds the account view and the technician view for technician accounts. Credential lookup results and password hashes stay within `auth`.

## Package migration map

Package names in the table are relative to `io.fieldservice.api`.

| Responsibility | Package and types |
| --- | --- |
| Account state and sign-in contracts | `auth.domain.Account` owns account state and uses `AccountRole`. `auth.application.signin` owns `SignInCommand` and the session mapper. `auth.application.authorization` owns `AuthorizationService`. Sign-in requests and result DTOs live in `auth.contract`. |
| Auth persistence | `auth.application.port.out.AccountReadRepository` owns current-account and credential lookups. `MongoAccountReadRepository` maps stored roles to domain roles, defaults missing or null roles to technician and retains unrecognized values for login. |
| Tokens and passwords | `auth.application.port.out` defines the interfaces used by the auth application. The Lambda composition code selects the implementations from `auth.adapter.out.jwt` and `auth.adapter.out.scrypt`. |
| Work-order lifecycle and contracts | `workorders.domain` contains `WorkOrderState`, `DispatchOrder`, `WorkOrderHeader` and `IncomingWorkOrder`. `WorkOrderResultMapper` builds DTOs from these models at the application boundary. Read DTOs live in `workorders.contract.dto` and command requests in `workorders.contract.request`. |
| Company views | `company.domain` contains the list and order models returned by the repository. `CompanyWorkMapper` builds DTOs from `company.contract.dto`, preserving legacy status strings. The detail query resolves the assignee and the eligible roster for claimed orders. Claim and assignment return `DispatchResult` from the work-order contract. |
| Technician roster | `technician.domain.TechnicianProfile` is the repository result. `TechnicianDirectoryQuery` passes the authenticated manager’s company ID to `TechnicianReadRepository` and maps profiles through `TechnicianProfileMapper`. MongoDB filters by company and explicit technician role. |
| Work-order operations | `workorders.application.query` contains `ListWorkOrdersQuery` and `StateWorkOrderQuery`. `.claim`, `.assign`, `.start` and `.complete` contain the commands and their rules. |
| Work-order persistence | `workorders.application.port.out` contains `WorkOrderReadRepository` and `WorkOrderWriteRepository`. Their MongoDB implementations reuse `WorkOrderDocuments` for BSON mapping. The company and work-order adapters share the company visibility predicate, summary field decoding and schedule sort in `shared.adapter.mongo.WorkOrderFields`. |
| Photo storage and links | `workorders.application.port.out.PhotoStorage` defines upload, deletion and read signing. `workorders.adapter.out.r2.R2StorageService` implements these operations. The state query and completion command sign the key for their responses and report signing errors through `workorders.contract.ReportPhotoLinkFailure`. |
| HTTP transport | `http.auth`, `http.company`, `http.technician`, `http.workorders` and `http.system` contain the route handlers below. `http.common.WorkOrderResponses` shares work-order response mapping. `http.workorders.CompleteWorkOrderEndpoint` coordinates multipart and JPEG handling with report completion. |
| Shared utilities and infrastructure | `shared.ModuleApi` marks public module contracts and `shared.RequestText` supplies transport-neutral trimming. `shared.adapter.mongo.MongoAccess` translates driver errors from MongoDB operations and health while retaining their causes. `http.common` owns HTTP error mapping. |
| Runtime composition | `composition.LambdaComposition` constructs repositories and the health probe using the database handle cached by `MongoAccess`. `R2StorageService` holds the upload client and presigner. |
| Database setup | The standalone migration runner owns database-wide setup. Version 1 creates the existing five indexes. The `schemaMigrations` collection records completed versions and names. The demo seed calls the runner before applying demo-only changes. [Database setup](../development.md#initialize-or-upgrade-mongodb) |

## Operation migration map

Handler packages are relative to `io.fieldservice.api.http`. Paths include their deployed prefix. The final column lists the persistence and storage methods used by each operation.

| Route | Handler → package | Application operation → package | Behavior or port methods |
| --- | --- | --- | --- |
| `GET /health` | `HealthHandler` → `system` | `MongoAccess.ping` → health probe | Ping MongoDB and keep the health response shape. |
| `POST /api/v1/auth/login` | `AuthHandler` → `auth` | `SignInCommand` → `auth.application.signin` | Validate input, look up credentials, verify scrypt hash and issue the token. |
| `GET /api/v1/dispatch/inbox` | `WorkOrderHandler` → `workorders` | `ListWorkOrdersQuery` → `workorders.application.query` | Read the inbox for a manager. |
| `GET /api/v1/dispatch/company` | `CompanyHandler` → `company` | `ListCompanyWorkQuery` → `company.application.query` | Read company name and scoped work. |
| `GET /api/v1/dispatch/company/{id}` | `CompanyHandler` → `company` | `StateCompanyWorkOrderQuery` → `company.application.query` | Read the scoped order and resolve its assignee against the company roster. |
| `GET /api/v1/dispatch/technicians` | `TechnicianHandler` → `technician` | `TechnicianDirectory.list` → `technician.contract` | Read the manager's company roster. |
| `POST /api/v1/dispatch/{id}/claim` | `WorkOrderHandler` → `workorders` | `ClaimWorkOrderCommand` → `workorders.application.claim` | Write `claim`. Read `incomingRequestExists` on a miss. |
| `POST /api/v1/dispatch/{id}/assign` | `WorkOrderHandler` → `workorders` | `AssignWorkOrderCommand` → `workorders.application.assign` | Check the company roster before `assign`. Read `companyOrderExists` on a miss. |
| `GET /api/v1/work-orders` | `WorkOrderHandler` → `workorders` | `ListWorkOrdersQuery` → `workorders.application.query` | Read orders assigned to the caller. |
| `GET /api/v1/work-orders/{id}` | `WorkOrderHandler` → `workorders` | `StateWorkOrderQuery` → `workorders.application.query` | Read the scoped detail and sign the saved photo key when present. |
| `POST /api/v1/work-orders/{id}/start` | `WorkOrderHandler` → `workorders` | `StartWorkOrderCommand` → `workorders.application.start` | Write `start`. Read `technicianOrderExists` on a miss. |
| `POST /api/v1/work-orders/{id}/complete` | `WorkOrderHandler` → `CompleteWorkOrderEndpoint` in `workorders` | `CompleteWorkOrderCommand` → `workorders.application.complete` | Upload, write `complete` and sign after commit. Delete the attempt's object only after a confirmed write miss and classify it by visibility. |
| `ANY /api/v1/{proxy+}` | `NotFoundHandler` → `system` | `HttpErrors.notFound` → HTTP error mapping | Return the JSON `404` fallback. |

Protected handlers call `AuthorizationUseCase.requireManager` or `requireTechnician` before invoking the typed command or query. The health check, sign-in and fallback retain their unauthenticated entry points. [SAM bindings](../../template.yaml) · [REST API contract](../api-contract.md)

## Migration sequence

1. Introduced `@ModuleApi` and ArchUnit enforcement while the existing package layout was still in use.
2. Separated auth operations, identities and session contracts from account lookup, JWT handling and password verification.
3. Split the work-order model into domain status, read DTOs and internal projections. Moved validation beside its operations. The final structure exports concrete commands and queries with request records and uses one internal repository interface per read and write capability.
4. Moved the HTTP handlers and SAM bindings by feature. Moved driver exception translation into persistence and composed the runtime through named factories and injectable handlers with lazy photo dependencies.
5. Moved the five indexes into the first versioned migration and retained demo records and demo-specific compatibility updates in the seed.
6. Organized integration tests around sign-in, dispatch, technician operations and reports with shared Testcontainers fixtures. Kept focused repository assertions and SAM HTTP characterization coverage. [Java testing](../java-testing.md)
7. Consolidated the Lambda routes by domain, separated company and technician read packages, and changed photo delivery to signed URLs in work-order detail and completion. The mobile app moved to direct image loading with link renewal.
8. Moved dependency composition into the Lambda handlers and consolidated R2 operations in one storage service.
9. Moved construction to per-function factories and introduced application-owned ports. The separate signing interface keeps upload and deletion out of detail queries.

## Compatibility constraints

- Keep the 12 method and path pairs, six Lambda functions and JSON fallback. Preserve sign-in shapes and expiry, authorization challenges, status and date formatting, sort order and tie-breakers, and legacy nullable fields. Deploy the mobile and API signed-photo contract together. [REST API contract](../api-contract.md)
- Continue interpreting missing or null roles as technician for sign-in and protected technician access. Keep the explicit stored `technician` role and manager company filter for roster entries and assignment targets. Require company membership for managers and scope technician work by assignee regardless of company. [ADR 0002](0002-work-order-lifecycle-and-access.md)
- Preserve stored IDs, timestamps, status strings, claim metadata, nullable history actors and saved reports. Keep each transition's ownership and expected state in its atomic MongoDB filter and update lifecycle metadata and history together. Preserve `404` versus `409` classification after a confirmed miss. [ADR 0003](0003-atomic-work-order-writes.md)
- Keep R2 private and use a unique JPEG key per completion attempt. Upload first, delete only after a confirmed conditional write miss and retain the object when the database outcome is uncertain or signing fails after commit. Issue five-minute signed GET URLs for completed orders with a photo key, within the assigned technician's private detail and completion responses. Keep photo initialization lazy. [ADR 0004](0004-report-photo-consistency.md)
