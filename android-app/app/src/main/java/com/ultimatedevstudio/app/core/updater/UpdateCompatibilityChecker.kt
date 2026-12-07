package com.ultimatedevstudio.app.core.updater

import java.io.File
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton

data class AppReleaseMetadata(
    val applicationId: String,
    val versionCode: Int,
    val versionName: String,
    val permissions: Set<String>
)

data class UpdateCheckIssue(
    val severity: String, // BLOCKER or WARNING
    val title: String,
    val detail: String
)

data class UpdateCompatibilityReport(
    val current: AppReleaseMetadata,
    val previous: AppReleaseMetadata,
    val issues: List<UpdateCheckIssue>,
    val hasDatabaseEntities: Boolean
) {
    val isCompatible: Boolean
        get() = issues.none { it.severity == "BLOCKER" }
}

data class ApkInspectionReport(
    val fileName: String,
    val fileSizeBytes: Long,
    val entryCount: Int,
    val hasDex: Boolean,
    val hasResourcesArsc: Boolean,
    val nativeAbis: List<String>,
    val notice: String = "An APK is a compiled package, not an editable Android Studio source project. Metadata and archive entries can be inspected, but full original source code cannot be guaranteed from an APK alone."
)

@Singleton
class UpdateCompatibilityChecker @Inject constructor() {

    private val appIdRegex = Regex("""applicationId\s*=?\s*["']([a-zA-Z0-9_.]+)["']""")
    private val versionCodeRegex = Regex("""versionCode\s*=?\s*(\d+)""")
    private val versionNameRegex = Regex("""versionName\s*=?\s*["']([^"']+)["']""")
    private val permissionRegex = Regex("""<uses-permission\s+[^>]*android:name=["']([^"']+)["']""")

    fun readProjectMetadata(projectRoot: File): AppReleaseMetadata {
        val appGradle = listOf(
            File(projectRoot, "app/build.gradle.kts"),
            File(projectRoot, "app/build.gradle")
        ).firstOrNull { it.exists() }
        val gradleText = appGradle?.readText(Charsets.UTF_8).orEmpty()

        val manifest = File(projectRoot, "app/src/main/AndroidManifest.xml")
        val manifestText = if (manifest.exists()) manifest.readText(Charsets.UTF_8) else ""

        val appId = appIdRegex.find(gradleText)?.groupValues?.getOrNull(1) ?: "unknown"
        val versionCode = versionCodeRegex.find(gradleText)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 1
        val versionName = versionNameRegex.find(gradleText)?.groupValues?.getOrNull(1) ?: "1.0.0"
        val perms = permissionRegex.findAll(manifestText).map { it.groupValues[1] }.toSet()

        return AppReleaseMetadata(appId, versionCode, versionName, perms)
    }

    fun checkCompatibility(
        projectRoot: File,
        previousRelease: AppReleaseMetadata
    ): UpdateCompatibilityReport {
        val current = readProjectMetadata(projectRoot)
        val issues = mutableListOf<UpdateCheckIssue>()

        if (current.applicationId != previousRelease.applicationId) {
            issues += UpdateCheckIssue(
                severity = "BLOCKER",
                title = "Application ID Mismatch",
                detail = "Current '${current.applicationId}' does not match previous '${previousRelease.applicationId}'. Android will treat this as a separate app instead of an update."
            )
        }

        if (current.versionCode <= previousRelease.versionCode) {
            issues += UpdateCheckIssue(
                severity = "BLOCKER",
                title = "Version Code Not Incremented",
                detail = "Current versionCode (${current.versionCode}) must be greater than previous (${previousRelease.versionCode})."
            )
        }

        val addedPerms = current.permissions - previousRelease.permissions
        if (addedPerms.isNotEmpty()) {
            issues += UpdateCheckIssue(
                severity = "WARNING",
                title = "New Permissions Added (${addedPerms.size})",
                detail = "Review newly added permissions before release: ${addedPerms.joinToString(", ")}"
            )
        }

        val hasDb = projectRoot.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "java") && it.length() < 200_000 }
            .any { file ->
                val text = runCatching { file.readText() }.getOrDefault("")
                text.contains("@Database") || text.contains("SQLiteOpenHelper")
            }

        if (hasDb) {
            issues += UpdateCheckIssue(
                severity = "WARNING",
                title = "Database Migration Check",
                detail = "Room/SQLite database classes detected. Verify schema version and Migration paths so existing user data is preserved."
            )
        }

        issues += UpdateCheckIssue(
            severity = "WARNING",
            title = "Signing Identity Verification",
            detail = "Sign this update with the exact same release keystore used for the previous release, otherwise Android/Play Store will reject installation."
        )

        return UpdateCompatibilityReport(
            current = current,
            previous = previousRelease,
            issues = issues,
            hasDatabaseEntities = hasDb
        )
    }

    fun bumpVersion(projectRoot: File, newVersionCode: Int, newVersionName: String): Result<Unit> =
        runCatching {
            val appGradle = listOf(
                File(projectRoot, "app/build.gradle.kts"),
                File(projectRoot, "app/build.gradle")
            ).firstOrNull { it.exists() } ?: error("No app/build.gradle(.kts) found.")

            var text = appGradle.readText(Charsets.UTF_8)
            text = versionCodeRegex.replaceFirst(text, "versionCode = $newVersionCode")
            text = versionNameRegex.replaceFirst(text, "versionName = \"$newVersionName\"")
            appGradle.writeText(text, Charsets.UTF_8)
        }

    fun inspectApkArchive(apkFile: File): Result<ApkInspectionReport> = runCatching {
        require(apkFile.exists()) { "APK file not found." }
        ZipFile(apkFile).use { zip ->
            val entries = zip.entries().toList()
            val names = entries.map { it.name }
            val abis = names
                .filter { it.startsWith("lib/") && it.count { c -> c == '/' } >= 2 }
                .map { it.split("/")[1] }
                .distinct()
            ApkInspectionReport(
                fileName = apkFile.name,
                fileSizeBytes = apkFile.length(),
                entryCount = entries.size,
                hasDex = names.any { it.endsWith(".dex") },
                hasResourcesArsc = "resources.arsc" in names,
                nativeAbis = abis
            )
        }
    }
}
