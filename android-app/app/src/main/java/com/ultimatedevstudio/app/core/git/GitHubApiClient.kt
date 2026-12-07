package com.ultimatedevstudio.app.core.git

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class GitHubCommitSummary(
    val sha: String,
    val message: String,
    val author: String,
    val dateIso: String
)

@Singleton
class GitHubApiClient @Inject constructor() {

    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun downloadRepositoryZip(
        owner: String,
        repo: String,
        branch: String,
        token: String?,
        destinationZip: File
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanOwner = owner.trim()
            val cleanRepo = repo.trim()
            val cleanBranch = branch.trim().ifBlank { "main" }
            require(cleanOwner.matches(Regex("""^[A-Za-z0-9_.-]+$"""))) { "Invalid GitHub owner." }
            require(cleanRepo.matches(Regex("""^[A-Za-z0-9_.-]+$"""))) { "Invalid GitHub repository name." }

            val url = "https://api.github.com/repos/$cleanOwner/$cleanRepo/zipball/$cleanBranch"
            val reqBuilder = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "UltimateDevStudio-Android")
            if (!token.isNullOrBlank()) {
                reqBuilder.header("Authorization", "Bearer ${token.trim()}")
            }

            destinationZip.parentFile?.mkdirs()
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("GitHub returned HTTP ${resp.code}. Check owner/repo, branch, or token.")
                }
                val stream = resp.body?.byteStream() ?: throw IllegalStateException("Empty ZIP stream from GitHub.")
                FileOutputStream(destinationZip).use { fos -> stream.copyTo(fos) }
            }
            destinationZip
        }
    }

    suspend fun fetchRecentCommits(
        owner: String,
        repo: String,
        branch: String,
        token: String?
    ): Result<List<GitHubCommitSummary>> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://api.github.com/repos/${owner.trim()}/${repo.trim()}/commits?sha=${branch.trim().ifBlank { "main" }}&per_page=15"
            val reqBuilder = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "UltimateDevStudio-Android")
            if (!token.isNullOrBlank()) {
                reqBuilder.header("Authorization", "Bearer ${token.trim()}")
            }
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException("GitHub API HTTP ${resp.code}")
                val arr = json.parseToJsonElement(raw).jsonArray
                arr.map { el ->
                    val obj = el.jsonObject
                    val commit = obj["commit"]?.jsonObject
                    val authorObj = commit?.get("author")?.jsonObject
                    GitHubCommitSummary(
                        sha = obj["sha"]?.jsonPrimitive?.content?.take(7) ?: "-------",
                        message = commit?.get("message")?.jsonPrimitive?.content?.lineSequence()?.firstOrNull() ?: "",
                        author = authorObj?.get("name")?.jsonPrimitive?.content ?: "Unknown",
                        dateIso = authorObj?.get("date")?.jsonPrimitive?.content ?: ""
                    )
                }
            }
        }
    }
}
