package com.ultimatedevstudio.app.core.builder

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Parses real Kotlin, Java, Gradle, and AAPT2 compiler log lines into structured diagnostics.
 */
@Singleton
class BuildErrorParser @Inject constructor() {

    private val kotlinErrorRegex = Regex("""^e:\s+(?:file://)?(.+?):(\d+)(?::\d+)?\s+(.+)$""")
    private val javaErrorRegex = Regex("""^(.+\.java):(\d+):\s+error:\s+(.+)$""")
    private val gradleDepRegex = Regex("""Could not (?:resolve|find)\s+(.+)""")

    fun parseLogs(lines: List<String>): List<ParsedBuildError> {
        val results = mutableListOf<ParsedBuildError>()
        lines.forEach { raw ->
            val line = raw.trim()
            kotlinErrorRegex.find(line)?.let { m ->
                val path = m.groupValues[1]
                val lineNo = m.groupValues[2].toIntOrNull()
                val msg = m.groupValues[3]
                results += ParsedBuildError(
                    fileName = path.substringAfterLast('/'),
                    lineNumber = lineNo,
                    message = msg,
                    likelyCause = inferCause(msg),
                    suggestedFix = inferFix(msg)
                )
                return@forEach
            }
            javaErrorRegex.find(line)?.let { m ->
                val path = m.groupValues[1]
                val lineNo = m.groupValues[2].toIntOrNull()
                val msg = m.groupValues[3]
                results += ParsedBuildError(
                    fileName = path.substringAfterLast('/'),
                    lineNumber = lineNo,
                    message = msg,
                    likelyCause = inferCause(msg),
                    suggestedFix = inferFix(msg)
                )
                return@forEach
            }
            gradleDepRegex.find(line)?.let { m ->
                results += ParsedBuildError(
                    fileName = "build.gradle.kts",
                    lineNumber = null,
                    message = line,
                    likelyCause = "Missing or incompatible Maven artifact: ${m.groupValues[1]}",
                    suggestedFix = "Verify artifact coordinates, version compatibility, and google()/mavenCentral() repositories."
                )
            }
        }
        return results.distinctBy { "${it.fileName}:${it.lineNumber}:${it.message}" }
    }

    private fun inferCause(msg: String): String = when {
        msg.contains("Unresolved reference", ignoreCase = true) -> "Missing import, typo, or undeclared dependency."
        msg.contains("Type mismatch", ignoreCase = true) -> "Expression type does not match expected parameter or return type."
        msg.contains("cannot find symbol", ignoreCase = true) -> "Class, method, or variable is not visible in scope."
        else -> "Compilation error reported by Kotlin/Java compiler."
    }

    private fun inferFix(msg: String): String = when {
        msg.contains("Unresolved reference", ignoreCase = true) -> "Add the required import or declare the library in app/build.gradle.kts."
        msg.contains("Type mismatch", ignoreCase = true) -> "Convert or cast the value to match the expected type."
        else -> "Inspect the highlighted line and review surrounding declarations."
    }
}
