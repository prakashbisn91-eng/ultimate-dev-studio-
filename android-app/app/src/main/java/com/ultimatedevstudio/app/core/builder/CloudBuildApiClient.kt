package com.ultimatedevstudio.app.core.builder

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class CloudBuildEnqueueResponse(
    val buildId: String,
    val status: String
)

@Singleton
class CloudBuildApiClient @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS) // Required for long-lived SSE streams
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    suspend fun enqueueBuild(
        serverBaseUrl: String,
        bearerToken: String?,
        projectZip: File,
        artifactType: BuildArtifactType
    ): Result<CloudBuildEnqueueResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val base = serverBaseUrl.trimEnd('/')
            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("buildType", artifactType.name)
                .addFormDataPart(
                    "project",
                    projectZip.name,
                    projectZip.asRequestBody("application/zip".toMediaType())
                )
                .build()

            val reqBuilder = Request.Builder()
                .url("$base/api/v1/builds")
                .post(body)
            if (!bearerToken.isNullOrBlank()) {
                reqBuilder.header("Authorization", "Bearer $bearerToken")
            }

            client.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Cloud server returned HTTP ${resp.code}: $raw")
                }
                json.decodeFromString<CloudBuildEnqueueResponse>(raw)
            }
        }
    }

    fun streamBuildLogs(
        serverBaseUrl: String,
        bearerToken: String?,
        buildId: String
    ): Flow<String> = callbackFlow {
        val base = serverBaseUrl.trimEnd('/')
        val reqBuilder = Request.Builder()
            .url("$base/api/v1/builds/$buildId/logs")
            .header("Accept", "text/event-stream")
        if (!bearerToken.isNullOrBlank()) {
            reqBuilder.header("Authorization", "Bearer $bearerToken")
        }

        val listener = object : EventSourceListener() {
            override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                trySend(data)
                if (type == "done") {
                    eventSource.cancel()
                    close()
                }
            }

            override fun onClosed(eventSource: EventSource) {
                close()
            }

            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                trySend("[SSE closed] ${t?.message ?: response?.message ?: "Disconnected"}")
                close()
            }
        }

        val source = EventSources.createFactory(client).newEventSource(reqBuilder.build(), listener)
        awaitClose { source.cancel() }
    }

    suspend fun cancelBuild(serverBaseUrl: String, bearerToken: String?, buildId: String) =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = serverBaseUrl.trimEnd('/')
                val reqBuilder = Request.Builder()
                    .url("$base/api/v1/builds/$buildId/cancel")
                    .post(okhttp3.RequestBody.create(null, ByteArray(0)))
                if (!bearerToken.isNullOrBlank()) {
                    reqBuilder.header("Authorization", "Bearer $bearerToken")
                }
                client.newCall(reqBuilder.build()).execute().close()
            }
        }

    suspend fun downloadArtifact(
        serverBaseUrl: String,
        bearerToken: String?,
        buildId: String,
        fileName: String
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val base = serverBaseUrl.trimEnd('/')
            val reqBuilder = Request.Builder().url("$base/api/v1/builds/$buildId/artifact")
            if (!bearerToken.isNullOrBlank()) {
                reqBuilder.header("Authorization", "Bearer $bearerToken")
            }
            val outDir = File(context.filesDir, "artifacts").apply { mkdirs() }
            val outFile = File(outDir, fileName)
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("Artifact download failed (HTTP ${resp.code})")
                val stream = resp.body?.byteStream() ?: throw IllegalStateException("Empty artifact response")
                FileOutputStream(outFile).use { fos -> stream.copyTo(fos) }
            }
            outFile
        }
    }

    fun launchApkInstallHandoff(apkFile: File): Result<Unit> = runCatching {
        require(apkFile.exists()) { "APK file not found: ${apkFile.name}" }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
