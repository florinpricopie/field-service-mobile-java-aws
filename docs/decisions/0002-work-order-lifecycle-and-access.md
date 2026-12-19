# ADR 0002 — Work-order lifecycle and access

## Current implementation

The [lifecycle](../architecture.md#lifecycle-and-access) advances from `available` through `claimed`, `assigned` and `in_progress` to `completed`. Login issues a one-hour JWT with the account ID as subject. Each protected request verifies the token and looks up the current account, then applies the route's role and scope.

- Manager routes require a company ID on the account. The inbox is shared across companies. It selects `available` orders with null or missing company and technician IDs and a BSON date in `receivedAt`. Company work selects that company's orders and excludes `available`. The roster and assignment target require an explicit `technician` role and the manager's company ID.
- Technician reads require the order's `technicianId` to match the caller and the status to be `assigned`, `in_progress` or `completed`. The account's company is irrelevant to this scope. Auth treats accounts with a missing or null role as technicians for compatibility with older data.
- Missing or invalid authentication produces `401` with `WWW-Authenticate: Bearer`. A role or manager membership failure returns `403`. Resource reads return `404` for missing or out-of-scope orders. Transition errors follow [ADR 0003](0003-atomic-work-order-writes.md).

## Decision

Keep ownership, allowed states and role-specific views explicit in the dispatch and technician use cases and repository filters. Preserve the existing status strings, `claimedAt` and `claimedBy`, appended history and nullable legacy actors. `AuthorizationService` supplies the use cases with typed identities based on the verified token and current account. [REST API contract](../api-contract.md)
