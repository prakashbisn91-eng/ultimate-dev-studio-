# Ultimate Dev Studio — Architecture & Technical Feasibility

## 1. Technical Feasibility & Honest Constraints

Building a real Android IDE on an Android smartphone requires respecting Android OS security boundaries and mobile hardware limits:

1. **Android Sandbox & `W^X` Restrictions (Android 10+ / API 29+):**
   - Modern Android enforces SELinux `execute_no_trans` on app-writable home directories (`filesDir`). Binaries cannot simply be downloaded to `filesDir` and executed directly unless packaged as native `.so` libraries in `nativeLibraryDir` or delegated to a properly provisioned Linux execution environment.
   - **Strategy:** Ultimate Dev Studio uses a **Dual-Mode Compilation Engine**:
     - **Local Build Engine:** Checks device architecture (ARM64), available RAM (>= 4 GB free recommended; >= 6 GB total), storage (>= 3 GB free), and presence of an ARM64 JDK 17 + Android SDK toolchain (bundled native toolchain binaries or user-authorized local Linux bridge). If any requirement is unmet, the IDE states the exact reason (e.g., *"32-bit device unsupported for Gradle daemon"*, *"Insufficient RAM: 1.8 GB free"*, or *"Local SDK not installed"*) and offers one-tap **Cloud Build** fallback.
     - **Cloud Build Engine:** Runs standard Gradle/AGP builds inside ephemeral, non-root, CPU/RAM/time-capped Docker containers with no access to the host server or other users' workspaces.
2. **No Fake Emulators or Decompilers:**
   - Android smartphones cannot run a nested x86/ARM hardware-accelerated Android Emulator inside a standard unrooted app. Previews are explicitly labeled as **Static/Interactive Layout Previews** (Compose/XML inspector), while real runtime testing uses Android's official `FileProvider` + `ACTION_VIEW` (`application/vnd.android.package-archive`) installation handoff and unit/JVM tests.
   - Importing an `.apk` file without source code triggers the **APK Metadata Inspector** (manifest, permissions, package ID, versionCode, signing cert fingerprint, resource list) and explicitly warns that an APK is not an editable Android Studio source project.
3. **Memory & Storage Efficiency on Low-RAM Phones:**
   - Files are loaded lazily on demand (never slurping entire projects into RAM).
   - Sora Editor handles large files with rope/piece-table-style chunked buffers.
   - Background indexing, ZIP extraction, and uploads run via `WorkManager` and streaming I/O (`BufferedInputStream` / `ZipInputStream`).

## 2. Multi-Module Android Client Architecture

```text
android-app/
├── app/                  # Application entry, MainActivity, NavHost, Material 3 Theme, DI root
├── core/
│   ├── common/           # Result types, CoroutineDispatchers, file utils, path-safety guards
│   ├── database/         # Room 2.8.5 DB: Projects, BuildRuns, Snapshots, Diagnostics, OpenTabs
│   ├── network/          # OkHttp/Retrofit + SSE client for Cloud Build, GitHub, Gemini API
│   └── security/         # Android Keystore + Tink DataStore (tokens, API keys, local keystores)
└── feature/
    ├── dashboard/        # Home Dashboard, recent projects, quick actions, build status cards
    ├── importer/         # Safe ZIP extractor (Zip-Slip guard), SAF folder import, project validator
    ├── editor/           # Sora Editor 0.24.7 host, multi-tab bar, file tree, global search
    ├── designer/         # Visual UI Designer + bidirectional Compose/XML AST/source generator
    ├── builder/          # Local + Cloud build orchestrator, live log console, APK/AAB signer
    ├── ai/               # Opt-in project-aware Gemini assistant, file-by-file diff & rollback
    └── git/              # GitHub OAuth (PKCE), JGit operations, Existing App Update Checker
```

## 3. Cloud Build Backend Architecture

```text
[Android Client]
   │  HTTPS (JWT / API Auth, Resumable ZIP Upload)
   ▼
[Fastify API Gateway (Node.js 22 + TypeScript)]
   ├── Validates ZIP (size cap, Zip-Slip check, file count cap, Gradle structure check)
   ├── Stores uploaded source archive in S3/MinIO (encrypted at rest, short TTL)
   ├── Enqueues build job in Redis (BullMQ) with priority & per-user rate limits
   └── Streams live logs back to client via Server-Sent Events (SSE)
   │
   ▼
[Build Worker Service]
   ├── Pulls job from BullMQ
   ├── Spawns isolated ephemeral container (`uds-android-builder`)
   │     • Non-root user (`builder`, UID 1001)
   │     • `--cap-drop=ALL`, `--security-opt=no-new-privileges`
   │     • `--memory=4g`, `--cpus=2`, `--pids-limit=256`, hard timeout (15 min)
   │     • Read-only root FS + tmpfs/scoped workspace mount
   │     • Network egress restricted to Maven Central / Google Maven / Gradle Plugins
   ├── Streams stdout/stderr → Redis Pub/Sub → Client SSE
   ├── Uploads resulting APK/AAB + build report to S3/MinIO with signed download URL
   └── Destroys container & temporary workspace immediately on completion/failure/timeout
```

## 4. Security & Privacy Invariants

- **Zero Secrets in Code or Logs:** Gemini API keys, GitHub OAuth tokens, and signing keystore passwords are stored locally in Android Keystore-backed encrypted DataStore (`datastore-tink`) and redacted from all logs.
- **Local Signing by Default:** Private release signing keys stay on the user's device. Cloud builds produce unsigned release artifacts (or debug-signed APKs) by default; release signing runs locally on-device using `apksig` unless the user explicitly opts into ephemeral in-memory signing.
- **Explicit AI Consent Gate:** Source code is never transmitted to Gemini unless the user grants per-project consent and reviews the file scope.
- **Zip-Slip & Resource Abuse Prevention:** Both Android and Cloud ZIP extractors canonicalize every entry path and reject `..` traversal, symlinks, and uncompressed zip-bomb sizes exceeding configured limits.
