package com.lito.a5launcher.adb

import java.nio.file.Files
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdbConsoleLogStoreTest {
    @Test
    fun `prefixes timestamp on every non-blank output line without duplicating existing prefixes`() {
        val formatted = formatTimestampedAdbLine(
            line = "uid=0(root)",
            timestampMs = 3_661_234L, // 01:01:01.234 UTC
            zoneId = ZoneOffset.UTC,
        )
        assertEquals("[01:01:01.234] uid=0(root)", formatted)
        assertEquals(AdbLineTone.SUCCESS, classifyAdbOutputTone(formatted))
        assertEquals(
            "[01:01:01.234] already stamped",
            formatTimestampedAdbLine("[01:01:01.234] already stamped", 9_999_999L, ZoneOffset.UTC),
        )
        assertEquals("", formatTimestampedAdbLine("", 3_661_234L, ZoneOffset.UTC))
        assertEquals(AdbLineTone.HEADER, classifyAdbOutputTone("[12:34:56.789] === Header ==="))
        assertEquals(AdbLineTone.ERROR, classifyAdbOutputTone("[12:34:56.789] ERROR: boom"))
    }

    @Test
    fun `persists lines and metadata to disk across store reloads until clear is called`() {
        val tempDir = Files.createTempDirectory("adb-console-store-test").toFile()
        try {
            var savedStatus = AdbConnectionStatus.IDLE
            var savedDetail = ""
            var savedScript = ""

            val store1 = AdbConsoleLogStore(
                storageDir = tempDir,
                loadMeta = { Triple(savedStatus, savedDetail, savedScript) },
                saveMeta = { status, detail, script ->
                    savedStatus = status
                    savedDetail = detail
                    savedScript = script
                },
            )
            store1.updateStatus(AdbConnectionStatus.CONNECTED, "Finished (exit 0)", "split-20-80-diag-fix.sh")
            store1.appendLine("=== [2026-12-22] split-20-80-diag-fix.sh ===", AdbLineTone.HEADER)
            store1.appendLine("uid=0(root)")
            store1.appendLine("lookup SnapMode=0")
            store1.flushForTest()

            val store2 = AdbConsoleLogStore(
                storageDir = tempDir,
                loadMeta = { Triple(savedStatus, savedDetail, savedScript) },
                saveMeta = { status, detail, script ->
                    savedStatus = status
                    savedDetail = detail
                    savedScript = script
                },
            )
            val snap = store2.snapshot.value
            assertEquals(3, snap.lines.size)
            assertTrue(snap.lines[1].text.endsWith("] uid=0(root)"))
            assertEquals(AdbLineTone.SUCCESS, snap.lines[1].tone)
            assertEquals(AdbConnectionStatus.CONNECTED, snap.status)
            assertEquals("split-20-80-diag-fix.sh", snap.lastScriptLabel)
            assertTrue(store2.exportText().contains("lookup SnapMode=0"))

            store2.clear()
            store2.flushForTest()

            val store3 = AdbConsoleLogStore(
                storageDir = tempDir,
                loadMeta = { Triple(savedStatus, savedDetail, savedScript) },
                saveMeta = { status, detail, script ->
                    savedStatus = status
                    savedDetail = detail
                    savedScript = script
                },
            )
            assertTrue(store3.snapshot.value.lines.isEmpty())
            assertEquals(AdbConnectionStatus.IDLE, store3.snapshot.value.status)
            assertEquals("", store3.snapshot.value.lastScriptLabel)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
