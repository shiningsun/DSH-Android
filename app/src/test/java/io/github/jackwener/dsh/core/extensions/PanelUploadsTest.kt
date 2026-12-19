package io.github.jackwener.dsh.core.extensions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream

/** What a panel's FilePicker may hand to a plugin: a sanitized name inside the app's own folder, small, short-lived. */
class PanelUploadsTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun namesLoseTheirPathAndControlCharacters() {
        assertEquals("passwd", PanelUploads.sanitizeName("../../etc/passwd"))
        assertEquals("evil.sh", PanelUploads.sanitizeName("C:\\Users\\me\\evil.sh"))
        assertEquals("a_b_c.pdf", PanelUploads.sanitizeName("a\u0000b\nc.pdf"))
        assertEquals("a_b.txt", PanelUploads.sanitizeName("a:b.txt"))
        assertEquals("upload", PanelUploads.sanitizeName(null))
        assertEquals("upload", PanelUploads.sanitizeName(".."))
        assertEquals("upload", PanelUploads.sanitizeName("   "))
        assertEquals("hidden", PanelUploads.sanitizeName(".hidden"))
        assertEquals("report v2.pdf", PanelUploads.sanitizeName(" report v2.pdf "))
    }

    @Test fun longNamesAreCutButKeepTheirExtension() {
        val n = PanelUploads.sanitizeName("a".repeat(300) + ".pdf")
        assertEquals(120, n.length)
        assertTrue(n.endsWith(".pdf"))
        assertEquals(120, PanelUploads.sanitizeName("b".repeat(500)).length)
    }

    @Test fun aSanitizedNameNeverEscapesItsFolder() {
        val dir = tmp.newFolder("pick")
        listOf("../x", "..\\x", "/etc/passwd", "a/../../b", "....//c", "..", ".", "").forEach { raw ->
            val f = java.io.File(dir, PanelUploads.sanitizeName(raw))
            assertEquals(raw, dir.canonicalPath, f.canonicalFile.parentFile!!.path)
        }
    }

    @Test fun pickFoldersAreEightHexCharacters() {
        val ids = (1..20).map { PanelUploads.randomId() }
        assertTrue(ids.all { Regex("[0-9a-f]{8}").matches(it) })
        assertTrue(ids.toSet().size > 1)
    }

    @Test fun copyStopsAtTheLimitAndLeavesNothingBehind() {
        val ok = tmp.newFile("ok")
        assertTrue(PanelUploads.copyLimited(ByteArrayInputStream(ByteArray(100)), ok, max = 100))
        assertEquals(100L, ok.length())
        val big = java.io.File(tmp.root, "big")
        assertFalse(PanelUploads.copyLimited(ByteArrayInputStream(ByteArray(101)), big, max = 100))
        assertFalse("a partial copy must not stay", big.exists())
        assertEquals(25L * 1024 * 1024, PanelUploads.MAX_BYTES)
        assertEquals(10, PanelUploads.MAX_FILES)
    }

    @Test fun purgeRemovesOnlyPicksOlderThanADay() {
        val root = tmp.newFolder("panel-uploads")
        val now = 1_800_000_000_000L
        val old = java.io.File(root, "aaaaaaaa").apply { mkdirs(); java.io.File(this, "f.txt").writeText("x"); setLastModified(now - PanelUploads.MAX_AGE_MS - 1000) }
        val fresh = java.io.File(root, "bbbbbbbb").apply { mkdirs(); setLastModified(now - 1000) }
        assertEquals(1, PanelUploads.purge(root, now))
        assertFalse(old.exists())
        assertTrue(fresh.exists())
        assertEquals(0, PanelUploads.purge(java.io.File(tmp.root, "missing"), now))
    }
}
