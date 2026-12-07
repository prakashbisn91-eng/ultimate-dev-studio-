package com.ultimatedevstudio.app.core.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class GeminiAssistantReply(
    val explanationText: String,
    val proposedChanges: List<ProposedFileChange>
)

@Singleton
class GeminiApiClient @Inject constructor() {

    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    private val fileBlockRegex = Regex(
        """<<<FILE_CHANGE\s+path="([^"]+)"\s+purpose="([^"]+)">>>\r?\n(.*?)\r?\n<<<END_FILE_CHANGE>>>""",
        setOf(RegexOption.DOT_MATCHES_ALL)
    )

    suspend fun askGemini(
        apiKey: String,
        modelName: String,
        userPrompt: String,
        projectContext: String?
    ): Result<GeminiAssistantReply> = withContext(Dispatchers.IO) {
        runCatching {
            require(apiKey.isNotBlank()) { "Please configure your Gemini API key first." }

            val systemRules = """
                You are the integrated Senior Android AI Coding Assistant inside Ultimate Dev Studio.
                - Never claim code compiles unless a real Gradle build has completed.
                - When proposing file edits or new files, wrap each complete updated file strictly inside:
                  <<<FILE_CHANGE path="relative/path/File.kt" purpose="Short explanation">>>
                  <complete file contents>
                  <<<END_FILE_CHANGE>>>
                - Keep explanations concise and technically accurate.
            """.trimIndent()

            val fullPrompt = buildString {
                appendLine(systemRules)
                if (!projectContext.isNullOrBlank()) {
                    appendLine()
                    appendLine("USER-AUTHORIZED PROJECT CONTEXT:")
                    appendLine(projectContext)
                }
                appendLine()
                appendLine("USER REQUEST:")
                appendLine(userPrompt)
            }

            val payload = buildJsonObject {
                put("contents", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("parts", buildJsonArray {
                            add(buildJsonObject {
                                put("text", fullPrompt)
                            })
                        })
                    })
                })
            }

            val safeModel = modelName.trim().ifBlank { "gemini-2.5-flash" }
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$safeModel:generateContent"
            val req = Request.Builder()
                .url(url)
                .header("x-goog-api-key", apiKey.trim())
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Gemini API HTTP ${resp.code}: ${raw.take(300)}")
                }
                val root = json.parseToJsonElement(raw).jsonObject
                val text = extractResponseText(root)
                parseStructuredReply(text)
            }
        }
    }

    private fun extractResponseText(root: JsonObject): String {
        val candidates = root["candidates"]?.jsonArray ?: return "No response returned by Gemini."
        val first = candidates.firstOrNull()?.jsonObject ?: return "No response candidate."
        val parts = first["content"]?.jsonObject?.get("parts")?.jsonArray ?: return ""
        return parts.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.content }.joinToString("\n")
    }

    internal fun parseStructuredReply(rawText: String): GeminiAssistantReply {
        val changes = fileBlockRegex.findAll(rawText).map { m ->
            ProposedFileChange(
                relativePath = m.groupValues[1].trim().removePrefix("/"),
                purpose = m.groupValues[2].trim(),
                proposedContent = m.groupValues[3]
            )
        }.toList()

        val cleanedText = fileBlockRegex.replace(rawText, "").trim()
            .ifBlank { "Proposed ${changes.size} file change(s). Review the diff below before applying." }

        return GeminiAssistantReply(
            explanationText = cleanedText,
            proposedChanges = changes
        )
    }
}
