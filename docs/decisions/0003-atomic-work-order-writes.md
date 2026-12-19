# ADR 0003 — Atomic work-order writes

## Current implementation

Each transition uses `findOneAndUpdate` on a single `workOrders` document. The filter combines the ID, required ownership and expected state. The write sets the new state and its metadata together, appends history where applicable, and returns the projected updated document.

| Operation | Conditional write predicate beyond the order ID | Classification when the predicate misses |
| --- | --- | --- |
| Claim | `available`, no company or technician, and a BSON date in `receivedAt` | `404` if no incoming request exists for that ID, otherwise `409`. A competing manager can receive `409` even though the winner's order is outside their company view. |
| Assign | Manager's company, `claimed` and no technician | The service first checks the target technician's role and company, returning `404` for an invalid target. After a write miss, it returns `404` for an absent company-visible order or `409` for a visible one. |
| Start | Caller is the assignee and status is `assigned` | `404` for an absent technician-visible order or `409` for a visible one. |
| Complete | Caller is the assignee and status is `in_progress` | `404` for an absent technician-visible order or `409` for a visible one. If the photo was already uploaded, see [ADR 0004](0004-report-photo-consistency.md) for cleanup. |

The lookup used to classify a miss observes the state at the time of that lookup. A prior read, such as the roster check or the completion preflight, does not reserve the order.

## Decision

The MongoDB write repository owns conditional updates, and application commands classify misses using the repository read interface. Keep the transition fields and history entry in the same update. When two valid requests compete for one eligible order, at most one update can match. [Access rules](0002-work-order-lifecycle-and-access.md)
