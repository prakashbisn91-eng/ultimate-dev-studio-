package com.ultimatedevstudio.app.core.importer

enum class DetectedProjectType(val label: String) {
    ANDROID_GRADLE_KOTLIN_DSL("Android (Gradle Kotlin DSL)"),
    ANDROID_GRADLE_GROOVY("Android (Gradle Groovy)"),
    INCOMPLETE_ANDROID_SOURCE("Incomplete Android Source"),
    WEB_OR_GENERAL_SOURCE("General / Web Source"),
    APK_BINARY_NOT_SOURCE("Compiled APK (Not Editable Source)")
}

data class ImportReport(
    val projectName: String,
    val rootPath: String,
    val detectedType: DetectedProjectType,
    val applicationId: String,
    val hasSettingsGradle: Boolean,
    val hasRootBuildGradle: Boolean,
    val hasModuleBuildGradle: Boolean,
    val hasGradleProperties: Boolean,
    val hasAndroidManifest: Boolean,
    val kotlinFileCount: Int,
    val javaFileCount: Int,
    val xmlFileCount: Int,
    val totalFileCount: Int,
    val missingItems: List<String>,
    val warnings: List<String>
) {
    val isBuildableAndroidProject: Boolean
        get() = hasSettingsGradle && hasModuleBuildGradle && hasAndroidManifest &&
            (detectedType == DetectedProjectType.ANDROID_GRADLE_KOTLIN_DSL ||
                detectedType == DetectedProjectType.ANDROID_GRADLE_GROOVY)
}

sealed class ImportResult {
    data class Success(val projectId: String, val report: ImportReport) : ImportResult()
    data class Failure(val message: String) : ImportResult()
}
