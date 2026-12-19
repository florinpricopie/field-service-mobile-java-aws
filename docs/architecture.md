# Field Service architecture

The Expo app sends requests to one API Gateway HTTP API. The root SAM template maps 12 method and path pairs and the JSON `/api/v1` fallback to six Java 21 Lambda functions. The functions share one Maven project and `CodeUri`. MongoDB stores accounts, companies and work orders. The work-order Lambda uses private S3-compatible photo storage in Cloudflare R2. [SAM template](../template.yaml) · [Maven project](../apps/api/pom.xml) · [REST API contract](api-contract.md)

## Java boundaries

### Current implementation

| Package under `io.fieldservice.api` | Responsibility |
| --- | --- |
| `http.auth`, `http.company`, `http.technician`, `http.workorders`, `http.system` | Lambda handlers route by API Gateway `routeKey` and invoke injected ports. `CompleteWorkOrderEndpoint` coordinates multipart parsing and JPEG validation. |
| `http.common` | Shares HTTP parsing, serialization, error mapping and work-order response mapping. |
| `composition` | [LambdaComposition](../apps/api/src/main/java/io/fieldservice/api/composition/LambdaComposition.java) selects concrete adapters and use cases for each function that needs dependencies. Health receives a MongoDB probe as a `Runnable`. The fallback has no dependencies. |
| `auth.application`, `company.application`, `workorders.application` | Commands and queries implement exported `port.in` interfaces. Each feature defines its repository interfaces in `application.port.out`. Request and result types stay in `contract`. |
| `auth.adapter.out` | MongoDB loads accounts and credentials. JWT issues and verifies tokens. Scrypt verifies passwords. The auth application checks the current account’s role and company membership. |
| `company.application.query`, `company.adapter.out.mongo` | Company queries map internal projections to DTOs and resolve assignees and eligible technicians through the directory. |
| `technician.contract`, `technician.application`, `technician.adapter.out.mongo` | `TechnicianDirectory` is the inbound interface for the roster and individual lookup. The implementation uses the verified manager’s company and maps internal profiles. MongoDB applies company and explicit role filters. |
| `workorders.application`, `workorders.domain`, `workorders.adapter.out.mongo` | Rules sit with their operations. `WorkOrderHeader` carries typed status. Separate read and write adapters own projections, filters, ordering and conditional writes. |
| `workorders.application.port.out`, `workorders.adapter.out.r2` | Detail uses `PhotoLinkSigner` for signed reads. Completion uses `PhotoStorage` for upload, cleanup and signing. One R2 adapter initializes its S3 client and presigner independently on first use. |
| `shared`, `shared.adapter.mongo` | The shared package holds `ModuleApi`, `RequestText` and transport-neutral failures. MongoDB helpers cache one database handle per runtime, translate driver failures and share scope filters and projections. |

`@ModuleApi` marks exported contracts and inbound interfaces. Company, technician and work orders use auth’s typed identities. Company reads use work-order result and failure types. `StateCompanyWorkOrderQuery` and `AssignWorkOrderCommand` use the same `TechnicianDirectory` as the roster endpoint. Only the technician module reads and maps profiles.

A handler’s no-argument constructor calls its designated factory. The injectable constructor accepts the ports directly. Request processing has no access to factories, concrete use cases or outbound adapters.

ArchUnit checks the module and package graph, public signatures, wiring and adapter access, and the separation between rules, reads and writes. The ADR records the package map, route bindings and compatibility constraints. [ADR 0001](decisions/0001-java-module-boundaries.md) · [ADR 0006](decisions/0006-java-package-conventions.md) · [Java testing](java-testing.md)

### Dependency direction

Each solid arrow points from a Java caller to a type it depends on. Dotted arrows show implementation of an interface. The factories construct concrete objects at startup. The application sees only its ports when it runs.

```mermaid
flowchart LR
    subgraph WO["workorders"]
        OP["application.complete"] -. implements .-> IN["application.port.in"]
        IN --> DTO["contract"]
        OP --> DTO
        OP --> D["domain"]
        OP --> OUT["application.port.out"]
        OUT --> D
        M["adapter.out.mongo"] -. implements .-> OUT
        R["adapter.out.r2"] -. implements .-> OUT
    end
    HTTP["http.workorders"] --> IN
    HTTP -->|bootstrap| C["composition.LambdaComposition"]
    C --> OP
    C --> M
    C --> R
```

The module graph below shows permitted business dependencies. Each arrow names the exports used by the source module. HTTP and composition sit outside this graph.

```mermaid
flowchart TD
    C[company] -->|WorkOrderSummary and WorkOrderFailure| W[workorders]
    C -->|TechnicianDirectory and Technician| T[technician]
    W -->|TechnicianDirectory and Technician| T
    C -->|ManagerIdentity| A[auth]
    W -->|ManagerIdentity and TechnicianIdentity| A
    T -->|ManagerIdentity| A
```

The [decision record](decisions/0007-hexagonal-boundaries.md) explains why the directory is shared and how ArchUnit restricts implementation access.

