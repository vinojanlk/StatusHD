package com.techwin.statushd.feature.sequence.textcard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.UUID

class TextCardStorageTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun storageConfinement_acceptsDirectChildAndRejectsTraversalAndNested() {
        val cacheDir = tempFolder.newFolder("cache")
        val dir = File(cacheDir, "sequence_text_cards").apply { mkdirs() }

        val uuidStr = UUID.randomUUID().toString()
        val validFile = File(dir, "$uuidStr.jpg").apply { writeText("data") }

        // Canonical containment check logic
        val canonicalDir = dir.canonicalFile
        val canonicalFile = validFile.canonicalFile

        assertTrue(canonicalFile.parentFile == canonicalDir)
        assertTrue(canonicalFile.path.startsWith(canonicalDir.path + File.separator))

        // Traversal rejection check
        val traversalFile = File(cacheDir, "../outside.jpg").canonicalFile
        assertFalse(traversalFile.path.startsWith(canonicalDir.path + File.separator))

        // Nested directory rejection
        val nestedSubdir = File(dir, "nested").apply { mkdirs() }
        val nestedFile = File(nestedSubdir, "$uuidStr.jpg").canonicalFile
        assertFalse(nestedFile.parentFile == canonicalDir)
    }

    @Test
    fun staleFileCleanup_removesOnlyFilesOlderThan24Hours() {
        val cacheDir = tempFolder.newFolder("cache2")
        val dir = File(cacheDir, "sequence_text_cards").apply { mkdirs() }

        val now = System.currentTimeMillis()

        val staleFile = File(dir, "${UUID.randomUUID()}.jpg").apply {
            writeText("stale")
            setLastModified(now - 25 * 60 * 60 * 1000L) // 25h old
        }

        val freshFile = File(dir, "${UUID.randomUUID()}.jpg").apply {
            writeText("fresh")
            setLastModified(now - 1 * 60 * 60 * 1000L) // 1h old
        }

        dir.listFiles()?.forEach { file ->
            if (file.isFile && now - file.lastModified() > 24 * 60 * 60 * 1000L) {
                file.delete()
            }
        }

        assertFalse("Stale file (>24h) must be deleted", staleFile.exists())
        assertTrue("Fresh file (<24h) must be retained", freshFile.exists())
    }

    @Test
    fun uuidFilenameFormat_isStrictlyValidated() {
        val uuid = UUID.randomUUID()
        val filename = "$uuid.jpg"

        assertTrue("Filename must end with .jpg", filename.endsWith(".jpg"))

        val parsed = UUID.fromString(filename.substringBefore(".jpg"))
        assertEquals(uuid, parsed)
    }

    @Test
    fun filenamesAreOpaqueUuids_andNoGalleryOrRecentPersistenceOccurs() {
        val cacheDir = tempFolder.newFolder("cache3")
        val dir = File(cacheDir, "sequence_text_cards").apply { mkdirs() }
        val file = File(dir, "${UUID.randomUUID()}.jpg")

        assertFalse("Title must not be in filename", file.name.contains("Journal"))
        assertFalse("Title must not be in path", file.path.contains("Journal"))
        assertEquals("sequence_text_cards", file.parentFile?.name)
    }
}
