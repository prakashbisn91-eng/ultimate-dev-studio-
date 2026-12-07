package com.ultimatedevstudio.app.core.builder

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Packages a local project into a clean ZIP for Cloud Build upload.
 * Strictly excludes build caches and private signing keystores (.jks, .keystore, .p12).
 */
@Singleton
class ProjectZipPackager @Inject constructor() {

    companion object {
        private val EXCLUDED_DIRS = setOf(".git", ".gradle", "build", ".idea")
        private val EXCLUDED_EXTENSIONS = setOf("jks", "keystore", "p12", "pem", "key")
    }

    suspend fun packageForCloudUpload(projectRoot: File, outputZip: File): File =
        withContext(Dispatchers.IO) {
            outputZip.parentFile?.mkdirs()
            val buffer = ByteArray(8192)
            ZipOutputStream(BufferedOutputStream(FileOutputStream(outputZip))).use { zos ->
                projectRoot.walkTopDown()
                    .onEnter { dir -> dir.name !in EXCLUDED_DIRS }
                    .filter { file ->
                        file.isFile && file.extension.lowercase() !in EXCLUDED_EXTENSIONS
                    }
                    .forEach { file ->
                        val relPath = file.relativeTo(projectRoot).path.replace('\\', '/')
                        zos.putNextEntry(ZipEntry(relPath))
                        FileInputStream(file).use { fis ->
                            var read: Int
                            while (fis.read(buffer).also { read = it } != -1) {
                                zos.write(buffer, 0, read)
                            }
                        }
                        zos.closeEntry()
                    }
            }
            outputZip
        }
}