### Completing a report

The sequence shows runtime calls for `POST /api/v1/work-orders/{id}/complete`. The two MongoDB ports use the same database. Upload and signing share one R2 adapter.

```mermaid
sequenceDiagram
    participant H as WorkOrderHandler
    participant A as AuthorizationUseCase
    participant C as CompleteWorkOrderUseCase
    participant M as MongoDB adapters
    participant P as PhotoStorage
    H->>A: requireTechnician(token)
    A-->>H: Verified identity
    H->>C: Validate and trim note
    H->>H: Validate JPEG
    H->>C: Execute with identity, note and photo
    C->>M: Read status scoped to assignee
    C->>P: Upload to a unique key
    C->>M: Conditional update from in_progress
    alt Confirmed miss
        C->>P: Delete this attempt's upload
        C->>M: Check visibility
        C-->>H: 404 or 409
    else Write outcome unknown
        C-->>H: Retain upload and return 503
    else Write committed
        M-->>C: Updated order with report and history
        C->>P: Sign the saved key
        C-->>H: Private detail or 503 if signing fails
    end
```

1. The handler authenticates the technician. The HTTP endpoint parses multipart data, calls the note rule through the inbound port and validates the JPEG. The command validates its own input again so direct callers get the same safeguards.
2. The command checks ownership and status before uploading. An upload failure stops the operation before any write. The initial read reserves nothing.
3. The MongoDB adapter checks ID, assignee and status again in one `findOneAndUpdate`. It saves the report, changes the status and appends history with the same completion timestamp.
4. Only a confirmed miss permits deletion. A failed cleanup returns `503`. A write exception leaves the photo available in case the update committed. After commit, a signing failure also preserves the photo. The technician can reopen detail to request another five-minute URL.

## Lifecycle and access

| Transition | Caller | State and metadata written |
| --- | --- | --- |
| `available` → `claimed` | Manager with a company | Sets the company, `claimedBy` and `claimedAt`. The claim actor and time are stored outside `history`. |
| `claimed` → `assigned` | Manager of the owning company | Sets the assignee to a technician from that company and appends the manager's `assigned` history entry. |
| `assigned` → `in_progress` | Assigned technician | Sets `startedAt` and appends the technician's `in_progress` history entry with the same timestamp. |
| `in_progress` → `completed` | Assigned technician | Sets the report and appends the technician's `completed` history entry with the report's `completedAt` timestamp. |

Managers see the shared inbox and their own company's claimed and subsequent work. Technicians see their own `assigned`, `in_progress` and `completed` work, including when several technicians work for the same company. Protected requests verify the bearer token and look up the current account before applying role and resource scope. [ADR 0002](decisions/0002-work-order-lifecycle-and-access.md)

Each transition uses a conditional single-document update. Completion validates the report note, uploads a JPEG to a unique object key, then writes the report and history in the same update. A confirmed write miss triggers cleanup of that attempt's upload. An uncertain write outcome or a signing failure after commit leaves the object available for the saved report. The assigned technician receives a five-minute signed GET URL in `report.photoUrl` from work-order detail or successful completion. The API marks these responses `Cache-Control: private, no-store`. Legacy reports without a key return a null URL. [ADR 0003](decisions/0003-atomic-work-order-writes.md) · [ADR 0004](decisions/0004-report-photo-consistency.md)

## Database setup

The versioned migration command creates the five application indexes, including the unique user email index, and records completed versions in `schemaMigrations`. Demo seeding runs pending migrations before adding or updating demo fixtures. An independent migration run initializes an empty or existing database without creating demo accounts. [Database setup](development.md#initialize-or-upgrade-mongodb)

## Mobile boundaries

| Directory under `apps/mobile/src` | Responsibility |
| --- | --- |
| `app/` | Expo Router entry points. The root layout waits for session restoration, then selects the signed-out, manager or technician routes. |
| `features/auth/` | Login screen and API, account and session schemas, and the SecureStore-backed session provider. |
| `features/dispatch/` | Manager inbox and company work screens, dispatch API and models, and claim and assignment state. |
| `features/work-orders/` | Technician list and detail screens, work-order and report components, API and models, and separate detail, start and completion hooks. Dispatch reuses the public work-order summary and display components. |
| `shared/` | Shared HTTP transport, UI primitives and colors. |

Routes and other features import a feature's public `index.ts`. Modules within a feature import the files that define their dependencies. ESLint enforces the feature boundaries. [Mobile ESLint configuration](../apps/mobile/eslint.config.mjs)

JSON responses are validated with Zod at the API boundary. Focused screens own their server snapshots, and authenticated requests are cancelled when focus or the session ends. Completion reads back the order after an uncertain submission and checks its status before a retry. The app downloads saved photos directly from storage, with image caching disabled. On the first image error it reads the authenticated detail again to renew the link. Further attempts use the photo's manual reload action. Deploy the API and mobile app together for the signed-photo contract. [ADR 0005](decisions/0005-mobile-state.md) · [Mobile testing](mobile-testing.md)
