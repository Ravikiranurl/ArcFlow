package com.arcflow.archiver.data.model

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

enum class FileCategory(val label: String) {
    FOLDER("Folders"),
    ARCHIVE("Archives"),
    APK("APKs"),
    IMAGE("Images"),
    VIDEO("Videos"),
    AUDIO("Audio"),
    PDF("PDF"),
    DOCUMENT("Docs"),
    CODE("Code"),
    FONT("Fonts"),
    OTHER("Other")
}

enum class ArchiveFormat(
    val extension: String,
    val displayName: String,
    val supportsCompression: Boolean,
    val supportsEncryption: Boolean,
    val supportsSplit: Boolean
) {
    ZIP("zip", "ZIP", true, true, true),
    TAR("tar", "TAR", true, false, false),
    TAR_GZ("tar.gz", "TAR.GZ", true, false, false),
    TAR_BZ2("tar.bz2", "TAR.BZ2", true, false, false),
    TAR_XZ("tar.xz", "TAR.XZ", true, false, false),
    SEVEN_Z("7z", "7Z", true, false, false),
    GZ("gz", "GZIP", false, false, false),
    BZ2("bz2", "BZIP2", false, false, false),
    XZ("xz", "XZ", false, false, false),
    UNKNOWN("", "Unknown", false, false, false);

    companion object {
        fun fromFileName(name: String): ArchiveFormat {
            val lower = name.lowercase(Locale.ROOT)
            return when {
                lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> TAR_GZ
                lower.endsWith(".tar.bz2") || lower.endsWith(".tbz2") || lower.endsWith(".tbz") -> TAR_BZ2
                lower.endsWith(".tar.xz") || lower.endsWith(".txz") -> TAR_XZ
                lower.endsWith(".zip") || lower.endsWith(".apk") || lower.endsWith(".jar") || lower.endsWith(".aab") || lower.endsWith(".cbz") -> ZIP
                lower.endsWith(".7z") -> SEVEN_Z
                lower.endsWith(".tar") -> TAR
                lower.endsWith(".gz") -> GZ
                lower.endsWith(".bz2") -> BZ2
                lower.endsWith(".xz") -> XZ
                else -> UNKNOWN
            }
        }

        val creatableFormats = listOf(ZIP, SEVEN_Z, TAR_GZ, TAR_XZ, TAR_BZ2, TAR)
    }
}

enum class CompressionLevel(val level: Int, val label: String, val subtitle: String) {
    STORE(0, "Store", "Fastest · No compression"),
    FAST(1, "Fast", "High speed · Light ratio"),
    BALANCED(6, "Balanced", "Best speed / size mix"),
    MAX(9, "Max", "Smallest · Slower")
}

enum class SplitVolumeOption(val bytes: Long, val label: String) {
    NONE(0L, "Single file"),
    MB_10(10L * 1024 * 1024, "10 MB"),
    MB_50(50L * 1024 * 1024, "50 MB"),
    MB_100(100L * 1024 * 1024, "100 MB"),
    MB_700(700L * 1024 * 1024, "700 MB"),
    GB_1(1024L * 1024 * 1024, "1 GB")
}

enum class SortField(val label: String) {
    NAME("Name"),
    SIZE("Size"),
    DATE("Date modified"),
    TYPE("Type")
}

data class SortConfig(
    val field: SortField = SortField.NAME,
    val ascending: Boolean = true,
    val foldersFirst: Boolean = true
)

data class FileItem(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val lastModified: Long,
    val extension: String,
    val category: FileCategory,
    val isHidden: Boolean = false,
    val childCount: Int? = null,
    val canRead: Boolean = true,
    val canWrite: Boolean = true
) {
    val archiveFormat: ArchiveFormat
        get() = if (isDirectory) ArchiveFormat.UNKNOWN else ArchiveFormat.fromFileName(name)

    val isArchive: Boolean
        get() = archiveFormat != ArchiveFormat.UNKNOWN
}

data class ArchiveEntryItem(
    val fullPath: String,
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val compressedSize: Long,
    val lastModified: Long,
    val isEncrypted: Boolean = false,
    val method: String = "",
    val crc: Long? = null
) {
    val category: FileCategory
        get() = if (isDirectory) FileCategory.FOLDER else FileClassifier.classify(name)
}

data class ArchiveMetadata(
    val archivePath: String,
    val archiveName: String,
    val format: ArchiveFormat,
    val archiveSize: Long,
    val uncompressedSize: Long,
    val entryCount: Int,
    val fileCount: Int,
    val folderCount: Int,
    val isEncrypted: Boolean,
    val entries: List<ArchiveEntryItem>
) {
    val savingsPercent: Int
        get() {
            if (uncompressedSize <= 0L) return 0
            val saved = ((uncompressedSize - archiveSize).toDouble() / uncompressedSize.toDouble()) * 100.0
            return saved.toInt().coerceIn(0, 99)
        }
}

