package com.arcflow.archiver.data

import android.content.Context
import android.os.Environment
import android.os.StatFs
import android.util.LruCache
import com.arcflow.archiver.data.model.ArchiveFormat
import com.arcflow.archiver.data.model.CompressionLevel
import com.arcflow.archiver.data.model.FileCategory
import com.arcflow.archiver.data.model.FileClassifier
import com.arcflow.archiver.data.model.FileItem
import com.arcflow.archiver.data.model.SortConfig
import com.arcflow.archiver.data.model.SortField
import com.arcflow.archiver.engine.ArchiveEngine
import com.arcflow.archiver.engine.CompressRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes
import kotlin.coroutines.coroutineContext

data class StorageStats(
    val totalBytes: Long,
    val freeBytes: Long,
    val usedBytes: Long
) {
    val usedFraction: Float
        get() = if (totalBytes <= 0L) 0f else (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
}

/**
 * Optimized filesystem repository using Java NIO DirectoryStream + BasicFileAttributes
 * to avoid redundant stat() syscalls, LruCache for directory counts, and FileChannel.transferTo
 * zero-copy file transfers.
 */
class FileRepository(
    private val context: Context,
    private val archiveEngine: ArchiveEngine
) {
    private val childCountCache = LruCache<String, Int>(256)

    val demoRoot: File
        get() = File(context.filesDir, "ArcFlow Workspace").apply { if (!exists()) mkdirs() }

    val primaryExternalRoot: File
        get() = Environment.getExternalStorageDirectory()

    fun getStorageStats(path: File): StorageStats {
        return try {
            val target = if (path.exists()) path else context.filesDir
            val stat = StatFs(target.absolutePath)
            val total = stat.totalBytes
            val free = stat.availableBytes
            StorageStats(totalBytes = total, freeBytes = free, usedBytes = (total - free).coerceAtLeast(0L))
        } catch (_: Exception) {
            StorageStats(0L, 0L, 0L)
        }
    }

    /**
     * Populates a small, real workspace with sample ZIP / TAR.GZ archives on first launch
     * so users can immediately inspect, extract, test, and benchmark ArcFlow.
     */
    suspend fun ensureDemoWorkspace() = withContext(Dispatchers.IO) {
        val marker = File(demoRoot, ".seeded_v1")
        if (marker.exists()) return@withContext

        val docsDir = File(demoRoot, "Documents").apply { mkdirs() }
        val assetsDir = File(demoRoot, "Assets").apply { mkdirs() }
        File(demoRoot, "Extracted").mkdirs()

        File(docsDir, "README.md").writeText(
            """
            # Welcome to ArcFlow
            
            A high-speed, Material You archive manager built for Android.
            
            ## Optimizations Built In
            - Multi-threaded random-access ZIP extraction
            - Lock-free reusable byte buffer pooling (64 KB – 1 MB)
            - Directory creation cache (eliminates redundant syscalls)
            - Zip Slip path traversal & Zip Bomb ratio protection
            - Zero-copy FileChannel transfers
            """.trimIndent()
        )
        File(docsDir, "benchmark_notes.txt").writeText(
            "Open Settings → Run Live Benchmark to compare single-threaded 8 KB extraction against ArcFlow's pooled parallel engine.\n"
        )
        File(assetsDir, "theme_tokens.json").writeText(
            """
            {
              "material": "Material 3 Dynamic Color",
              "adaptive": true,
              "typography": "tabular-numerals",
              "defaultBufferKb": 256
            }
            """.trimIndent()
        )
        File(assetsDir, "icon_spec.svg").writeText(
            """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24"><rect width="24" height="24" rx="6" fill="#1A73E8"/></svg>"""
        )

        // Create real sample archives (ZIP & TAR.GZ)
        try {
            val sampleZip = File(demoRoot, "ArcFlow_Sample_Pack.zip")
            archiveEngine.compress(
                CompressRequest(
                    sourceFiles = listOf(docsDir, assetsDir),
                    outputFile = sampleZip,
                    format = ArchiveFormat.ZIP,
                    compressionLevel = CompressionLevel.BALANCED
                )
            ) {}

            val sampleTarGz = File(demoRoot, "Design_Tokens.tar.gz")
            archiveEngine.compress(
                CompressRequest(
                    sourceFiles = listOf(assetsDir),
                    outputFile = sampleTarGz,
                    format = ArchiveFormat.TAR_GZ,
                    compressionLevel = CompressionLevel.BALANCED
                )
            ) {}
        } catch (_: Exception) {
            // Non-fatal if seeding fails on constrained storage
        }

        marker.writeText("ok")
    }

    suspend fun listDirectory(
        directory: File,
        sort: SortConfig,
        showHidden: Boolean,
        categoryFilter: FileCategory? = null
    ): List<FileItem> = withContext(Dispatchers.IO) {
        if (!directory.exists() || !directory.isDirectory) return@withContext emptyList()

        val items = ArrayList<FileItem>(64)
        try {
            Files.newDirectoryStream(directory.toPath()).use { stream ->
                for (path in stream) {
                    coroutineContext.ensureActive()
                    val name = path.fileName?.toString() ?: continue
                    val hidden = name.startsWith(".")
                    if (!showHidden && hidden) continue

                    val file = path.toFile()
                    val attrs = try {
                        Files.readAttributes(path, BasicFileAttributes::class.java)
                    } catch (_: Exception) {
                        null
                    }
                    val isDir = attrs?.isDirectory ?: file.isDirectory
                    val category = if (isDir) FileCategory.FOLDER else FileClassifier.classify(name)
                    if (categoryFilter != null && !isDir && category != categoryFilter) continue

                    val item = FileItem(
                        path = file.absolutePath,
                        name = name,
                        isDirectory = isDir,
                        size = if (isDir) 0L else (attrs?.size() ?: file.length()),
                        lastModified = attrs?.lastModifiedTime()?.toMillis() ?: file.lastModified(),
                        extension = if (isDir) "" else FileClassifier.extensionOf(name),
                        category = category,
                        isHidden = hidden,
                        childCount = if (isDir) getCachedChildCount(file) else null,
                        canRead = file.canRead(),
                        canWrite = file.canWrite()
                    )
                    items += item
                }
            }
        } catch (_: Exception) {
            // Directory may be restricted under Android Scoped Storage
        }

        sortItems(items, sort)
    }

    suspend fun scanArchives(
        roots: List<File>,
        maxDepth: Int = 5,
        maxResults: Int = 150
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val results = mutableListOf<FileItem>()
        val visited = HashSet<String>()

        suspend fun walk(dir: File, depth: Int) {
            if (depth > maxDepth || results.size >= maxResults) return
            if (!dir.exists() || !dir.isDirectory) return
            val canonical = try { dir.canonicalPath } catch (_: Exception) { dir.absolutePath }
            if (!visited.add(canonical)) return
            if (dir.name == "Android" && depth >= 1) return

            val children = try { dir.listFiles() } catch (_: Exception) { null } ?: return
            for (child in children) {
                coroutineContext.ensureActive()
                if (results.size >= maxResults) break
                if (child.name.startsWith(".")) continue
                if (child.isDirectory) {
                    walk(child, depth + 1)
                } else {
                    val format = ArchiveFormat.fromFileName(child.name)
                    if (format != ArchiveFormat.UNKNOWN) {
                        results += FileItem(
                            path = child.absolutePath,
                            name = child.name,
                            isDirectory = false,
                            size = child.length(),
                            lastModified = child.lastModified(),
                            extension = FileClassifier.extensionOf(child.name),
                            category = FileClassifier.classify(child.name)
                        )
                    }
                }
            }
        }

        roots.forEach { walk(it, 0) }
        results.sortedByDescending { it.lastModified }
    }

    fun sortItems(items: List<FileItem>, sort: SortConfig): List<FileItem> {
        val baseComparator: Comparator<FileItem> = when (sort.field) {
            SortField.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            SortField.SIZE -> compareBy<FileItem> { it.size }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            SortField.DATE -> compareBy<FileItem> { it.lastModified }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            SortField.TYPE -> compareBy<FileItem> { it.category.ordinal }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.extension }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        }
        val ordered = if (sort.ascending) baseComparator else baseComparator.reversed()
        return if (sort.foldersFirst) {
            items.sortedWith(compareByDescending<FileItem> { it.isDirectory }.then(ordered))
        } else {
            items.sortedWith(ordered)
        }
    }

    suspend fun createFolder(parent: File, name: String): File = withContext(Dispatchers.IO) {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Folder name cannot be empty." }
        val target = File(parent, trimmed)
        require(!target.exists()) { "A file or folder with that name already exists." }
        check(target.mkdirs()) { "Could not create folder." }
        invalidateCache(parent)
        target
    }

    suspend fun rename(file: File, newName: String): File = withContext(Dispatchers.IO) {
        val trimmed = newName.trim()
        require(trimmed.isNotEmpty()) { "Name cannot be empty." }
        val target = File(file.parentFile, trimmed)
        require(!target.exists()) { "Target name already exists." }
        check(file.renameTo(target)) { "Rename failed." }
        file.parentFile?.let(::invalidateCache)
        target
    }

    suspend fun deleteAll(files: List<File>): Int = withContext(Dispatchers.IO) {
        var count = 0
        for (f in files) {
            if (f.exists() && f.deleteRecursively()) {
                count++
                f.parentFile?.let(::invalidateCache)
            }
        }
        count
    }

    suspend fun copyOrMove(
        sources: List<File>,
        destinationDir: File,
        move: Boolean
    ): Int = withContext(Dispatchers.IO) {
        if (!destinationDir.exists()) destinationDir.mkdirs()
        var done = 0
        for (src in sources) {
            coroutineContext.ensureActive()
            val target = resolveUnique(destinationDir, src.name)
            if (move && src.renameTo(target)) {
                done++
                src.parentFile?.let(::invalidateCache)
                invalidateCache(destinationDir)
                continue
            }
            copyRecursiveZeroCopy(src, target)
            if (move) src.deleteRecursively()
            done++
        }
        invalidateCache(destinationDir)
        done
    }

    private fun copyRecursiveZeroCopy(src: File, dst: File) {
        if (src.isDirectory) {
            dst.mkdirs()
            src.listFiles()?.forEach { child ->
                copyRecursiveZeroCopy(child, File(dst, child.name))
            }
        } else {
            dst.parentFile?.let { if (!it.exists()) it.mkdirs() }
            FileInputStream(src).channel.use { inChannel ->
                FileOutputStream(dst).channel.use { outChannel ->
                    var position = 0L
                    val size = inChannel.size()
                    while (position < size) {
                        position += inChannel.transferTo(position, minOf(16L * 1024 * 1024, size - position), outChannel)
                    }
                }
            }
        }
    }

    private fun resolveUnique(parent: File, name: String): File {
        var target = File(parent, name)
        if (!target.exists()) return target
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while (target.exists()) {
            target = File(parent, "$base ($i)$ext")
            i++
        }
        return target
    }

    private fun getCachedChildCount(dir: File): Int? {
        childCountCache.get(dir.absolutePath)?.let { return it }
        return try {
            val count = dir.list()?.size
            if (count != null) childCountCache.put(dir.absolutePath, count)
            count
        } catch (_: Exception) {
            null
        }
    }

    fun invalidateCache(dir: File? = null) {
        if (dir == null) {
            childCountCache.evictAll()
        } else {
            childCountCache.remove(dir.absolutePath)
        }
    }
}
