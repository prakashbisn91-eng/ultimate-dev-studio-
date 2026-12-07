package com.ultimatedevstudio.app.core.builder

enum class BuildMode(val label: String) {
    LOCAL("Local Device"),
    CLOUD("Cloud Build")
}

enum class BuildArtifactType(val label: String, val gradleTask: String) {
    DEBUG_APK("Debug APK", ":app:assembleDebug"),
    RELEASE_APK("Release APK", ":app:assembleRelease"),
    RELEASE_AAB("Release AAB", ":app:bundleRelease")
}

data class LocalCapabilityReport(
    val isArm64: Boolean,
    val totalRamMb: Long,
    val freeStorageMb: Long,
    val hasLocalJdk: Boolean,
    val hasLocalAndroidSdk: Boolean,
    val blockers: List<String>
) {
    val canRunLocalBuild: Boolean
        get() = blockers.isEmpty()
}

data class ParsedBuildError(
    val fileName: String,
    val lineNumber: Int?,
    val message: String,
    val likelyCause: String,
    val suggestedFix: String
)

data class SigningConfigSummary(
    val keystoreName: String,
    val alias: String,
    val storageNotice: String = "Stored locally on device only — never uploaded to cloud storage."
)