data class EngineSettings(
    val workerThreads: Int = Runtime.getRuntime().availableProcessors().coerceIn(2, 6),
    val bufferSizeBytes: Int = 256 * 1024,
    val zipSlipProtection: Boolean = true,
    val zipBombGuard: Boolean = true,
    val defaultCompression: CompressionLevel = CompressionLevel.BALANCED,
    val deleteAfterExtract: Boolean = false,
    val showHiddenFiles: Boolean = false
)

data class BenchmarkResult(
    val datasetSizeBytes: Long,
    val fileCount: Int,
    val baselineDurationMs: Long,
    val baselineMbPerSec: Double,
    val optimizedDurationMs: Long,
    val optimizedMbPerSec: Double,
    val speedupFactor: Double,
    val workersUsed: Int,
    val bufferKb: Int,
    val completedAtMs: Long = System.currentTimeMillis()
)

data class ChecksumResult(
    val filePath: String,
    val crc32: String,
    val md5: String,
    val sha256: String,
    val durationMs: Long
)

object FileClassifier {
    private val archiveExts = setOf("zip", "7z", "tar", "gz", "tgz", "bz2", "tbz2", "tbz", "xz", "txz", "jar", "aab", "cbz")
    private val imageExts = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "svg", "avif")
    private val videoExts = setOf("mp4", "mkv", "webm", "mov", "avi", "flv", "m4v", "3gp")
    private val audioExts = setOf("mp3", "flac", "wav", "m4a", "aac", "ogg", "opus", "wma")
    private val docExts = setOf("doc", "docx", "txt", "md", "rtf", "odt", "xls", "xlsx", "csv", "ppt", "pptx")
    private val codeExts = setOf("kt", "java", "py", "js", "ts", "tsx", "jsx", "json", "xml", "yaml", "yml", "html", "css", "sh", "c", "cpp", "h", "rs", "go", "gradle", "kts", "sql", "ini", "toml", "log", "properties")
    private val fontExts = setOf("ttf", "otf", "woff", "woff2")

    fun extensionOf(name: String): String {
        val lower = name.lowercase(Locale.ROOT)
        return when {
            lower.endsWith(".tar.gz") -> "tar.gz"
            lower.endsWith(".tar.bz2") -> "tar.bz2"
            lower.endsWith(".tar.xz") -> "tar.xz"
            else -> name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        }
    }

    fun classify(name: String): FileCategory {
        val ext = extensionOf(name)
        return when {
            ext == "apk" || ext == "apks" || ext == "xapk" -> FileCategory.APK
            ext in archiveExts -> FileCategory.ARCHIVE
            ext == "pdf" -> FileCategory.PDF
            ext in imageExts -> FileCategory.IMAGE
            ext in videoExts -> FileCategory.VIDEO
            ext in audioExts -> FileCategory.AUDIO
            ext in docExts -> FileCategory.DOCUMENT
            ext in codeExts -> FileCategory.CODE
            ext in fontExts -> FileCategory.FONT
            else -> FileCategory.OTHER
        }
    }
}

object FormatUtils {
    private val dateFormat = ThreadLocal.withInitial {
        SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.getDefault())
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "0 B"
        if (bytes < 1024L) return "$bytes B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt().coerceAtMost(units.lastIndex)
        val value = bytes / 1024.0.pow(digitGroups.toDouble())
        return if (value >= 100 || digitGroups == 0) {
            String.format(Locale.US, "%.0f %s", value, units[digitGroups])
        } else {
            String.format(Locale.US, "%.1f %s", value, units[digitGroups])
        }
    }

    fun formatSpeed(mbPerSec: Double): String {
        return when {
            mbPerSec <= 0.0 -> "0 MB/s"
            mbPerSec >= 100.0 -> String.format(Locale.US, "%.0f MB/s", mbPerSec)
            mbPerSec >= 10.0 -> String.format(Locale.US, "%.1f MB/s", mbPerSec)
            else -> String.format(Locale.US, "%.2f MB/s", mbPerSec)
        }
    }

    fun formatEta(seconds: Long): String {
        if (seconds <= 0L) return "< 1s"
        val m = seconds / 60
        val s = seconds % 60
        return if (m > 0) "${m}m ${s}s" else "${s}s"
    }

    fun formatDate(millis: Long): String {
        if (millis <= 0L) return "—"
        return dateFormat.get()?.format(Date(millis)) ?: "—"
    }

    fun formatDurationMs(ms: Long): String {
        return when {
            ms < 1000L -> "$ms ms"
            ms < 60_000L -> String.format(Locale.US, "%.2f s", ms / 1000.0)
            else -> {
                val m = ms / 60_000L
                val s = (ms % 60_000L) / 1000L
                "${m}m ${s}s"
            }
        }
    }
}
