package com.ultimatedevstudio.app.core.editor

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persists dirty editor buffers to app-private autosave storage for crash recovery.
 */
@Singleton
class AutosaveRecoveryManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private fun snapshotFile(projectId: String, filePath: String): File {
        val dir = File(context.filesDir, "autosave/$projectId").apply { mkdirs() }
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(filePath.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(24)
        return File(dir, "$hash.tmp")
    }

    suspend fun saveDraft(projectId: String, filePath: String, content: String) =
        withContext(Dispatchers.IO) {
            runCatching {
                snapshotFile(projectId, filePath).writeText(content, Charsets.UTF_8)
            }
        }

    suspend fun loadDraftIfExists(projectId: String, filePath: String): String? =
        withContext(Dispatchers.IO) {
            val file = snapshotFile(projectId, filePath)
            if (file.exists()) runCatching { file.readText(Charsets.UTF_8) }.getOrNull() else null
        }

    suspend fun clearDraft(projectId: String, filePath: String) =
        withContext(Dispatchers.IO) {
            runCatching { snapshotFile(projectId, filePath).delete() }
        }
}
