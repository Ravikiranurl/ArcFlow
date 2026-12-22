package com.arcflow.archiver.engine

import com.arcflow.archiver.data.model.ChecksumResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.zip.CRC32
import kotlin.coroutines.coroutineContext

/**
 * Single-pass streaming CRC32 + MD5 + SHA-256 calculator using pooled buffers.
 * Reads the file from disk only once for maximum throughput.
 */
object ChecksumEngine {
    suspend fun compute(
        file: File,
        bufferSize: Int = 256 * 1024,
        onProgress: ((Float) -> Unit)? = null
    ): ChecksumResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val crc = CRC32()
        val md5 = MessageDigest.getInstance("MD5")
        val sha256 = MessageDigest.getInstance("SHA-256")
        val total = file.length().coerceAtLeast(1L)
        var processed = 0L
        var lastEmit = 0L

        BufferPool.use(bufferSize) { buffer ->
            FileInputStream(file).use { input ->
                while (true) {
                    coroutineContext.ensureActive()
                    val read = input.read(buffer)
                    if (read <= 0) break
                    crc.update(buffer, 0, read)
                    md5.update(buffer, 0, read)
                    sha256.update(buffer, 0, read)
                    processed += read
                    val now = System.currentTimeMillis()
                    if (onProgress != null && now - lastEmit >= 70L) {
                        lastEmit = now
                        onProgress((processed.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                    }
                }
            }
        }
        onProgress?.invoke(1f)
        ChecksumResult(
            filePath = file.absolutePath,
            crc32 = crc.value.toString(16).uppercase().padStart(8, '0'),
            md5 = md5.digest().toHex(),
            sha256 = sha256.digest().toHex(),
            durationMs = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        )
    }

    private fun ByteArray.toHex(): String {
        val chars = "0123456789abcdef"
        val out = CharArray(size * 2)
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            out[i * 2] = chars[v ushr 4]
            out[i * 2 + 1] = chars[v and 0x0F]
        }
        return String(out)
    }
}
