# Cloud Build Backend — REST & SSE API Reference

Base URL: `https://<your-backend-host>` (local dev: `http://localhost:8080`)

## Endpoints

### `GET /health`
Returns service status, active builder container image, upload cap, and build timeout.

### `POST /api/v1/builds`
- **Content-Type:** `multipart/form-data`
- **Fields:**
  - `project` (file, required): Zipped Android project source archive (max `MAX_UPLOAD_MB`).
  - `buildType` (string, optional): `DEBUG_APK` (default), `RELEASE_APK`, or `RELEASE_AAB`.
- **Response (`202 Accepted`):** `{ "buildId": "<uuid>", "status": "QUEUED" }`

### `GET /api/v1/builds/:id/logs`
- **Content-Type:** `text/event-stream` (Server-Sent Events)
- Streams real-time stdout/stderr lines from the isolated Android builder container. Emits `event: done` with `__DONE__:SUCCESS` or `__DONE__:FAILED` upon completion.

### `POST /api/v1/builds/:id/cancel`
Cancels a queued build job and returns `{ "buildId": "<id>", "status": "CANCELLED" }`.

### `GET /api/v1/builds/:id/artifact`
Streams the generated `.apk` or `.aab` file with `Content-Disposition: attachment` if available within the configured retention window.
