package com.ultimatedevstudio.app.core.ai

import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Collects bounded project context ONLY after explicit user consent.
 * Strictly excludes secrets (.env, keystores), build artifacts, and binary files.
 */
@Singleton
class ProjectContextBuilder @Inject constructor() {

    companion object {
        private val EXCLUDED_DIRS = setOf(".git", ".gradle", "build", ".idea", "node_modules")
        private val ALLOWED_EXTENSIONS = setOf("kt", "kts", "java", "xml", "gradle", "json", "properties", "md")
        private val BLOCKED_FILENAMES = setOf("local.properties", ".env", "google-services.json")
        private const val MAX_TOTAL_CHARS = 32_000
    }

    fun buildContextSummary(projectRoot: File, focusedRelativePath: String? = null): String {
        val sb = StringBuilder()
        val files = projectRoot.walkTopDown()
            .onEnter { dir -> dir.name !in EXCLUDED_DIRS }
            .filter { file ->
                file.isFile &&
                    file.name !in BLOCKED_FILENAMES &&
                    file.extension.lowercase() in ALLOWED_EXTENSIONS &&
                    file.length() <= 64_000L
            }
            .sortedBy { file ->
                val rel = file.relativeTo(projectRoot).path.replace('\\', '/')
                if (rel == focusedRelativePath) 0 else 1
            }
            .toList()

        sb.appendLine("PROJECT FILE TREE (${files.size} source files):")
        files.take(60).forEach { file ->
            sb.appendLine("- ${file.relativeTo(projectRoot).path.replace('\\', '/')}")
        }
        sb.appendLine()

        var usedChars = sb.length
        for (file in files) {
            if (usedChars >= MAX_TOTAL_CHARS) break
            val rel = file.relativeTo(projectRoot).path.replace('\\', '/')
            val content = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: continue
            val snippet = if (content.length > 4_000) content.take(4_000) + "\n// ...truncated..." else content
            val block = "=== FILE: $rel ===\n$snippet\n\n"
            if (usedChars + block.length <= MAX_TOTAL_CHARS) {
                sb.append(block)
                usedChars += block.length
            }
        }
        return sb.toString()
    }
}
