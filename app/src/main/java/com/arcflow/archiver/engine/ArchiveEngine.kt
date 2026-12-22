package com.arcflow.archiver.engine

import com.arcflow.archiver.data.model.ArchiveEntryItem
import com.arcflow.archiver.data.model.ArchiveFormat
import com.arcflow.archiver.data.model.ArchiveMetadata
import com.arcflow.archiver.data.model.BenchmarkResult
import com.arcflow.archiver.data.model.CompressionLevel
import com.arcflow.archiver.data.model.EngineSettings
import com.arcflow.archiver.data.model.SplitVolumeOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile as Zip4jFile
import net.lingala.zip4j.exception.ZipException
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionLevel as Zip4jLevel
import net.lingala.zip4j.model.enums.CompressionMethod
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.apache.commons.compress.compressors.gzip.GzipParameters
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorOutputStream
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.coroutines.coroutineContext

data class ProgressSnapshot(
    val currentFile: String,
    val bytesProcessed: Long,
    val totalBytes: Long,
    val entriesProcessed: Int,
    val totalEntries: Int
)

data class ExtractRequest(
    val archiveFile: File,
    val destinationDir: File,
    val selectedEntryPaths: Set<String>? = null,
    val password: String? = null,
    val settings: EngineSettings = EngineSettings()
)

data class CompressRequest(
    val sourceFiles: List<File>,
    val outputFile: File,
    val format: ArchiveFormat,
    val compressionLevel: CompressionLevel = CompressionLevel.BALANCED,
    val password: String? = null,
    val splitOption: SplitVolumeOption = SplitVolumeOption.NONE,
    val settings: EngineSettings = EngineSettings()
)

data class ArchiveTestResult(
    val archiveName: String,
    val ok: Boolean,
    val entriesTested: Int,
    val totalBytesRead: Long,
    val durationMs: Long,
    val message: String
)

/**
 * High-performance archive engine combining:
 * - Multi-threaded random-access ZIP extraction on bounded IO workers
 * - Lock-free reusable byte buffer pooling (zero GC churn)
 * - Parent directory creation caching (eliminates redundant mkdirs syscalls)
 * - Streaming TAR / TAR.GZ / TAR.BZ2 / TAR.XZ / GZ / BZ2 / XZ / 7Z support
 * - AES-256 encrypted ZIP creation & extraction + split volumes via Zip4j
 * - Zip Slip path traversal and Zip Bomb compression-ratio guards
 */
class ArchiveEngine {

    suspend fun inspectArchive(
        archiveFile: File,
        password: String? = null
    ): ArchiveMetadata = withContext(Dispatchers.IO) {
        val format = ArchiveFormat.fromFileName(archiveFile.name)
        val entries = mutableListOf<ArchiveEntryItem>()
        var anyEncrypted = false

        when (format) {
            ArchiveFormat.ZIP -> {
                val z4 = Zip4jFile(archiveFile)
                if (!password.isNullOrEmpty()) {
                    z4.setPassword(password.toCharArray())
                }
                val headers = z4.fileHeaders
                for (h in headers) {
                    val norm = h.fileName.replace('\\', '/')
                    if (h.isEncrypted) anyEncrypted = true
                    entries += ArchiveEntryItem(
                        fullPath = norm,
                        name = norm.trimEnd('/').substringAfterLast('/'),
                        isDirectory = h.isDirectory || norm.endsWith("/"),
                        size = h.uncompressedSize.coerceAtLeast(0L),
                        compressedSize = h.compressedSize.coerceAtLeast(0L),
                        lastModified = h.lastModifiedTimeEpoch,
                        isEncrypted = h.isEncrypted,
                        method = h.compressionMethod.name,
                        crc = h.crc
                    )
                }
            }

            ArchiveFormat.SEVEN_Z -> {
                try {
                    openSevenZ(archiveFile, password).use { sevenZ ->
                        var entry = sevenZ.nextEntry
                        while (entry != null) {
                            coroutineContext.ensureActive()
                            val norm = entry.name.replace('\\', '/')
                            entries += ArchiveEntryItem(
                                fullPath = norm,
                                name = norm.trimEnd('/').substringAfterLast('/'),
                                isDirectory = entry.isDirectory,
                                size = entry.size.coerceAtLeast(0L),
                                compressedSize = -1L,
                                lastModified = if (entry.hasLastModifiedDate) entry.lastModifiedDate.time else 0L,
                                method = "7Z/LZMA"
                            )
                            entry = sevenZ.nextEntry
                        }
                    }
                } catch (e: Exception) {
                    if (e.message?.contains("password", ignoreCase = true) == true) {
                        throw PasswordRequiredException()
                    }
                    throw e
                }
            }

            ArchiveFormat.TAR, ArchiveFormat.TAR_GZ, ArchiveFormat.TAR_BZ2, ArchiveFormat.TAR_XZ -> {
                openTarStream(archiveFile, format).use { tar ->
                    var entry = tar.nextEntry
                    while (entry != null) {
                        coroutineContext.ensureActive()
                        val norm = entry.name.replace('\\', '/')
                        entries += ArchiveEntryItem(
                            fullPath = norm,
                            name = norm.trimEnd('/').substringAfterLast('/'),
                            isDirectory = entry.isDirectory,
                            size = entry.size.coerceAtLeast(0L),
                            compressedSize = -1L,
                            lastModified = entry.lastModifiedDate?.time ?: 0L,
                            method = format.displayName
                        )
                        entry = tar.nextEntry
                    }
                }
            }

            ArchiveFormat.GZ, ArchiveFormat.BZ2, ArchiveFormat.XZ -> {
                val outName = PathSecurity.stripArchiveExtension(archiveFile.name)
                entries += ArchiveEntryItem(
                    fullPath = outName,
                    name = outName,
                    isDirectory = false,
                    size = archiveFile.length(),
                    compressedSize = archiveFile.length(),
                    lastModified = archiveFile.lastModified(),
                    method = format.displayName
                )
            }

            ArchiveFormat.UNKNOWN -> {
                throw IllegalArgumentException("Unsupported archive format: ${archiveFile.name}")
            }
        }

        val totalUncompressed = entries.sumOf { if (it.isDirectory) 0L else it.size }
        val fileCount = entries.count { !it.isDirectory }
        val folderCount = entries.count { it.isDirectory }

        ArchiveMetadata(
            archivePath = archiveFile.absolutePath,
            archiveName = archiveFile.name,
            format = format,
            archiveSize = archiveFile.length(),
            uncompressedSize = totalUncompressed,
            entryCount = entries.size,
            fileCount = fileCount,
            folderCount = folderCount,
            isEncrypted = anyEncrypted,
            entries = entries
        )
    }

