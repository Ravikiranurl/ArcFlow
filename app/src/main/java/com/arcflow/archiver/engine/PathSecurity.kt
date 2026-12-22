package com.arcflow.archiver.engine

import java.io.File
import java.io.IOException
import java.util.Locale

class SecurityExceptionZipSlip(message: String) : IOException(message)
class ArchiveBombException(message: String) : IOException(message)
class PasswordRequiredException(message: String = "Archive is encrypted. Password required.") : IOException(message)
class InvalidPasswordException(message: String = "Incorrect archive password.") : IOException(message)

/**
 * Security utilities protecting against Zip Slip path traversal and extreme Zip Bomb ratios.
 */
object PathSecurity {
    private const val DEFAULT_MAX_RATIO = 120.0
    private const val DEFAULT_MAX_BOMB_CHECK_BYTES = 64L * 1024 * 1024

    fun resolveSafeTarget(destDir: File, entryName: String, enforceGuard: Boolean = true): File {
        val normalizedEntry = entryName.replace('\\', '/').trimStart('/')
        val target = File(destDir, normalizedEntry)
        if (!enforceGuard) return target

        val destCanonical = destDir.canonicalFile
        val targetCanonical = target.canonicalFile
        val destPath = destCanonical.path
        val targetPath = targetCanonical.path

        val isInside = targetPath == destPath ||
            targetPath.startsWith(if (destPath.endsWith(File.separator)) destPath else "$destPath${File.separator}")
        if (!isInside) {
            throw SecurityExceptionZipSlip("Blocked unsafe archive entry path: $entryName")
        }
        return targetCanonical
    }

    fun checkBombRisk(
        compressedSize: Long,
        uncompressedSoFar: Long,
        maxRatio: Double = DEFAULT_MAX_RATIO
    ) {
        if (uncompressedSoFar < DEFAULT_MAX_BOMB_CHECK_BYTES) return
        val effectiveCompressed = compressedSize.coerceAtLeast(1L)
        val ratio = uncompressedSoFar.toDouble() / effectiveCompressed.toDouble()
        if (ratio > maxRatio) {
            throw ArchiveBombException(
                "Aborted suspicious compression ratio (${ratio.toInt()}:1 exceeds ${maxRatio.toInt()}:1 guard)"
            )
        }
    }

    fun stripArchiveExtension(fileName: String): String {
        val lower = fileName.lowercase(Locale.ROOT)
        val suffixes = listOf(
            ".tar.gz", ".tar.bz2", ".tar.xz",
            ".tgz", ".tbz2", ".tbz", ".txz",
            ".zip", ".7z", ".tar", ".gz", ".bz2", ".xz", ".apk", ".jar", ".aab", ".cbz"
        )
        for (suffix in suffixes) {
            if (lower.endsWith(suffix) && fileName.length > suffix.length) {
                return fileName.dropLast(suffix.length)
            }
        }
        val dot = fileName.lastIndexOf('.')
        return if (dot > 0) fileName.substring(0, dot) else "${fileName}_extracted"
    }

    fun uniqueDestinationFolder(parent: File, baseName: String): File {
        var candidate = File(parent, baseName)
        var index = 1
        while (candidate.exists()) {
            candidate = File(parent, "$baseName ($index)")
            index++
        }
        return candidate
    }
}
