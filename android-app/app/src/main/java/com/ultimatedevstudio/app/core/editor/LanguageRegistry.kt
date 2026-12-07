package com.ultimatedevstudio.app.core.editor

data class LanguageInfo(
    val displayName: String,
    val extensions: Set<String>,
    val supportsAndroidBuild: Boolean,
    val limitationNote: String? = null
)

object LanguageRegistry {

    private val languages = listOf(
        LanguageInfo("Kotlin", setOf("kt", "kts"), supportsAndroidBuild = true),
        LanguageInfo("Java", setOf("java"), supportsAndroidBuild = true),
        LanguageInfo("XML", setOf("xml"), supportsAndroidBuild = true),
        LanguageInfo("Gradle / Groovy", setOf("gradle", "groovy"), supportsAndroidBuild = true),
        LanguageInfo("JSON", setOf("json"), supportsAndroidBuild = true),
        LanguageInfo("HTML", setOf("html", "htm"), supportsAndroidBuild = false, limitationNote = "Web editing supported; package via WebView or external web host."),
        LanguageInfo("CSS", setOf("css"), supportsAndroidBuild = false, limitationNote = "Web stylesheet editing supported."),
        LanguageInfo("JavaScript / TS", setOf("js", "jsx", "ts", "tsx"), supportsAndroidBuild = false, limitationNote = "Editing supported; Node.js/JS runtime runs in Cloud Backend, not Android Gradle."),
        LanguageInfo("Markdown", setOf("md", "markdown"), supportsAndroidBuild = false),
        LanguageInfo("Python", setOf("py"), supportsAndroidBuild = false, limitationNote = "Editing supported; local Python interpreter is not bundled in Android APK."),
        LanguageInfo("C / C++", setOf("c", "cpp", "cc", "h", "hpp"), supportsAndroidBuild = false, limitationNote = "Editing supported; native NDK compilation requires Cloud Build with NDK enabled.")
    )

    fun detect(fileName: String): LanguageInfo {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return languages.firstOrNull { ext in it.extensions }
            ?: LanguageInfo("Plain Text", emptySet(), supportsAndroidBuild = false)
    }
}