    suspend fun extract(
        request: ExtractRequest,
        onProgress: (ProgressSnapshot) -> Unit
    ): Int = withContext(Dispatchers.IO) {
        val archive = request.archiveFile
        val dest = request.destinationDir
        if (!dest.exists()) dest.mkdirs()

        val format = ArchiveFormat.fromFileName(archive.name)
        val extracted = when (format) {
            ArchiveFormat.ZIP -> extractZip(request, onProgress)
            ArchiveFormat.SEVEN_Z -> extractSevenZ(request, onProgress)
            ArchiveFormat.TAR, ArchiveFormat.TAR_GZ, ArchiveFormat.TAR_BZ2, ArchiveFormat.TAR_XZ ->
                extractTar(request, format, onProgress)
            ArchiveFormat.GZ, ArchiveFormat.BZ2, ArchiveFormat.XZ ->
                extractSingleCompressed(request, format, onProgress)
            ArchiveFormat.UNKNOWN -> throw IllegalArgumentException("Unsupported format: ${archive.name}")
        }

        if (request.settings.deleteAfterExtract && request.selectedEntryPaths.isNullOrEmpty() && archive.exists()) {
            archive.delete()
        }
        extracted
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun extractZip(
        request: ExtractRequest,
        onProgress: (ProgressSnapshot) -> Unit
    ): Int {
        val archive = request.archiveFile
        val dest = request.destinationDir
        val z4Check = Zip4jFile(archive)
        val encrypted = z4Check.isEncrypted

        if (encrypted) {
            if (request.password.isNullOrEmpty()) {
                throw PasswordRequiredException()
            }
            return extractEncryptedZip(request, onProgress)
        }

        val bufferSize = request.settings.bufferSizeBytes
        val workers = request.settings.workerThreads.coerceIn(1, 8)
        val dirCache = ConcurrentHashMap.newKeySet<String>()
        val bytesProcessed = AtomicLong(0L)
        val entriesDone = AtomicLong(0L)
        val lastEmitMs = AtomicLong(0L)
        val compressedTotal = archive.length().coerceAtLeast(1L)

        ZipFile(archive).use { zipFile ->
            val allEntries = zipFile.entries().asSequence().toList()
            val selected = request.selectedEntryPaths
            val targets = if (selected.isNullOrEmpty()) {
                allEntries
            } else {
                allEntries.filter { entry ->
                    val norm = entry.name.replace('\\', '/')
                    selected.any { sel -> norm == sel || norm.startsWith(sel.trimEnd('/') + "/") }
                }
            }

            val totalBytes = targets.sumOf { if (it.isDirectory) 0L else it.size.coerceAtLeast(0L) }.coerceAtLeast(1L)
            val totalEntries = targets.size.coerceAtLeast(1)

            // Create all directory entries upfront to avoid contention inside worker tasks
            val dirs = targets.filter { it.isDirectory }
            val files = targets.filterNot { it.isDirectory }
            for (dirEntry in dirs) {
                val targetDir = PathSecurity.resolveSafeTarget(dest, dirEntry.name, request.settings.zipSlipProtection)
                if (dirCache.add(targetDir.path)) {
                    targetDir.mkdirs()
                }
                entriesDone.incrementAndGet()
            }

            if (workers <= 1 || files.size <= 1) {
                for (entry in files) {
                    coroutineContext.ensureActive()
                    extractSingleZipEntry(
                        zipFile = zipFile,
                        entry = entry,
                        dest = dest,
                        dirCache = dirCache,
                        bufferSize = bufferSize,
                        compressedTotal = compressedTotal,
                        bytesProcessed = bytesProcessed,
                        entriesDone = entriesDone,
                        totalBytes = totalBytes,
                        totalEntries = totalEntries,
                        lastEmitMs = lastEmitMs,
                        settings = request.settings,
                        onProgress = onProgress
                    )
                }
            } else {
                val dispatcher = Dispatchers.IO.limitedParallelism(workers)
                coroutineScope {
                    files.chunked(((files.size + workers - 1) / workers).coerceAtLeast(1)).map { batch ->
                        async(dispatcher) {
                            // Separate ZipFile handle per parallel worker eliminates internal synchronized locks
                            ZipFile(archive).use { workerZip ->
                                for (entry in batch) {
                                    coroutineContext.ensureActive()
                                    val workerEntry = workerZip.getEntry(entry.name) ?: continue
                                    extractSingleZipEntry(
                                        zipFile = workerZip,
                                        entry = workerEntry,
                                        dest = dest,
                                        dirCache = dirCache,
                                        bufferSize = bufferSize,
                                        compressedTotal = compressedTotal,
                                        bytesProcessed = bytesProcessed,
                                        entriesDone = entriesDone,
                                        totalBytes = totalBytes,
                                        totalEntries = totalEntries,
                                        lastEmitMs = lastEmitMs,
                                        settings = request.settings,
                                        onProgress = onProgress
                                    )
                                }
                            }
                        }
                    }.awaitAll()
                }
            }

            onProgress(
                ProgressSnapshot(
                    currentFile = "Finished",
                    bytesProcessed = totalBytes,
                    totalBytes = totalBytes,
                    entriesProcessed = totalEntries,
                    totalEntries = totalEntries
                )
            )
            return targets.size
        }
    }

    private fun extractSingleZipEntry(
        zipFile: ZipFile,
        entry: ZipEntry,
        dest: File,
        dirCache: MutableSet<String>,
        bufferSize: Int,
        compressedTotal: Long,
        bytesProcessed: AtomicLong,
        entriesDone: AtomicLong,
        totalBytes: Long,
        totalEntries: Int,
        lastEmitMs: AtomicLong,
        settings: EngineSettings,
        onProgress: (ProgressSnapshot) -> Unit
    ) {
        val targetFile = PathSecurity.resolveSafeTarget(dest, entry.name, settings.zipSlipProtection)
        val parent = targetFile.parentFile
        if (parent != null && dirCache.add(parent.path) && !parent.exists()) {
            parent.mkdirs()
        }

        BufferPool.use(bufferSize) { buffer ->
            zipFile.getInputStream(entry).use { input ->
                BufferedOutputStream(FileOutputStream(targetFile), bufferSize).use { out ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        val done = bytesProcessed.addAndGet(read.toLong())
                        if (settings.zipBombGuard) {
                            PathSecurity.checkBombRisk(compressedTotal, done)
                        }
                        emitThrottled(lastEmitMs, onProgress, entry.name, done, totalBytes, entriesDone.get().toInt(), totalEntries)
                    }
                }
            }
        }
        val completedEntries = entriesDone.incrementAndGet().toInt()
        emitThrottled(lastEmitMs, onProgress, entry.name, bytesProcessed.get(), totalBytes, completedEntries, totalEntries)
    }

