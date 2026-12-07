package com.ultimatedevstudio.app.core.ai

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Computes line-by-line diffs, creates mandatory backup checkpoints before applying AI edits,
 * and supports deterministic rollback of any applied checkpoint.
 */
@Singleton
class SafeCodePatchEngine @Inject constructor() {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    fun buildReview(projectRoot: File, change: ProposedFileChange): PendingChangeReview {
        val target = resolveSafeTarget(projectRoot, change.relativePath)
        val isNew = !target.exists()
        val oldLines = if (isNew) emptyList() else target.readLines(Charsets.UTF_8)
        val newLines = change.proposedContent.lines()
        val diff = computeLineDiff(oldLines, newLines)

        return PendingChangeReview(
            id = UUID.randomUUID().toString(),
            change = change,
            isNewFile = isNew,
            diffLines = diff
        )
    }

    fun applyWithCheckpoint(
        projectRoot: File,
        checkpointsBaseDir: File,
        change: ProposedFileChange
    ): CheckpointRecord {
        val target = resolveSafeTarget(projectRoot, change.relativePath)
        val checkpointId = "cp_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val cpDir = File(checkpointsBaseDir, checkpointId).apply { mkdirs() }

        val newlyCreated = mutableListOf<String>()
        if (target.exists()) {
            val backupFile = File(cpDir, "backup/${change.relativePath}")
            backupFile.parentFile?.mkdirs()
            target.copyTo(backupFile, overwrite = true)
        } else {
            newlyCreated += change.relativePath
        }

        val record = CheckpointRecord(
            checkpointId = checkpointId,
            createdAtMs = System.currentTimeMillis(),
            affectedRelativePaths = listOf(change.relativePath),
            newlyCreatedPaths = newlyCreated
        )
        File(cpDir, "checkpoint.json").writeText(json.encodeToString(record), Charsets.UTF_8)

        target.parentFile?.mkdirs()
        target.writeText(change.proposedContent, Charsets.UTF_8)
        return record
    }

    fun rollbackCheckpoint(
        projectRoot: File,
        checkpointsBaseDir: File,
        checkpointId: String
    ): Result<Unit> = runCatching {
        val cpDir = File(checkpointsBaseDir, checkpointId)
        val metaFile = File(cpDir, "checkpoint.json")
        require(metaFile.exists()) { "Checkpoint metadata not found: $checkpointId" }
        val record = json.decodeFromString<CheckpointRecord>(metaFile.readText(Charsets.UTF_8))

        record.affectedRelativePaths.forEach { rel ->
            val target = resolveSafeTarget(projectRoot, rel)
            if (rel in record.newlyCreatedPaths) {
                target.delete()
            } else {
                val backupFile = File(cpDir, "backup/$rel")
                require(backupFile.exists()) { "Backup file missing for $rel" }
                target.parentFile?.mkdirs()
                backupFile.copyTo(target, overwrite = true)
            }
        }
    }

    internal fun computeLineDiff(oldLines: List<String>, newLines: List<String>): List<DiffLine> {
        val diff = mutableListOf<DiffLine>()
        val maxLen = maxOf(oldLines.size, newLines.size)
        for (i in 0 until maxLen) {
            val oldLine = oldLines.getOrNull(i)
            val newLine = newLines.getOrNull(i)
            when {
                oldLine == newLine && oldLine != null -> diff += DiffLine(DiffLineType.UNCHANGED, i + 1, oldLine)
                else -> {
                    if (oldLine != null) diff += DiffLine(DiffLineType.REMOVED, i + 1, oldLine)
                    if (newLine != null) diff += DiffLine(DiffLineType.ADDED, i + 1, newLine)
                }
            }
        }
        return diff
    }

    private fun resolveSafeTarget(projectRoot: File, relativePath: String): File {
        require(!relativePath.startsWith("/") && !relativePath.contains("..")) {
            "Blocked unsafe relative path: $relativePath"
        }
        val target = File(projectRoot, relativePath)
        val rootCanonical = projectRoot.canonicalPath + File.separator
        if (!target.canonicalPath.startsWith(rootCanonical)) {
            throw SecurityException("AI file path escapes project boundary: $relativePath")
        }
        return target
    }
}
