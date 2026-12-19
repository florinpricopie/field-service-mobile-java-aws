# REST API

`GET /health` pings MongoDB and returns `200` with `{"status":"ok"}` or `503` with `{"status":"unavailable"}`.

The routes below are relative to `/api/v1`. Send `Authorization: Bearer <accessToken>` on protected requests. IDs are strings, dates are ISO 8601 UTC strings, and successful JSON responses use status `200`.

## Sign-in

`POST /auth/login` accepts JSON with `email` and `password`. It returns `accessToken`, `expiresIn` (3,600 seconds), and `user` with `id`, `displayName`, `role`, and `companyId`. Technician logins also include `technician` with `id` and `displayName`.

## Manager dispatch

Requires a manager account with a company membership.

| Route | Request body | Result |
| --- | --- | --- |
| `GET /dispatch/inbox` | — | `{ requests }`, ordered by arrival time. |
| `POST /dispatch/{id}/claim` | — | The updated company work order, now `claimed`. |
| `GET /dispatch/technicians` | — | `{ technicians }` from the manager's company, each with `id` and `displayName`. |
| `POST /dispatch/{id}/assign` | JSON with `technicianId` | The updated company work order, now `assigned`. |
| `GET /dispatch/company` | — | `{ companyName, workOrders }`, with orders sorted by scheduled start time. |
| `GET /dispatch/company/{id}` | — | The company work order detail. |

Inbox items include `id`, `title`, `receivedAt`, `scheduledStartAt`, and `scheduledEndAt`. Company summaries replace `receivedAt` with `status`. Company details add `address`, `description`, `claimedAt`, and `technician`. The last two fields can be `null`.

A `GET /dispatch/company/{id}` response for a `claimed` order also includes `eligibleTechnicians`. It contains the same company-scoped `{ id, displayName }` entries and ordering as the technician roster. The array can be empty. Assignment checks eligibility again and writes the transition conditionally.

## Technician work orders

Requires a technician account. Orders are scoped to that technician.

| Route | Request body | Result |
| --- | --- | --- |
| `GET /work-orders` | — | `{ workOrders }`, ordered by scheduled start time. |
| `GET /work-orders/{id}` | — | The work order detail. |
| `POST /work-orders/{id}/start` | — | The updated detail, now `in_progress`. |
| `POST /work-orders/{id}/complete` | Multipart form with `note` and JPEG `photo` | The updated detail, now `completed`. |

Each summary includes `id`, `title`, `status`, `scheduledStartAt`, and `scheduledEndAt`. The detail adds `address`, `description`, `startedAt`, `history`, and `report`. History entries contain `status`, `at`, and `actorId`. The report is `null` until completion, then contains `note`, `completedAt`, and `photoUrl`.

Completion requires an `in_progress` order, a trimmed note of 1–1,000 characters, and a JPEG up to 5 MiB. If the upload is interrupted, read the order before retrying. A `completed` status confirms the report was saved.

The 5 MiB validation applies to the decoded JPEG. SAM and API Gateway can reject a large multipart invocation before validation because the Base64 payload and event envelope count toward Lambda's invocation limit.

Use the signed `report.photoUrl` directly without an API token. The URL expires after five minutes. Read the work order again to renew it. A legacy report without a stored photo key returns `photoUrl: null`. Treat the URL as private. Work-order detail and completion responses use `Cache-Control: private, no-store`.

## Errors

API errors return a JSON body with a `message` field. The health endpoint uses the `status` field above.

| Status | Meaning |
| --- | --- |
| `400` | Invalid input. |
| `401` | Invalid credentials or a missing, invalid, or expired token. |
| `403` | The account lacks the required role or company membership. |
| `404` | The resource is missing or outside the account's scope. |
| `409` | The current status prevents the requested transition. |
| `413` | The photo exceeds the size limit. |
| `415` | The report requires multipart data and a valid JPEG photo. |
| `500` | Internal API error. |
| `503` | The service is temporarily unavailable. |
