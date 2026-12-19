# ADR 0004 — Report and photo consistency

## Current implementation

Completion requires the assigned technician, an `in_progress` order, and a valid multipart note and JPEG. Each attempt uploads to a unique `.jpg` key in private R2 storage before the [conditional MongoDB write](0003-atomic-work-order-writes.md). The successful write publishes `completed`, the report including its photo key, and the matching history entry together.

- If upload fails, completion returns `503` before attempting the MongoDB update.
- If MongoDB confirms that the conditional write matched no document, the service deletes that attempt's object before returning the scoped `404` or `409`. A storage error during deletion can return `503` and leave an unreferenced object.
- If the conditional database write throws, the handler returns `503` and leaves the object in storage. The update may have committed before the error surfaced. A lost upload response or an interrupted Lambda invocation can also leave an unreferenced object. The client should read the order before retrying an interrupted completion.
- If signing fails after completion commits, the handler returns `503` and retains the saved report and object. An authenticated detail read can recover the report and obtain a fresh URL.

For a completed order the assigned technician receives `report.photoUrl` from `GET /api/v1/work-orders/{id}` or `POST /api/v1/work-orders/{id}/complete`. Both success responses use `Cache-Control: private, no-store`. The detail query reads the key in the same scoped MongoDB read and signs it on demand. Completion signs the key after the conditional write succeeds. Signing uses the stored key without checking the object's existence. Legacy reports without a nonblank key return a null URL, and the note remains available. Lists and company detail omit the report. [REST API](../api-contract.md)

The client uses the five-minute signed GET URL as the storage request's credential and sends the API bearer token only to the API. The former authenticated photo redirect route now falls through to the JSON `404`. Release the API and mobile changes together. [Mobile state](0005-mobile-state.md)

## Decision

The HTTP boundary parses multipart data. It limits photo uploads to 5 MiB and checks the JPEG media type, start and end markers, and header dimensions with the standard JPEG reader. The dimension check allows up to 268,402,689 pixels. Bytes after the end marker are allowed, and the check does not decode the raster or verify entropy data. The application validates the trimmed note and uses `PhotoStorage` for upload, deletion and read signing. The detail query only needs `PhotoLinkSigner`. Preserve upload-before-write ordering, unique attempt keys and conditional writes. Delete an upload only after a confirmed write miss and retain it when the write outcome is unknown. [Mobile state](0005-mobile-state.md)
