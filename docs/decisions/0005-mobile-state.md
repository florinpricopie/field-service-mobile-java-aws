# ADR 0005 — Mobile state and API contracts

## State ownership and reset

The session provider owns the account, access token, expiry and authenticated request lifetime. It persists only the session data in SecureStore and validates it on restore. Both the current user shape and the legacy technician-only shape are supported. Signing out clears SecureStore and aborts the active session before the protected routes are removed. Expiry aborts the session immediately, then clears storage. An account change creates a fresh request lifetime.

Dispatch and technician hooks own server data for their screens. A focused screen gets a request signal tied to both navigation and the current session. Blur, unmount and session end abort outstanding requests. Responses from an aborted scope are discarded. Protected screens and their view state are removed on logout. List reads refresh on focus, and conflicts trigger fresh reads where the current workflow needs them.

The technician detail hook owns the work-order snapshot and screen feedback. Separate start and completion hooks own their in-flight actions and replace the snapshot with the validated server result. The report form owns the note and its photo hook manages the temporary file, including cleanup on unmount. Action guards reject duplicate submissions before React updates the button state.

Completion uses the report and photo consistency rules. After a timeout, lost response, conflict or invalid success body, it reads the work order to determine the outcome. A subsequent submission checks the status again before uploading and proceeds only when the latest validated status is `in_progress`. Detail and action responses must carry the requested work-order ID. [Report and photo consistency](0004-report-photo-consistency.md)

The saved photo view owns its load state and keeps the note visible if the URL is null or the image fails. The first image error triggers one authenticated detail read to obtain a new signed URL. If renewal or the next image load fails, the user can request another detail read with **Reload photo**. This read uses the active order and session lifetime and has no effect after navigation or logout. A detail `404` clears the inaccessible report. The photo view uses the returned URL directly with caching disabled and supplies no API credentials to storage. It keeps signed URLs in memory and out of logs.

## API boundary

Each mobile JSON endpoint supplies a Zod schema. The transport decodes and validates successful bodies before feature hooks receive them. Schemas preserve legacy account data, nullable schedule and history fields, and stored status strings in company work and history. A report photo URL must be absolute HTTPS with no user information. Development builds also accept HTTP on `localhost`, `127.0.0.1`, `[::1]` and the Android emulator host `10.0.2.2`. The UI shows local messages for errors, and HTTP error handling uses status codes. [API contract](../api-contract.md)

## TanStack Query evaluation

Keep the focused hooks for the current app. The lists and detail screens have separate reads, refresh on focus and already scope their results to a session. TanStack Query could deduplicate overlapping reads and centralize invalidation if more screens begin sharing the same data. The current flows have few overlapping consumers. A shared query cache would require session-scoped keys, cancellation and clearing on logout, plus explicit React Native focus integration. [Query cancellation](https://tanstack.com/query/latest/docs/framework/react/guides/query-cancellation) and [React Native integration](https://tanstack.com/query/latest/docs/framework/react/react-native).

Revisit the choice when shared reads or measured redundant requests justify a cache. Report completion still requires application-level reconciliation before another upload.
