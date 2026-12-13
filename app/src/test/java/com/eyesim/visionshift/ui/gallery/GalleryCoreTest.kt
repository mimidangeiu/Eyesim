package com.eyesim.visionshift.ui.gallery

import com.eyesim.visionshift.data.MediaKind
import com.eyesim.visionshift.data.model.VisionMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GalleryCoreTest {

    @Test
    fun `parseModeFromFileName extracts photo and video mode IDs`() {
        assertEquals(VisionMode.DOG, GalleryCore.parseModeFromFileName("eyesim_dog_1700000000.jpg"))
        assertEquals(VisionMode.CAT, GalleryCore.parseModeFromFileName("eyesim_vid_cat_1700000000.mp4"))
        assertEquals(VisionMode.NORMAL, GalleryCore.parseModeFromFileName("unknown_file.jpg"))
    }

    @Test
    fun `isInternalCompanionFile excludes human companion and collage cache files`() {
        assertTrue(GalleryCore.isInternalCompanionFile("eyesim_dog_123_human.jpg"))
        assertTrue(GalleryCore.isInternalCompanionFile("collage_eyesim_dog_123.jpg"))
        assertFalse(GalleryCore.isInternalCompanionFile("eyesim_dog_123.jpg"))
        assertFalse(GalleryCore.isInternalCompanionFile("eyesim_vid_fly_123.mp4"))
    }

    @Test
    fun `filterEntries filters photos and videos accurately`() {
        val photoEntry = GalleryEntry(
            file = File("eyesim_dog_1.jpg"),
            humanCompanionFile = null,
            kind = MediaKind.PHOTO,
            mode = VisionMode.DOG,
            timestampMs = 200L
        )
        val videoEntry = GalleryEntry(
            file = File("eyesim_vid_cat_2.mp4"),
            humanCompanionFile = null,
            kind = MediaKind.VIDEO,
            mode = VisionMode.CAT,
            timestampMs = 100L
        )
        val all = listOf(photoEntry, videoEntry)

        assertEquals(2, GalleryCore.filterEntries(all, GalleryFilter.ALL).size)
        assertEquals(listOf(photoEntry), GalleryCore.filterEntries(all, GalleryFilter.PHOTOS))
        assertEquals(listOf(videoEntry), GalleryCore.filterEntries(all, GalleryFilter.VIDEOS))
    }

    @Test
    fun `selection helpers toggle select-all and prune consistently`() {
        val e1 = GalleryEntry(File("a.jpg"), null, MediaKind.PHOTO, VisionMode.DOG, 100L)
        val e2 = GalleryEntry(File("b.mp4"), null, MediaKind.VIDEO, VisionMode.CAT, 200L)
        val list = listOf(e1, e2)

        val s1 = GalleryCore.toggleSelection(emptySet(), e1.file.absolutePath)
        assertEquals(setOf(e1.file.absolutePath), s1)
        val s2 = GalleryCore.toggleSelection(s1, e1.file.absolutePath)
        assertTrue(s2.isEmpty())

        val allSelected = GalleryCore.selectAllPaths(list)
        assertEquals(2, allSelected.size)

        val pruned = GalleryCore.pruneSelection(allSelected, listOf(e2))
        assertEquals(setOf(e2.file.absolutePath), pruned)
    }

    @Test
    fun `deleteEntries removes selected drafts companions and cached collages`() {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "eyesim_batch_${System.nanoTime()}").apply {
            mkdirs()
        }
        try {
            val draft1 = File(tempDir, "eyesim_dog_1.jpg").apply { writeText("img1") }
            val human1 = GalleryCore.humanCompanionFor(draft1).apply { writeText("hum1") }
            val collage1 = File(tempDir, "collage_${draft1.name}").apply { writeText("col1") }
            val draft2 = File(tempDir, "eyesim_cat_2.jpg").apply { writeText("img2") }

            val entry1 = GalleryEntry(draft1, human1, MediaKind.PHOTO, VisionMode.DOG, 1L)
            val deleted = GalleryCore.deleteEntries(listOf(entry1))

            assertEquals(1, deleted)
            assertFalse(draft1.exists())
            assertFalse(human1.exists())
            assertFalse(collage1.exists())
            assertTrue(draft2.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