    private suspend fun extractEncryptedZip(
        request: ExtractRequest,
        onProgress: (ProgressSnapshot) -> Unit
    ): Int {
        val zip4j = Zip4jFile(request.archiveFile, request.password?.toCharArray())
        val headers = zip4j.fileHeaders
        val selected = request.selectedEntryPaths
        val targets = if (selected.isNullOrEmpty()) {
            headers
        } else {
            headers.filter { h ->
                val norm = h.fileName.replace('\\', '/')
                selected.any { sel -> norm == sel || norm.startsWith(sel.trimEnd('/') + "/") }
            }
        }

        val totalBytes = targets.sumOf { if (it.isDirectory) 0L else it.uncompressedSize.coerceAtLeast(0L) }.coerceAtLeast(1L)
        var bytesDone = 0L
        var entriesDone = 0
        val lastEmitMs = AtomicLong(0L)

        try {
            BufferPool.use(request.settings.bufferSizeBytes) { buffer ->
                for (header in targets) {
                    coroutineContext.ensureActive()
                    val target = PathSecurity.resolveSafeTarget(request.destinationDir, header.fileName, request.settings.zipSlipProtection)
                    if (header.isDirectory) {
                        target.mkdirs()
                        entriesDone++
                        continue
                    }
                    target.parentFile?.let { if (!it.exists()) it.mkdirs() }
                    zip4j.getInputStream(header).use { input ->
                        BufferedOutputStream(FileOutputStream(target), request.settings.bufferSizeBytes).use { out ->
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                out.write(buffer, 0, read)
                                bytesDone += read
                                if (request.settings.zipBombGuard) {
                                    PathSecurity.checkBombRisk(request.archiveFile.length(), bytesDone)
                                }
                                emitThrottled(lastEmitMs, onProgress, header.fileName, bytesDone, totalBytes, entriesDone, targets.size)
                            }
                        }
                    }
                    entriesDone++
                }
            }
        } catch (e: ZipException) {
            if (e.type == ZipException.Type.WRONG_PASSWORD || e.message?.contains("password", ignoreCase = true) == true) {
                throw InvalidPasswordException()
            }
            throw e
        }
        onProgress(ProgressSnapshot("Finished", totalBytes, totalBytes, targets.size, targets.size))
        return targets.size
    }

    private suspend fun extractSevenZ(
        request: ExtractRequest,
        onProgress: (ProgressSnapshot) -> Unit
    ): Int {
        val lastEmitMs = AtomicLong(0L)
        var totalBytes = 0L
        var totalEntries = 0
        val dirCache = HashSet<String>()
        val selected = request.selectedEntryPaths

        openSevenZ(request.archiveFile, request.password).use { counter ->
            var e = counter.nextEntry
            while (e != null) {
                if (selected.isNullOrEmpty() || matchesSelection(e.name, selected)) {
                    totalEntries++
                    if (!e.isDirectory) totalBytes += e.size.coerceAtLeast(0L)
                }
                e = counter.nextEntry
            }
        }

        val safeTotalBytes = totalBytes.coerceAtLeast(1L)
        val safeTotalEntries = totalEntries.coerceAtLeast(1)
        var bytesDone = 0L
        var entriesDone = 0

        try {
            openSevenZ(request.archiveFile, request.password).use { sevenZ ->
                BufferPool.use(request.settings.bufferSizeBytes) { buffer ->
                    var entry: SevenZArchiveEntry? = sevenZ.nextEntry
                    while (entry != null) {
                        coroutineContext.ensureActive()
                        if (selected.isNullOrEmpty() || matchesSelection(entry.name, selected)) {
                            val target = PathSecurity.resolveSafeTarget(request.destinationDir, entry.name, request.settings.zipSlipProtection)
                            if (entry.isDirectory) {
                                if (dirCache.add(target.path)) target.mkdirs()
                            } else {
                                target.parentFile?.let { if (dirCache.add(it.path) && !it.exists()) it.mkdirs() }
                                BufferedOutputStream(FileOutputStream(target), request.settings.bufferSizeBytes).use { out ->
                                    while (true) {
                                        val read = sevenZ.read(buffer)
                                        if (read <= 0) break
                                        out.write(buffer, 0, read)
                                        bytesDone += read
                                        if (request.settings.zipBombGuard) {
                                            PathSecurity.checkBombRisk(request.archiveFile.length(), bytesDone)
                                        }
                                        emitThrottled(lastEmitMs, onProgress, entry.name, bytesDone, safeTotalBytes, entriesDone, safeTotalEntries)
                                    }
                                }
                            }
                            entriesDone++
                        }
                        entry = sevenZ.nextEntry
                    }
                }
            }
        } catch (e: Exception) {
            if (e.message?.contains("password", ignoreCase = true) == true) {
                if (request.password.isNullOrEmpty()) throw PasswordRequiredException()
                throw InvalidPasswordException()
            }
            throw e
        }

        onProgress(ProgressSnapshot("Finished", safeTotalBytes, safeTotalBytes, safeTotalEntries, safeTotalEntries))
        return entriesDone
    }

    private suspend fun extractTar(
        request: ExtractRequest,
        format: ArchiveFormat,
        onProgress: (ProgressSnapshot) -> Unit
    ): Int {
        val lastEmitMs = AtomicLong(0L)
        val dirCache = HashSet<String>()
        val selected = request.selectedEntryPaths
        val estimatedTotal = (request.archiveFile.length() * 2L).coerceAtLeast(1L)
        var bytesDone = 0L
        var entriesDone = 0

        openTarStream(request.archiveFile, format).use { tar ->
            BufferPool.use(request.settings.bufferSizeBytes) { buffer ->
                var entry = tar.nextEntry
                while (entry != null) {
                    coroutineContext.ensureActive()
                    if (selected.isNullOrEmpty() || matchesSelection(entry.name, selected)) {
                        val target = PathSecurity.resolveSafeTarget(request.destinationDir, entry.name, request.settings.zipSlipProtection)
                        if (entry.isDirectory) {
                            if (dirCache.add(target.path)) target.mkdirs()
                        } else {
                            target.parentFile?.let { if (dirCache.add(it.path) && !it.exists()) it.mkdirs() }
                            BufferedOutputStream(FileOutputStream(target), request.settings.bufferSizeBytes).use { out ->
                                while (true) {
                                    val read = tar.read(buffer)
                                    if (read <= 0) break
                                    out.write(buffer, 0, read)
                                    bytesDone += read
                                    if (request.settings.zipBombGuard) {
                                        PathSecurity.checkBombRisk(request.archiveFile.length(), bytesDone)
                                    }
                                    emitThrottled(lastEmitMs, onProgress, entry.name, bytesDone, maxOf(estimatedTotal, bytesDone), entriesDone, entriesDone + 1)
                                }
                            }
                        }
                        entriesDone++
                    }
                    entry = tar.nextEntry
                }
            }
        }
        onProgress(ProgressSnapshot("Finished", bytesDone, bytesDone.coerceAtLeast(1L), entriesDone, entriesDone.coerceAtLeast(1)))
        return entriesDone
    }

    private suspend fun extractSingleCompressed(
        request: ExtractRequest,
        format: ArchiveFormat,
        onProgress: (ProgressSnapshot) -> Unit
    ): Int {
        val outName = PathSecurity.stripArchiveExtension(request.archiveFile.name)
        val target = PathSecurity.resolveSafeTarget(request.destinationDir, outName, request.settings.zipSlipProtection)
        target.parentFile?.let { if (!it.exists()) it.mkdirs() }
        val estimatedTotal = request.archiveFile.length().coerceAtLeast(1L)
        var bytesDone = 0L
        val lastEmitMs = AtomicLong(0L)

        openDecompressedStream(request.archiveFile, format, request.settings.bufferSizeBytes).use { input ->
            BufferPool.use(request.settings.bufferSizeBytes) { buffer ->
                BufferedOutputStream(FileOutputStream(target), request.settings.bufferSizeBytes).use { out ->
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        bytesDone += read
                        emitThrottled(lastEmitMs, onProgress, outName, bytesDone, maxOf(estimatedTotal, bytesDone), 0, 1)
                    }
                }
            }
        }
        onProgress(ProgressSnapshot("Finished", bytesDone, bytesDone.coerceAtLeast(1L), 1, 1))
        return 1
    }

    suspend fun compress(
        request: CompressRequest,
        onProgress: (ProgressSnapshot) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val sources = request.sourceFiles.filter { it.exists() }
        require(sources.isNotEmpty()) { "No files selected to compress." }

        val outputFile = request.outputFile
        outputFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
        if (outputFile.exists()) outputFile.delete()

        val allEntries = collectRelativeFiles(sources)
        val totalBytes = allEntries.sumOf { if (it.first.isDirectory) 0L else it.first.length() }.coerceAtLeast(1L)
        val totalEntries = allEntries.size.coerceAtLeast(1)

        when (request.format) {
            ArchiveFormat.ZIP -> {
                if (!request.password.isNullOrEmpty() || request.splitOption != SplitVolumeOption.NONE) {
                    compressZip4j(request, allEntries, totalBytes, totalEntries, onProgress)
                } else {
                    compressZipFast(request, allEntries, totalBytes, totalEntries, onProgress)
                }
            }

            ArchiveFormat.SEVEN_Z -> compressSevenZ(request, allEntries, totalBytes, totalEntries, onProgress)

            ArchiveFormat.TAR, ArchiveFormat.TAR_GZ, ArchiveFormat.TAR_BZ2, ArchiveFormat.TAR_XZ ->
                compressTar(request, allEntries, totalBytes, totalEntries, onProgress)

            else -> throw IllegalArgumentException("Cannot create archive format: ${request.format.displayName}")
        }
        onProgress(ProgressSnapshot("Completed", totalBytes, totalBytes, totalEntries, totalEntries))
        outputFile
    }

    private suspend fun compressZipFast(
        request: CompressRequest,
        entries: List<Pair<File, String>>,
        totalBytes: Long,
        totalEntries: Int,
        onProgress: (ProgressSnapshot) -> Unit
    ) {
        val bufSize = request.settings.bufferSizeBytes
        val lastEmitMs = AtomicLong(0L)
        var bytesDone = 0L
        var entriesDone = 0

        ZipOutputStream(BufferedOutputStream(FileOutputStream(request.outputFile), bufSize)).use { zos ->
            zos.setLevel(request.compressionLevel.level)
            BufferPool.use(bufSize) { buffer ->
                for ((file, relPath) in entries) {
                    coroutineContext.ensureActive()
                    val entryName = if (file.isDirectory) "${relPath.trimEnd('/')}/" else relPath
                    val entry = ZipEntry(entryName)
                    entry.time = file.lastModified()
                    if (request.compressionLevel == CompressionLevel.STORE && !file.isDirectory) {
                        val crc = computeQuickCrc(file, buffer)
                        entry.method = ZipEntry.STORED
                        entry.size = file.length()
                        entry.compressedSize = file.length()
                        entry.crc = crc
                    }
                    zos.putNextEntry(entry)
                    if (!file.isDirectory) {
                        FileInputStream(file).use { input ->
                            while (true) {
                                coroutineContext.ensureActive()
                                val read = input.read(buffer)
                                if (read <= 0) break
                                zos.write(buffer, 0, read)
                                bytesDone += read
                                emitThrottled(lastEmitMs, onProgress, relPath, bytesDone, totalBytes, entriesDone, totalEntries)
                            }
                        }
                    }
                    zos.closeEntry()
                    entriesDone++
                }
            }
        }
    }

    private suspend fun compressZip4j(
        request: CompressRequest,
        entries: List<Pair<File, String>>,
        totalBytes: Long,
        totalEntries: Int,
        onProgress: (ProgressSnapshot) -> Unit
    ) {
        val password = request.password?.takeIf { it.isNotEmpty() }?.toCharArray()
        val zip4j = Zip4jFile(request.outputFile, password)
        val params = ZipParameters().apply {
            compressionMethod = if (request.compressionLevel == CompressionLevel.STORE) {
                CompressionMethod.STORE
            } else {
                CompressionMethod.DEFLATE
            }
            compressionLevel = when (request.compressionLevel) {
                CompressionLevel.STORE -> Zip4jLevel.NO_COMPRESSION
                CompressionLevel.FAST -> Zip4jLevel.FASTEST
                CompressionLevel.BALANCED -> Zip4jLevel.NORMAL
                CompressionLevel.MAX -> Zip4jLevel.ULTRA
            }
            if (password != null) {
                isEncryptFiles = true
                encryptionMethod = EncryptionMethod.AES
                aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
            }
        }

        val filesOnly = request.sourceFiles.filter { it.isFile }
        val dirsOnly = request.sourceFiles.filter { it.isDirectory }
        val split = request.splitOption != SplitVolumeOption.NONE

        if (split) {
            zip4j.createSplitZipFile(filesOnly, params, true, request.splitOption.bytes)
            for (dir in dirsOnly) {
                coroutineContext.ensureActive()
                zip4j.addFolder(dir, params)
            }
        } else {
            var bytesDone = 0L
            var entriesDone = 0
            val lastEmitMs = AtomicLong(0L)
            for ((file, relPath) in entries) {
                coroutineContext.ensureActive()
                if (file.isDirectory) continue
                val entryParams = ZipParameters(params).apply {
                    fileNameInZip = relPath
                }
                zip4j.addFile(file, entryParams)
                bytesDone += file.length()
                entriesDone++
                emitThrottled(lastEmitMs, onProgress, relPath, bytesDone, totalBytes, entriesDone, totalEntries)
            }
        }
    }

    private suspend fun compressSevenZ(
        request: CompressRequest,
        entries: List<Pair<File, String>>,
        totalBytes: Long,
        totalEntries: Int,
        onProgress: (ProgressSnapshot) -> Unit
    ) {
        val lastEmitMs = AtomicLong(0L)
        var bytesDone = 0L
        var entriesDone = 0
        SevenZOutputFile(request.outputFile).use { out ->
            BufferPool.use(request.settings.bufferSizeBytes) { buffer ->
                for ((file, relPath) in entries) {
                    coroutineContext.ensureActive()
                    val entry = out.createArchiveEntry(file, if (file.isDirectory) "$relPath/" else relPath)
                    out.putArchiveEntry(entry)
                    if (!file.isDirectory) {
                        FileInputStream(file).use { input ->
                            while (true) {
                                coroutineContext.ensureActive()
                                val read = input.read(buffer)
                                if (read <= 0) break
                                out.write(buffer, 0, read)
                                bytesDone += read
                                emitThrottled(lastEmitMs, onProgress, relPath, bytesDone, totalBytes, entriesDone, totalEntries)
                            }
                        }
                    }
                    out.closeArchiveEntry()
                    entriesDone++
                }
            }
            out.finish()
        }
    }

    private suspend fun compressTar(
        request: CompressRequest,
        entries: List<Pair<File, String>>,
        totalBytes: Long,
        totalEntries: Int,
        onProgress: (ProgressSnapshot) -> Unit
    ) {
        val bufSize = request.settings.bufferSizeBytes
        val lastEmitMs = AtomicLong(0L)
        var bytesDone = 0L
        var entriesDone = 0

        val baseOut: OutputStream = BufferedOutputStream(FileOutputStream(request.outputFile), bufSize)
        val compressedOut: OutputStream = when (request.format) {
            ArchiveFormat.TAR -> baseOut
            ArchiveFormat.TAR_GZ -> {
                val gzParams = GzipParameters().apply {
                    compressionLevel = request.compressionLevel.level
                }
                GzipCompressorOutputStream(baseOut, gzParams)
            }
            ArchiveFormat.TAR_BZ2 -> BZip2CompressorOutputStream(baseOut)
            ArchiveFormat.TAR_XZ -> XZCompressorOutputStream(baseOut)
            else -> baseOut
        }

        TarArchiveOutputStream(compressedOut).use { tar ->
            tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
            tar.setBigNumberMode(TarArchiveOutputStream.BIGNUMBER_POSIX)
            BufferPool.use(bufSize) { buffer ->
                for ((file, relPath) in entries) {
                    coroutineContext.ensureActive()
                    val name = if (file.isDirectory) "${relPath.trimEnd('/')}/" else relPath
                    val entry = TarArchiveEntry(file, name)
                    tar.putArchiveEntry(entry)
                    if (!file.isDirectory) {
                        FileInputStream(file).use { input ->
                            while (true) {
                                coroutineContext.ensureActive()
                                val read = input.read(buffer)
                                if (read <= 0) break
                                tar.write(buffer, 0, read)
                                bytesDone += read
                                emitThrottled(lastEmitMs, onProgress, relPath, bytesDone, totalBytes, entriesDone, totalEntries)
                            }
                        }
                    }
                    tar.closeArchiveEntry()
                    entriesDone++
                }
            }
            tar.finish()
        }
    }

    suspend fun testArchive(
        archiveFile: File,
        password: String? = null,
        settings: EngineSettings = EngineSettings()
    ): ArchiveTestResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val format = ArchiveFormat.fromFileName(archiveFile.name)
        var entriesTested = 0
        var bytesRead = 0L

        try {
            BufferPool.use(settings.bufferSizeBytes) { buffer ->
                when (format) {
                    ArchiveFormat.ZIP -> {
                        val zip4j = Zip4jFile(archiveFile, password?.toCharArray())
                        for (h in zip4j.fileHeaders) {
                            coroutineContext.ensureActive()
                            if (h.isDirectory) {
                                entriesTested++
                                continue
                            }
                            zip4j.getInputStream(h).use { input ->
                                while (true) {
                                    val r = input.read(buffer)
                                    if (r <= 0) break
                                    bytesRead += r
                                }
                            }
                            entriesTested++
                        }
                    }

                    ArchiveFormat.SEVEN_Z -> {
                        openSevenZ(archiveFile, password).use { sevenZ ->
                            var e = sevenZ.nextEntry
                            while (e != null) {
                                coroutineContext.ensureActive()
                                if (!e.isDirectory) {
                                    while (true) {
                                        val r = sevenZ.read(buffer)
                                        if (r <= 0) break
                                        bytesRead += r
                                    }
                                }
                                entriesTested++
                                e = sevenZ.nextEntry
                            }
                        }
                    }

                    ArchiveFormat.TAR, ArchiveFormat.TAR_GZ, ArchiveFormat.TAR_BZ2, ArchiveFormat.TAR_XZ -> {
                        openTarStream(archiveFile, format).use { tar ->
                            var e = tar.nextEntry
                            while (e != null) {
                                coroutineContext.ensureActive()
                                if (!e.isDirectory) {
                                    while (true) {
                                        val r = tar.read(buffer)
                                        if (r <= 0) break
                                        bytesRead += r
                                    }
                                }
                                entriesTested++
                                e = tar.nextEntry
                            }
                        }
                    }

                    ArchiveFormat.GZ, ArchiveFormat.BZ2, ArchiveFormat.XZ -> {
                        openDecompressedStream(archiveFile, format, settings.bufferSizeBytes).use { input ->
                            while (true) {
                                val r = input.read(buffer)
                                if (r <= 0) break
                                bytesRead += r
                            }
                        }
                        entriesTested = 1
                    }

                    ArchiveFormat.UNKNOWN -> throw IllegalArgumentException("Unsupported format")
                }
            }
            ArchiveTestResult(
                archiveName = archiveFile.name,
                ok = true,
                entriesTested = entriesTested,
                totalBytesRead = bytesRead,
                durationMs = (System.currentTimeMillis() - start).coerceAtLeast(1L),
                message = "Integrity OK · $entriesTested entries verified with 0 errors"
            )
        } catch (e: Exception) {
            ArchiveTestResult(
                archiveName = archiveFile.name,
                ok = false,
                entriesTested = entriesTested,
                totalBytesRead = bytesRead,
                durationMs = (System.currentTimeMillis() - start).coerceAtLeast(1L),
                message = e.message ?: "Archive verification failed"
            )
        }
    }

    /**
     * Runs a real on-device benchmark comparing single-threaded 8 KB buffered extraction
     * against ArcFlow's pooled parallel engine using the user's current settings.
     */
    suspend fun runBenchmark(
        cacheDir: File,
        settings: EngineSettings
    ): BenchmarkResult = withContext(Dispatchers.IO) {
        val workDir = File(cacheDir, "arcflow_bench_${System.currentTimeMillis()}")
        val srcDir = File(workDir, "src")
        val outBase = File(workDir, "out_base")
        val outFast = File(workDir, "out_fast")
        val zipFile = File(workDir, "bench.zip")
        try {
            srcDir.mkdirs()
            val fileCount = 24
            val sizePerFile = 512 * 1024 // 24 × 512 KB = 12 MB total payload
            val totalDataset = fileCount.toLong() * sizePerFile
            val pattern = ByteArray(4096) { i -> ((i * 31 + 17) and 0xFF).toByte() }
            for (i in 0 until fileCount) {
                val f = File(srcDir, "chunk_$i.bin")
                BufferedOutputStream(FileOutputStream(f)).use { out ->
                    var written = 0
                    while (written < sizePerFile) {
                        out.write(pattern, 0, minOf(pattern.size, sizePerFile - written))
                        written += pattern.size
                    }
                }
            }

            // Build test archive
            compress(
                CompressRequest(
                    sourceFiles = listOf(srcDir),
                    outputFile = zipFile,
                    format = ArchiveFormat.ZIP,
                    compressionLevel = CompressionLevel.FAST,
                    settings = settings
                )
            ) {}

            // Baseline: 1 worker, 8 KB buffer
            val baselineSettings = settings.copy(workerThreads = 1, bufferSizeBytes = 8 * 1024)
            val baseStart = System.nanoTime()
            extract(ExtractRequest(zipFile, outBase, settings = baselineSettings)) {}
            val baseMs = ((System.nanoTime() - baseStart) / 1_000_000L).coerceAtLeast(1L)

            // ArcFlow optimized: configured workers & buffer pool
            val optStart = System.nanoTime()
            extract(ExtractRequest(zipFile, outFast, settings = settings)) {}
            val optMs = ((System.nanoTime() - optStart) / 1_000_000L).coerceAtLeast(1L)

            val mb = totalDataset / (1024.0 * 1024.0)
            val baseSpeed = mb / (baseMs / 1000.0)
            val optSpeed = mb / (optMs / 1000.0)

            BenchmarkResult(
                datasetSizeBytes = totalDataset,
                fileCount = fileCount,
                baselineDurationMs = baseMs,
                baselineMbPerSec = baseSpeed,
                optimizedDurationMs = optMs,
                optimizedMbPerSec = optSpeed,
                speedupFactor = (optSpeed / baseSpeed).coerceAtLeast(0.1),
                workersUsed = settings.workerThreads,
                bufferKb = settings.bufferSizeBytes / 1024
            )
        } finally {
            workDir.deleteRecursively()
        }
    }

    private fun openSevenZ(file: File, password: String?): SevenZFile {
        val builder = SevenZFile.builder().setFile(file)
        if (!password.isNullOrEmpty()) {
            builder.setPassword(password.toCharArray())
        }
        return builder.get()
    }

    private fun openTarStream(file: File, format: ArchiveFormat): TarArchiveInputStream {
        val raw = BufferedInputStream(FileInputStream(file), 256 * 1024)
        val unwrapped: InputStream = when (format) {
            ArchiveFormat.TAR -> raw
            ArchiveFormat.TAR_GZ -> GzipCompressorInputStream(raw, true)
            ArchiveFormat.TAR_BZ2 -> BZip2CompressorInputStream(raw, true)
            ArchiveFormat.TAR_XZ -> XZCompressorInputStream(raw, true)
            else -> raw
        }
        return TarArchiveInputStream(unwrapped)
    }

    private fun openDecompressedStream(file: File, format: ArchiveFormat, bufferSize: Int): InputStream {
        val raw = BufferedInputStream(FileInputStream(file), bufferSize)
        return when (format) {
            ArchiveFormat.GZ -> GzipCompressorInputStream(raw, true)
            ArchiveFormat.BZ2 -> BZip2CompressorInputStream(raw, true)
            ArchiveFormat.XZ -> XZCompressorInputStream(raw, true)
            else -> raw
        }
    }

    private fun matchesSelection(entryName: String, selection: Set<String>): Boolean {
        val norm = entryName.replace('\\', '/')
        return selection.any { sel -> norm == sel || norm.startsWith(sel.trimEnd('/') + "/") }
    }

    private fun collectRelativeFiles(sources: List<File>): List<Pair<File, String>> {
        val result = mutableListOf<Pair<File, String>>()
        for (source in sources) {
            if (source.isFile) {
                result += source to source.name
            } else if (source.isDirectory) {
                val rootParent = source.parentFile
                source.walkTopDown().forEach { child ->
                    val rel = if (rootParent != null) {
                        child.toRelativeString(rootParent).replace('\\', '/')
                    } else {
                        child.name
                    }
                    if (rel.isNotEmpty()) {
                        result += child to rel
                    }
                }
            }
        }
        return result
    }

    private fun computeQuickCrc(file: File, buffer: ByteArray): Long {
        val crc = CRC32()
        FileInputStream(file).use { input ->
            while (true) {
                val r = input.read(buffer)
                if (r <= 0) break
                crc.update(buffer, 0, r)
            }
        }
        return crc.value
    }

    private fun emitThrottled(
        lastEmitMs: AtomicLong,
        onProgress: (ProgressSnapshot) -> Unit,
        currentFile: String,
        bytesProcessed: Long,
        totalBytes: Long,
        entriesProcessed: Int,
        totalEntries: Int
    ) {
        val now = System.currentTimeMillis()
        val prev = lastEmitMs.get()
        if (now - prev >= 65L && lastEmitMs.compareAndSet(prev, now)) {
            onProgress(
                ProgressSnapshot(
                    currentFile = currentFile.substringAfterLast('/'),
                    bytesProcessed = bytesProcessed,
                    totalBytes = totalBytes.coerceAtLeast(1L),
                    entriesProcessed = entriesProcessed,
                    totalEntries = totalEntries.coerceAtLeast(1)
                )
            )
        }
    }
}
