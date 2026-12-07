package com.ultimatedevstudio.app.ui.builder

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultimatedevstudio.app.core.builder.BuildArtifactType
import com.ultimatedevstudio.app.core.builder.BuildErrorParser
import com.ultimatedevstudio.app.core.builder.BuildMode
import com.ultimatedevstudio.app.core.builder.CloudBuildApiClient
import com.ultimatedevstudio.app.core.builder.LocalBuildCapabilityChecker
import com.ultimatedevstudio.app.core.builder.LocalCapabilityReport
import com.ultimatedevstudio.app.core.builder.ParsedBuildError
import com.ultimatedevstudio.app.core.builder.ProjectZipPackager
import com.ultimatedevstudio.app.core.database.BuildHistoryEntity
import com.ultimatedevstudio.app.core.database.ProjectDao
import com.ultimatedevstudio.app.core.database.ProjectEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject

data class BuildConsoleUiState(
    val project: ProjectEntity? = null,
    val selectedMode: BuildMode = BuildMode.CLOUD,
    val selectedArtifact: BuildArtifactType = BuildArtifactType.DEBUG_APK,
    val cloudServerUrl: String = "http://10.0.2.2:8080",
    val cloudToken: String = "",
    val capability: LocalCapabilityReport? = null,
    val isBuilding: Boolean = false,
    val activeBuildId: String? = null,
    val logs: List<String> = emptyList(),
    val parsedErrors: List<ParsedBuildError> = emptyList(),
    val outputArtifactPath: String? = null,
    val statusText: String = "Ready to build"
)

