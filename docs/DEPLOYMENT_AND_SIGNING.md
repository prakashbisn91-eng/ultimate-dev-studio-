# Deployment, Signing & No-PC Mobile Build Guide

## 1. Building the Android APK Without a PC (GitHub Actions — Free)
1. Extract `ultimate-dev-studio-v1.0.0-complete.zip` and push its contents to your GitHub repository (`main` branch).
2. Open the **Actions** tab on GitHub. The workflow **Ultimate Dev Studio CI** automatically runs:
   - `gradle :app:testDebugUnitTest` (unit tests)
   - `gradle :app:assembleDebug` (Debug APK)
3. Download `ultimate-dev-studio-debug-apk` from the workflow run's **Artifacts** section and install it on your Android phone.

## 2. Generating a Release Keystore & Signed Release APK / AAB
Never commit your `.jks` keystore or passwords to Git.

```bash
keytool -genkeypair -v -keystore uds-release.jks -alias uds_release \
  -keyalg RSA -keysize 2048 -validity 10000
base64 -w 0 uds-release.jks > keystore.b64
```

Add these 4 Repository Secrets in GitHub (**Settings → Secrets and variables → Actions**):
- `KEYSTORE_BASE64`: contents of `keystore.b64`
- `KEYSTORE_PASSWORD`: your keystore password
- `KEY_ALIAS`: `uds_release`
- `KEY_PASSWORD`: your key password

On the next push or manual dispatch, GitHub Actions builds and uploads both signed `app-release.apk` and `app-release.aab`.

## 3. Deploying the Cloud Build Backend (Linux VPS / Cloud VM with Docker)
```bash
cd cloud-backend
cp .env.example .env
# Edit .env with strong random API_JWT_SECRET and S3/MinIO credentials
docker compose up -d redis minio
docker build -f worker/Dockerfile.android-builder -t uds-android-builder:1.0.0 worker/
npm install
npm run build
npm start
```

## 4. Troubleshooting
- **Gradle OOM on low-RAM phone:** Switch Build Center mode from **Local Device** to **Cloud Build** (or use GitHub Actions).
- **APK install blocked on Android:** Enable *Install unknown apps* for your browser/file manager or Ultimate Dev Studio when prompted by Android's package installer.
- **Update fails to install over old app:** Run **App Update & Backups → Check Compatibility** to verify matching `applicationId`, higher `versionCode`, and identical signing keystore.
