package com.ultimatedevstudio.app.core.importer

import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Extracts and validates Android Studio / GitHub / Gemini-generated project ZIPs.
 * Enforces Zip-Slip path traversal protection, file-count caps, and uncompressed size caps.
 */
@Singleton
class SafeZipProjectImporter @Inject constructor() {

    companion object {
        const val MAX_ENTRY_COUNT = 5_000
        const val MAX_TOTAL_UNCOMPRESSED_BYTES = 300L * 1024L * 1024L // 300 MB
        private val APP_ID_REGEX = Regex("""(?:applicationId|namespace)\s*=?\s*["']([a-zA-Z0-9_.]+)["']""")
    }

    fun extractAndInspect(
        zipInputStream: InputStream,
        destinationDir: File,
        fallbackProjectName: String
    ): ImportReport {
        if (destinationDir.exists()) {
            destinationDir.deleteRecursively()
        }
        destinationDir.mkdirs()

        val canonicalDestPath = destinationDir.canonicalPath + File.separator
        var entryCount = 0
        var totalBytes = 0L
        val buffer = ByteArray(8192)

        ZipInputStream(BufferedInputStream(zipInputStream)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entryCount++
                if (entryCount > MAX_ENTRY_COUNT) {
                    destinationDir.deleteRecursively()
                    throw SecurityException("ZIP exceeds maximum allowed file count ($MAX_ENTRY_COUNT).")
                }

                val entryName = entry.name.replace('\\', '/')
                if (entryName.startsWith("/") || entryName.contains("..")) {
                    destinationDir.deleteRecursively()
                    throw SecurityException("Blocked unsafe ZIP entry path: $entryName")
                }

                val outFile = File(destinationDir, entryName)
                val canonicalOut = outFile.canonicalPath
                if (!canonicalOut.startsWith(canonicalDestPath)) {
                    destinationDir.deleteRecursively()
                    throw SecurityException("Zip-Slip path traversal detected: $entryName")
                }

                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { fos ->
                        var read: Int
                        while (zis.read(buffer).also { read = it } != -1) {
                            totalBytes += read
                            if (totalBytes > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                                destinationDir.deleteRecursively()
                                throw SecurityException("ZIP uncompressed size exceeds limit (300 MB).")
                            }
                            fos.write(buffer, 0, read)
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val normalizedRoot = unwrapSingleTopDirectory(destinationDir)
        return inspectDirectory(normalizedRoot, fallbackProjectName)
    }

    /**
     * GitHub and Gemini-generated ZIPs often wrap the whole project inside one top-level folder.
     */
    private fun unwrapSingleTopDirectory(extractRoot: File): File {
        val children = extractRoot.listFiles()?.filter { it.name != "__MACOSX" } ?: return extractRoot
        return if (children.size == 1 && children.first().isDirectory) {
            children.first()
        } else {
            extractRoot
        }
    }

    fun inspectDirectory(projectRoot: File, fallbackProjectName: String): ImportReport {
        val allFiles = projectRoot.walkTopDown()
            .filter { it.isFile }
            .toList()

        val hasApkSignatures = allFiles.any { it.name == "classes.dex" } &&
            allFiles.any { it.name == "resources.arsc" }

        if (hasApkSignatures) {
            return ImportReport(
                projectName = fallbackProjectName,
                rootPath = projectRoot.absolutePath,
                detectedType = DetectedProjectType.APK_BINARY_NOT_SOURCE,
                applicationId = "unknown.apk",
                hasSettingsGradle = false,
                hasRootBuildGradle = false,
                hasModuleBuildGradle = false,
                hasGradleProperties = false,
                hasAndroidManifest = allFiles.any { it.name == "AndroidManifest.xml" },
                kotlinFileCount = 0,
                javaFileCount = 0,
                xmlFileCount = 0,
                totalFileCount = allFiles.size,
                missingItems = listOf(
                    "settings.gradle / settings.gradle.kts",
                    "build.gradle / build.gradle.kts",
                    "Editable Kotlin/Java source files"
                ),
                warnings = listOf(
                    "This archive contains compiled APK binaries (classes.dex, resources.arsc), not an editable Android Studio source project."
                )
            )
        }

        val settingsKts = File(projectRoot, "settings.gradle.kts").exists()
        val settingsGroovy = File(projectRoot, "settings.gradle").exists()
        val rootBuildKts = File(projectRoot, "build.gradle.kts").exists()
        val rootBuildGroovy = File(projectRoot, "build.gradle").exists()
        val hasGradleProps = File(projectRoot, "gradle.properties").exists()

        val moduleBuildFile = allFiles.firstOrNull {
            val rel = it.relativeTo(projectRoot).path.replace('\\', '/')
            rel != "build.gradle" && rel != "build.gradle.kts" &&
                (it.name == "build.gradle.kts" || it.name == "build.gradle")
        }
        val manifestFile = allFiles.firstOrNull { it.name == "AndroidManifest.xml" }

        val kotlinCount = allFiles.count { it.extension.equals("kt", ignoreCase = true) }
        val javaCount = allFiles.count { it.extension.equals("java", ignoreCase = true) }
        val xmlCount = allFiles.count { it.extension.equals("xml", ignoreCase = true) }

        val missing = mutableListOf<String>()
        if (!settingsKts && !settingsGroovy) missing += "settings.gradle or settings.gradle.kts"
        if (!rootBuildKts && !rootBuildGroovy) missing += "Root build.gradle or build.gradle.kts"
        if (moduleBuildFile == null) missing += "App module build.gradle(.kts) (e.g., app/build.gradle.kts)"
        if (manifestFile == null) missing += "AndroidManifest.xml"
        if (kotlinCount + javaCount == 0) missing += "Kotlin (.kt) or Java (.java) source files"

        val detectedType = when {
            (settingsKts || moduleBuildFile?.name == "build.gradle.kts") && manifestFile != null ->
                DetectedProjectType.ANDROID_GRADLE_KOTLIN_DSL
            (settingsGroovy || moduleBuildFile?.name == "build.gradle") && manifestFile != null ->
                DetectedProjectType.ANDROID_GRADLE_GROOVY
            manifestFile != null || settingsKts || settingsGroovy || rootBuildKts || rootBuildGroovy ->
                DetectedProjectType.INCOMPLETE_ANDROID_SOURCE
            else ->
                DetectedProjectType.WEB_OR_GENERAL_SOURCE
        }

        val parsedAppId = moduleBuildFile
            ?.takeIf { it.length() < 512_000 }
            ?.readText()
            ?.let { APP_ID_REGEX.find(it)?.groupValues?.getOrNull(1) }
            ?: "com.example.${sanitizeSlug(fallbackProjectName)}"

        val warnings = mutableListOf<String>()
        if (!hasGradleProps && detectedType != DetectedProjectType.WEB_OR_GENERAL_SOURCE) {
            warnings += "gradle.properties is missing; default AndroidX/JVM settings will be recommended before building."
        }
        if (detectedType == DetectedProjectType.WEB_OR_GENERAL_SOURCE) {
            warnings += "No Android Gradle files detected. You can still browse and edit files, but Android APK compilation requires a valid Gradle project."
        }

        return ImportReport(
            projectName = projectRoot.name.ifBlank { fallbackProjectName },
            rootPath = projectRoot.absolutePath,
            detectedType = detectedType,
            applicationId = parsedAppId,
            hasSettingsGradle = settingsKts || settingsGroovy,
            hasRootBuildGradle = rootBuildKts || rootBuildGroovy,
            hasModuleBuildGradle = moduleBuildFile != null,
            hasGradleProperties = hasGradleProps,
            hasAndroidManifest = manifestFile != null,
            kotlinFileCount = kotlinCount,
            javaFileCount = javaCount,
            xmlFileCount = xmlCount,
            totalFileCount = allFiles.size,
            missingItems = missing,
            warnings = warnings
        )
    }

    private fun sanitizeSlug(name: String): String {
        val cleaned = name.lowercase().replace(Regex("[^a-z0-9]"), "")
        return cleaned.ifEmpty { "app" }
    }
}
