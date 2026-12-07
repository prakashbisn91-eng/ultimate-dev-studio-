package com.ultimatedevstudio.app.core.updater

import com.ultimatedevstudio.app.core.builder.ProjectZipPackager
import com.ultimatedevstudio.app.core.importer.SafeZipProjectImporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import javax.inject.Inject
import javax.inject.Singleton

data class BackupSnapshotInfo(
    val fileName: String,
    val absolutePath: String,
    val sizeKb: Long,
    val createdAtMs: Long
)

@Singleton
class ProjectBackupManager @Inject constructor(
    private val packager: ProjectZipPackager,
    private val safeImporter: SafeZipProjectImporter
) {
    suspend fun createSnapshot(projectRoot: File, backupsDir: File): Result<BackupSnapshotInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                backupsDir.mkdirs()
                val ts = System.currentTimeMillis()
                val outZip = File(backupsDir, "snapshot_$ts.zip")
                packager.packageForCloudUpload(projectRoot, outZip)
                BackupSnapshotInfo(
                    fileName = outZip.name,
                    absolutePath = outZip.absolutePath,
                    sizeKb = (outZip.length() / 1024L).coerceAtLeast(1L),
                    createdAtMs = ts
                )
            }
        }

    suspend fun listSnapshots(backupsDir: File): List<BackupSnapshotInfo> = withContext(Dispatchers.IO) {
        backupsDir.listFiles { f -> f.isFile && f.extension == "zip" }
            ?.sortedByDescending { it.lastModified() }
            ?.map { f ->
                BackupSnapshotInfo(
                    fileName = f.name,
                    absolutePath = f.absolutePath,
                    sizeKb = (f.length() / 1024L).coerceAtLeast(1L),
                    createdAtMs = f.lastModified()
                )
            }
            ?: emptyList()
    }

    suspend fun restoreSnapshot(snapshotZip: File, projectRoot: File, projectName: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(snapshotZip.exists()) { "Backup snapshot not found." }
                FileInputStream(snapshotZip).use { fis ->
                    safeImporter.extractAndInspect(fis, projectRoot, projectName)
                }
                Unit
            }
        }
}