@HiltViewModel
class BuildConsoleViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val projectDao: ProjectDao,
    private val capabilityChecker: LocalBuildCapabilityChecker,
    private val zipPackager: ProjectZipPackager,
    private val cloudClient: CloudBuildApiClient,
    private val errorParser: BuildErrorParser
) : ViewModel() {

    private val projectId: String = checkNotNull(savedStateHandle["projectId"])
    private var activeJob: Job? = null
    private var localProcess: Process? = null

    private val _uiState = MutableStateFlow(BuildConsoleUiState())
    val uiState: StateFlow<BuildConsoleUiState> = _uiState.asStateFlow()

    val buildHistory: StateFlow<List<BuildHistoryEntity>> = projectDao.observeBuildHistory(projectId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            val project = projectDao.getProjectById(projectId)
            val cap = capabilityChecker.evaluate()
            _uiState.update {
                it.copy(
                    project = project,
                    capability = cap,
                    selectedMode = if (cap.canRunLocalBuild) BuildMode.LOCAL else BuildMode.CLOUD
                )
            }
        }
    }

    fun selectMode(mode: BuildMode) {
        _uiState.update { it.copy(selectedMode = mode) }
    }

    fun selectArtifact(type: BuildArtifactType) {
        _uiState.update { it.copy(selectedArtifact = type) }
    }

    fun updateCloudServerUrl(url: String) {
        _uiState.update { it.copy(cloudServerUrl = url) }
    }

    fun updateCloudToken(token: String) {
        _uiState.update { it.copy(cloudToken = token) }
    }

    fun startBuild() {
        val state = _uiState.value
        val project = state.project ?: return
        if (state.isBuilding) return

        activeJob = viewModelScope.launch {
            val runId = UUID.randomUUID().toString()
            val startedAt = System.currentTimeMillis()
            _uiState.update {
                it.copy(
                    isBuilding = true,
                    activeBuildId = runId,
                    logs = listOf("[Build $runId] Mode: ${state.selectedMode.label} • Task: ${state.selectedArtifact.gradleTask}"),
                    parsedErrors = emptyList(),
                    outputArtifactPath = null,
                    statusText = "Building..."
                )
            }
            projectDao.upsertBuildRecord(
                BuildHistoryEntity(
                    id = runId,
                    projectId = project.id,
                    mode = state.selectedMode.name,
                    buildType = state.selectedArtifact.name,
                    status = "RUNNING",
                    startedAtEpochMs = startedAt
                )
            )

            if (state.selectedMode == BuildMode.LOCAL) {
                runLocalBuild(project, runId, startedAt, state.selectedArtifact)
            } else {
                runCloudBuild(project, runId, startedAt, state.selectedArtifact, state.cloudServerUrl, state.cloudToken)
            }
        }
    }

    private suspend fun runLocalBuild(
        project: ProjectEntity,
        runId: String,
        startedAt: Long,
        artifactType: BuildArtifactType
    ) {
        val cap = capabilityChecker.evaluate()
        if (!cap.canRunLocalBuild) {
            appendLog("Local compilation cannot run on this device:")
            cap.blockers.forEach { appendLog("  - $it") }
            appendLog("Switch to Cloud Build mode to compile this project in an isolated container.")
            finishBuild(project.id, runId, BuildMode.LOCAL, artifactType, startedAt, false, null, "Local toolchain unavailable")
            return
        }

        val projectRoot = File(project.rootPath)
        val gradlew = File(projectRoot, "gradlew")
        if (!gradlew.exists()) {
            appendLog("No gradlew script found in project root. Use Cloud Build (which injects Gradle 9.6.0 automatically).")
            finishBuild(project.id, runId, BuildMode.LOCAL, artifactType, startedAt, false, null, "Missing gradlew")
            return
        }

        val exitCode = withContext(Dispatchers.IO) {
            gradlew.setExecutable(true)
            val pb = ProcessBuilder("./gradlew", artifactType.gradleTask, "--no-daemon")
                .directory(projectRoot)
                .redirectErrorStream(true)
            pb.environment()["JAVA_HOME"] = File(context.filesDir, "toolchains/jdk17").absolutePath
            pb.environment()["ANDROID_SDK_ROOT"] = File(context.filesDir, "toolchains/android-sdk").absolutePath
            val proc = pb.start()
            localProcess = proc
            proc.inputStream.bufferedReader().forEachLine { line ->
                appendLog(redactSecrets(line))
            }
            proc.waitFor()
        }
        localProcess = null

        val success = exitCode == 0
        val artifact = if (success) findBuiltArtifact(projectRoot, artifactType) else null
        finishBuild(
            project.id,
            runId,
            BuildMode.LOCAL,
            artifactType,
            startedAt,
            success,
            artifact?.absolutePath,
            if (success) "Local build succeeded" else "Local build failed (exit $exitCode)"
        )
    }

    private suspend fun runCloudBuild(
        project: ProjectEntity,
        runId: String,
        startedAt: Long,
        artifactType: BuildArtifactType,
        serverUrl: String,
        token: String
    ) {
        appendLog("Packaging project source (excluding build caches and private signing keys)...")
        val tempZip = File(context.cacheDir, "cloud_upload_$runId.zip")
        val packaged = runCatching {
            zipPackager.packageForCloudUpload(File(project.rootPath), tempZip)
        }.getOrElse { err ->
            appendLog("Packaging failed: ${err.message}")
            finishBuild(project.id, runId, BuildMode.CLOUD, artifactType, startedAt, false, null, "Packaging failed")
            return
        }
        appendLog("Uploading ${packaged.length() / 1024} KB to $serverUrl ...")

        val enqueueResult = cloudClient.enqueueBuild(serverUrl, token.ifBlank { null }, packaged, artifactType)
        tempZip.delete()

        val remote = enqueueResult.getOrElse { err ->
            appendLog("Cloud upload failed: ${err.message}")
            finishBuild(project.id, runId, BuildMode.CLOUD, artifactType, startedAt, false, null, "Upload failed")
            return
        }

        _uiState.update { it.copy(activeBuildId = remote.buildId) }
        appendLog("Queued on cloud server (buildId=${remote.buildId}). Streaming live logs...")

        var buildSucceeded = false
        cloudClient.streamBuildLogs(serverUrl, token.ifBlank { null }, remote.buildId).collect { line ->
            appendLog(redactSecrets(line))
            if (line.contains("BUILD SUCCESSFUL", ignoreCase = true)) {
                buildSucceeded = true
            }
        }

        var downloadedPath: String? = null
        if (buildSucceeded) {
            val ext = if (artifactType == BuildArtifactType.RELEASE_AAB) "aab" else "apk"
            val fileName = "${project.name.replace(Regex("[^A-Za-z0-9_-]"), "_")}_${remote.buildId.take(8)}.$ext"
            cloudClient.downloadArtifact(serverUrl, token.ifBlank { null }, remote.buildId, fileName)
                .onSuccess { file ->
                    downloadedPath = file.absolutePath
                    appendLog("Downloaded artifact: ${file.name} (${file.length() / 1024} KB)")
                }
                .onFailure { err ->
                    appendLog("Artifact download error: ${err.message}")
                }
        }

        finishBuild(
            project.id,
            runId,
            BuildMode.CLOUD,
            artifactType,
            startedAt,
            buildSucceeded,
            downloadedPath,
            if (buildSucceeded) "Cloud build succeeded" else "Cloud build failed"
        )
    }

    fun cancelBuild() {
        val state = _uiState.value
        localProcess?.destroyForcibly()
        localProcess = null
        activeJob?.cancel()
        val remoteId = state.activeBuildId
        if (state.selectedMode == BuildMode.CLOUD && remoteId != null) {
            viewModelScope.launch {
                cloudClient.cancelBuild(state.cloudServerUrl, state.cloudToken.ifBlank { null }, remoteId)
            }
        }
        appendLog("Build cancelled by user.")
        _uiState.update { it.copy(isBuilding = false, statusText = "Cancelled") }
    }

    fun installOutputApk() {
        val path = _uiState.value.outputArtifactPath ?: return
        cloudClient.launchApkInstallHandoff(File(path))
            .onFailure { err -> appendLog("Install handoff failed: ${err.message}") }
    }

    private suspend fun finishBuild(
        projectId: String,
        runId: String,
        mode: BuildMode,
        artifactType: BuildArtifactType,
        startedAt: Long,
        success: Boolean,
        artifactPath: String?,
        summary: String
    ) {
        val parsed = errorParser.parseLogs(_uiState.value.logs)
        val status = if (success) "SUCCESS" else "FAILED"
        val now = System.currentTimeMillis()
        projectDao.upsertBuildRecord(
            BuildHistoryEntity(
                id = runId,
                projectId = projectId,
                mode = mode.name,
                buildType = artifactType.name,
                status = status,
                startedAtEpochMs = startedAt,
                finishedAtEpochMs = now,
                artifactPath = artifactPath,
                summary = summary
            )
        )
        projectDao.updateBuildStatus(projectId, status, now)
        _uiState.update {
            it.copy(
                isBuilding = false,
                parsedErrors = parsed,
                outputArtifactPath = artifactPath,
                statusText = summary
            )
        }
    }

    private fun appendLog(line: String) {
        _uiState.update { state ->
            val updated = (state.logs + line).takeLast(1500)
            state.copy(logs = updated)
        }
    }

    private fun findBuiltArtifact(projectRoot: File, type: BuildArtifactType): File? {
        val ext = if (type == BuildArtifactType.RELEASE_AAB) "aab" else "apk"
        return File(projectRoot, "app/build/outputs")
            .walkTopDown()
            .firstOrNull { it.isFile && it.extension.equals(ext, ignoreCase = true) }
    }

    private fun redactSecrets(line: String): String {
        return line.replace(Regex("""(storePassword|keyPassword|token|secret)\s*[=:]\s*\S+""", RegexOption.IGNORE_CASE), "$1=***REDACTED***")
    }
}
