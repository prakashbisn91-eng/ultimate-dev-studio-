package com.ultimatedevstudio.app.core.ai

import kotlinx.serialization.Serializable

enum class DiffLineType { UNCHANGED, ADDED, REMOVED }

data class DiffLine(
    val type: DiffLineType,
    val lineNumber: Int?,
    val text: String
)

@Serializable
data class ProposedFileChange(
    val relativePath: String,
    val purpose: String,
    val proposedContent: String
)

data class PendingChangeReview(
    val id: String,
    val change: ProposedFileChange,
    val isNewFile: Boolean,
    val diffLines: List<DiffLine>,
    val status: ChangeDecision = ChangeDecision.PENDING
)

enum class ChangeDecision { PENDING, APPLIED, REJECTED }

data class AiChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val timestampMs: Long = System.currentTimeMillis()
)

@Serializable
data class CheckpointRecord(
    val checkpointId: String,
    val createdAtMs: Long,
    val affectedRelativePaths: List<String>,
    val newlyCreatedPaths: List<String>
)
