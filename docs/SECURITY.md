# Ultimate Dev Studio — Security Architecture

1. **Zero Hardcoded Secrets:** Gemini API keys, GitHub tokens, and release keystore passwords are never stored in source code, URL query parameters, or build logs.
2. **Header-Only Secret Transport:** Gemini keys use `x-goog-api-key`; GitHub tokens use `Authorization: Bearer`. Build log pipelines redact `storePassword`, `keyPassword`, `token`, and `secret` patterns before display or persistence.
3. **Local-First Release Signing:** `ProjectZipPackager` strips `.jks`, `.keystore`, `.p12`, `.pem`, and `.key` files before any Cloud Build upload. Release signing uses environment variables (`UDS_KEYSTORE_PATH`, `UDS_KEYSTORE_PASSWORD`, `UDS_KEY_ALIAS`, `UDS_KEY_PASSWORD`) or local device signing.
4. **Zip-Slip & Zip-Bomb Protection:** `SafeZipProjectImporter` canonicalizes every ZIP entry path against the destination root, rejects `..` or absolute paths, and enforces strict limits (5,000 entries / 300 MB uncompressed).
5. **Explicit AI Consent & Safe Code Patching:** Source files are never sent to Gemini unless the user toggles **Grant Project File Access**. AI edits never silently overwrite files—every change requires unified-diff review, creates a pre-apply backup checkpoint, and supports deterministic rollback.
6. **Cloud Worker Isolation:** Untrusted Gradle scripts never execute on the Fastify API server. `dockerBuildWorker.ts` spawns an ephemeral non-root container (`UID 1001`, `--cap-drop=ALL`, `--security-opt=no-new-privileges`, `--pids-limit=256`, RAM/CPU/time caps) and wipes the workspace in `finally`.
