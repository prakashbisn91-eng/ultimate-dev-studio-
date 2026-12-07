package com.ultimatedevstudio.app.core.database

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val rootPath: String,
    val projectType: String,
    val applicationId: String,
    val lastModifiedEpochMs: Long,
    val createdAtEpochMs: Long,
    val lastBuildStatus: String = "NEVER_BUILT",
    val gitRemoteUrl: String? = null
)
