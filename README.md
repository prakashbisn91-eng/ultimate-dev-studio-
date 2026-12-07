# Ultimate Dev Studio

A production-oriented Android IDE, AI Coding Assistant, Visual UI Designer, and Local + Cloud Android Compiler (APK/AAB) built for Android smartphones.

## Architecture Overview

Ultimate Dev Studio consists of two tightly integrated components:

1. **Android Client (`android-app/`)** — Multi-module Kotlin + Jetpack Compose + Material 3 IDE using MVVM/Clean Architecture, Hilt DI, Room 2.8.5, DataStore 1.3.0, WorkManager 2.12.0, and Sora Editor 0.24.7.
2. **Cloud Build Backend (`cloud-backend/`)** — TypeScript/Fastify API + Redis/BullMQ build queue + ephemeral, non-root, resource-capped Docker Android build containers + S3-compatible artifact storage (MinIO/GCS/S3) + Server-Sent Events (SSE) live log streaming.

See [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) for the complete feasibility analysis, local vs. cloud build strategy, and security model.

## Verified Toolchain Versions

| Component | Version |
| :--- | :--- |
| Android Gradle Plugin (AGP) | `9.5.0` |
| Gradle Wrapper | `9.6.0` |
| Kotlin | `2.4.10` |
| KSP | `2.3.12` |
| JDK | `17` (LTS) |
| Jetpack Compose BOM | `2026.11.01` |
| Room | `2.8.5` |
| Hilt | `2.60.1` |
| WorkManager | `2.12.0` |
| DataStore | `1.3.0` |
| Sora Editor | `0.24.7` |
| Min / Target / Compile SDK | `26` / `36` / `36` |

## Setup & Execution (Phase 1 Bootstrap)

### Android Client
1. Install JDK 17 and Android SDK Platform 36 + Build Tools 36.0.0.
2. Open `android-app/` in Android Studio Rabbit (2026.2.x) or run:
   ```bash
   cd android-app
   ./gradlew :app:assembleDebug
   ```

### Cloud Build Backend
1. Copy `cloud-backend/.env.example` to `cloud-backend/.env` and fill in your local values.
2. Start Redis and MinIO via Docker Compose:
   ```bash
   cd cloud-backend
   docker compose up -d redis minio
   ```
3. Install dependencies and run the API server in dev mode:
   ```bash
   npm install
   npm run dev
   ```
4. Verify health endpoint:
   ```bash
   curl http://localhost:8080/health
   ```
5. Build the isolated Android builder container image:
   ```bash
   docker build -f worker/Dockerfile.android-builder -t uds-android-builder:1.0.0 worker/
   ```
