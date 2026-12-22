package com.arcflow.archiver

import com.arcflow.archiver.data.model.ArchiveFormat
import com.arcflow.archiver.data.model.CompressionLevel
import com.arcflow.archiver.data.model.EngineSettings
import com.arcflow.archiver.engine.ArchiveEngine
import com.arcflow.archiver.engine.CompressRequest
import com.arcflow.archiver.engine.ExtractRequest
import com.arcflow.archiver.engine.InvalidPasswordException
import com.arcflow.archiver.engine.PasswordRequiredException
import com.arcflow.archiver.engine.PathSecurity
import com.arcflow.archiver.engine.SecurityExceptionZipSlip
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ArchiveEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val engine = ArchiveEngine()

    @Test
    fun zipCompressInspectExtractRoundTrip() = runTest {
        val srcDir = tempFolder.newFolder("source")
        val nested = File(srcDir, "sub").apply { mkdirs() }
        val f1 = File(srcDir, "hello.txt").apply { writeText("Hello ArcFlow parallel engine!") }
        val f2 = File(nested, "data.json").apply { writeText("""{"fast":true,"material":"you"}""") }
        val zipFile = File(tempFolder.root, "pack.zip")
        val outDir = tempFolder.newFolder("out")

        engine.compress(
            CompressRequest(
                sourceFiles = listOf(srcDir),
                outputFile = zipFile,
                format = ArchiveFormat.ZIP,
                compressionLevel = CompressionLevel.BALANCED,
                settings = EngineSettings(workerThreads = 4, bufferSizeBytes = 64 * 1024)
            )
        ) {}

        val meta = engine.inspectArchive(zipFile)
        assertEquals(ArchiveFormat.ZIP, meta.format)
        assertTrue(meta.fileCount >= 2)

        val testResult = engine.testArchive(zipFile)
        assertTrue("Expected integrity OK: ${testResult.message}", testResult.ok)

        val count = engine.extract(
            ExtractRequest(
                archiveFile = zipFile,
                destinationDir = outDir,
                settings = EngineSettings(workerThreads = 4, bufferSizeBytes = 64 * 1024)
            )
        ) {}
        assertTrue(count >= 2)
        assertEquals(f1.readText(), File(outDir, "source/hello.txt").readText())
        assertEquals(f2.readText(), File(outDir, "source/sub/data.json").readText())
    }

    @Test
    fun tarGzRoundTrip() = runTest {
        val f = tempFolder.newFile("sample.txt").apply { writeText("TAR.GZ streaming compression check") }
        val tarGz = File(tempFolder.root, "sample.tar.gz")
        val outDir = tempFolder.newFolder("tar_out")

        engine.compress(
            CompressRequest(
                sourceFiles = listOf(f),
                outputFile = tarGz,
                format = ArchiveFormat.TAR_GZ,
                compressionLevel = CompressionLevel.FAST
            )
        ) {}

        val meta = engine.inspectArchive(tarGz)
        assertEquals(ArchiveFormat.TAR_GZ, meta.format)
        assertEquals(1, meta.fileCount)

        engine.extract(ExtractRequest(tarGz, outDir)) {}
        assertEquals(f.readText(), File(outDir, "sample.txt").readText())
    }

    @Test
    fun encryptedZipRequiresAndVerifiesPassword() = runTest {
        val secretFile = tempFolder.newFile("secret.txt").apply { writeText("Top secret AES-256 payload") }
        val encZip = File(tempFolder.root, "secret.zip")
        val outDir = tempFolder.newFolder("enc_out")

        engine.compress(
            CompressRequest(
                sourceFiles = listOf(secretFile),
                outputFile = encZip,
                format = ArchiveFormat.ZIP,
                compressionLevel = CompressionLevel.BALANCED,
                password = "arcflow-strong-password"
            )
        ) {}

        var threwRequired = false
        try {
            engine.extract(ExtractRequest(encZip, outDir, password = null)) {}
        } catch (_: PasswordRequiredException) {
            threwRequired = true
        }
        assertTrue("Expected PasswordRequiredException", threwRequired)

        var threwInvalid = false
        try {
            engine.extract(ExtractRequest(encZip, outDir, password = "wrong-password")) {}
        } catch (_: InvalidPasswordException) {
            threwInvalid = true
        }
        assertTrue("Expected InvalidPasswordException", threwInvalid)

        engine.extract(ExtractRequest(encZip, outDir, password = "arcflow-strong-password")) {}
        assertEquals(secretFile.readText(), File(outDir, "secret.txt").readText())
    }

    @Test
    fun zipSlipAttackIsBlocked() = runTest {
        val evilZip = File(tempFolder.root, "evil.zip")
        ZipOutputStream(FileOutputStream(evilZip)).use { zos ->
            zos.putNextEntry(ZipEntry("../../outside.txt"))
            zos.write("pwned".toByteArray())
            zos.closeEntry()
        }
        val destDir = tempFolder.newFolder("safe_dest")

        var blocked = false
        try {
            engine.extract(
                ExtractRequest(
                    archiveFile = evilZip,
                    destinationDir = destDir,
                    settings = EngineSettings(zipSlipProtection = true, workerThreads = 1)
                )
            ) {}
        } catch (_: SecurityExceptionZipSlip) {
            blocked = true
        }
        assertTrue("Expected Zip Slip guard to block traversal entry", blocked)
    }

    @Test
    fun stripArchiveExtensionHandlesCompoundFormats() {
        assertEquals("backup", PathSecurity.stripArchiveExtension("backup.tar.gz"))
        assertEquals("backup", PathSecurity.stripArchiveExtension("backup.tar.xz"))
        assertEquals("assets", PathSecurity.stripArchiveExtension("assets.7z"))
        assertEquals("photos", PathSecurity.stripArchiveExtension("photos.zip"))
    }
}
