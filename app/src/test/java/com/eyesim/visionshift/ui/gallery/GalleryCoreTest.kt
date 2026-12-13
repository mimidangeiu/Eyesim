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
}
