package com.ultimatedevstudio.app.core.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "build_history",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class BuildHistoryEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val mode: String, // LOCAL or CLOUD
    val buildType: String, // DEBUG_APK, RELEASE_APK, AAB
    val status: String, // QUEUED, RUNNING, SUCCESS, FAILED, CANCELLED
    val startedAtEpochMs: Long,
    val finishedAtEpochMs: Long? = null,
    val artifactPath: String? = null,
    val summary: String = ""
)
