package com.arcflow.archiver

import com.arcflow.archiver.data.model.FormatUtils
import com.arcflow.archiver.engine.ChecksumEngine
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ChecksumEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun computesKnownCrc32Md5Sha256InSinglePass() = runTest {
        val file = tempFolder.newFile("abc.txt").apply { writeText("abc") }
        val result = ChecksumEngine.compute(file)

        assertEquals("352441C2", result.crc32)
        assertEquals("900150983cd24fb0d6963f7d28e17f72", result.md5)
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", result.sha256)
    }

    @Test
    fun formatsBytesAndSpeedsCleanly() {
        assertEquals("512 B", FormatUtils.formatBytes(512))
        assertEquals("1.0 KB", FormatUtils.formatBytes(1024))
        assertEquals("2.5 MB", FormatUtils.formatBytes((2.5 * 1024 * 1024).toLong()))
        assertEquals("42.5 MB/s", FormatUtils.formatSpeed(42.5))
        assertEquals("1m 5s", FormatUtils.formatEta(65))
    }
}
