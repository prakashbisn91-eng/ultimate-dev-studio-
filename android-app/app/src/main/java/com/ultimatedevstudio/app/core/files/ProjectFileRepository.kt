package com.ultimatedevstudio.app.core.files

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class FileNode(
    val name: String,
    val absolutePath: String,
    val relativePath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val depth: Int
)

data class SearchHit(
    val filePath: String,
    val relativePath: String,
    val lineNumber: Int,
    val previewLine: String
)

@Singleton
class ProjectFileRepository @Inject constructor() {

    companion object {
        private const val MAX_EDITABLE_FILE_BYTES = 5L * 1024L * 1024L // 5 MB low-RAM guard
        private val IGNORED_DIRS = setOf(".git", ".gradle", "build", "node_modules", ".idea")
        private val BINARY_EXTENSIONS = setOf(
            "png", "jpg", "jpeg", "webp", "gif", "ico", "jar", "aar", "apk", "aab",
            "dex", "so", "class", "zip", "keystore", "jks", "ttf", "otf", "mp3", "mp4"
        )
    }

    suspend fun listChildren(
        projectRoot: File,
        directory: File,
        depth: Int,
        showHidden: Boolean = false
    ): List<FileNode> = withContext(Dispatchers.IO) {
        ensureWithinRoot(projectRoot, directory)
        val entries = directory.listFiles() ?: return@withContext emptyList()
        entries
            .filter { file ->
                if (file.isDirectory && !showHidden && file.name in IGNORED_DIRS) return@filter false
                true
            }
            .sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
            .map { file ->
                FileNode(
                    name = file.name,
                    absolutePath = file.absolutePath,
                    relativePath = file.relativeTo(projectRoot).path.replace('\\', '/'),
                    isDirectory = file.isDirectory,
                    sizeBytes = if (file.isFile) file.length() else 0L,
                    depth = depth
                )
            }
    }

    suspend fun readTextFile(projectRoot: File, file: File): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureWithinRoot(projectRoot, file)
            require(file.isFile) { "Target is not a file: ${file.name}" }
            require(file.extension.lowercase() !in BINARY_EXTENSIONS) {
                "Binary file (${file.extension}) cannot be edited as plain text."
            }
            require(file.length() <= MAX_EDITABLE_FILE_BYTES) {
                "File exceeds 5 MB safe mobile editor limit (${file.length() / (1024 * 1024)} MB)."
            }
            file.readText(Charsets.UTF_8)
        }
    }

    suspend fun writeTextFile(projectRoot: File, file: File, content: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                ensureWithinRoot(projectRoot, file)
                file.parentFile?.mkdirs()
                file.writeText(content, Charsets.UTF_8)
            }
        }

    suspend fun createFile(projectRoot: File, parentDir: File, name: String): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                validateEntryName(name)
                val target = File(parentDir, name)
                ensureWithinRoot(projectRoot, target)
                require(!target.exists()) { "A file or folder named '$name' already exists." }
                target.parentFile?.mkdirs()
                target.createNewFile()
                target
            }
        }

    suspend fun createFolder(projectRoot: File, parentDir: File, name: String): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                validateEntryName(name)
                val target = File(parentDir, name)
                ensureWithinRoot(projectRoot, target)
                require(!target.exists()) { "A file or folder named '$name' already exists." }
                require(target.mkdirs()) { "Failed to create folder '$name'." }
                target
            }
        }

    suspend fun renameEntry(projectRoot: File, target: File, newName: String): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                validateEntryName(newName)
                ensureWithinRoot(projectRoot, target)
                val destination = File(target.parentFile ?: projectRoot, newName)
                ensureWithinRoot(projectRoot, destination)
                require(!destination.exists()) { "'$newName' already exists." }
                require(target.renameTo(destination)) { "Could not rename '${target.name}'." }
                destination
            }
        }

    suspend fun deleteEntry(projectRoot: File, target: File): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                ensureWithinRoot(projectRoot, target)
                require(target.canonicalPath != projectRoot.canonicalPath) {
                    "Cannot delete the project root directory from the file explorer."
                }
                require(target.deleteRecursively()) { "Failed to delete '${target.name}'." }
            }
        }

    suspend fun searchInProject(
        projectRoot: File,
        query: String,
        maxResults: Int = 100
    ): List<SearchHit> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val hits = mutableListOf<SearchHit>()
        projectRoot.walkTopDown()
            .onEnter { dir -> dir.name !in IGNORED_DIRS }
            .filter { file ->
                file.isFile &&
                    file.length() <= 1_000_000L &&
                    file.extension.lowercase() !in BINARY_EXTENSIONS
            }
            .forEach { file ->
                if (hits.size >= maxResults) return@forEach
                runCatching {
                    file.bufferedReader(Charsets.UTF_8).useLines { lines ->
                        lines.forEachIndexed { idx, line ->
                            if (hits.size < maxResults && line.contains(query, ignoreCase = true)) {
                                hits += SearchHit(
                                    filePath = file.absolutePath,
                                    relativePath = file.relativeTo(projectRoot).path.replace('\\', '/'),
                                    lineNumber = idx + 1,
                                    previewLine = line.trim().take(120)
                                )
                            }
                        }
                    }
                }
            }
        hits
    }

    private fun validateEntryName(name: String) {
        require(name.isNotBlank() && !name.contains('/') && !name.contains('\\') && name != "." && name != "..") {
            "Invalid name: '$name'"
        }
    }

    private fun ensureWithinRoot(root: File, target: File) {
        val rootPath = root.canonicalPath
        val targetPath = target.canonicalPath
        if (targetPath != rootPath && !targetPath.startsWith(rootPath + File.separator)) {
            throw SecurityException("Path escapes project boundary: ${target.name}")
        }
    }
}
