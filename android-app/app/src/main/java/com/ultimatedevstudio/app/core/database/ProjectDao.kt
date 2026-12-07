package com.ultimatedevstudio.app.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {

    @Query("SELECT * FROM projects ORDER BY lastModifiedEpochMs DESC")
    fun observeAllProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE name LIKE '%' || :query || '%' OR applicationId LIKE '%' || :query || '%' ORDER BY lastModifiedEpochMs DESC")
    fun searchProjects(query: String): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :projectId LIMIT 1")
    suspend fun getProjectById(projectId: String): ProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProject(project: ProjectEntity)

    @Query("UPDATE projects SET lastModifiedEpochMs = :timestampMs WHERE id = :projectId")
    suspend fun touchLastModified(projectId: String, timestampMs: Long)

    @Query("UPDATE projects SET lastBuildStatus = :status, lastModifiedEpochMs = :timestampMs WHERE id = :projectId")
    suspend fun updateBuildStatus(projectId: String, status: String, timestampMs: Long)

    @Query("DELETE FROM projects WHERE id = :projectId")
    suspend fun deleteProjectById(projectId: String)

    @Query("SELECT * FROM build_history WHERE projectId = :projectId ORDER BY startedAtEpochMs DESC LIMIT 20")
    fun observeBuildHistory(projectId: String): Flow<List<BuildHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBuildRecord(record: BuildHistoryEntity)
}
