package com.eyesim.visionshift.ui.gallery

import com.eyesim.visionshift.data.MediaKind
import com.eyesim.visionshift.data.model.VisionMode
import java.io.File

enum class GalleryFilter {
    ALL,
    PHOTOS,
    VIDEOS
}

data class GalleryEntry(
    val file: File,
    val humanCompanionFile: File?,
    val kind: MediaKind,
    val mode: VisionMode,
    val timestampMs: Long
)

/**
 * Pure JVM-testable helper for scanning session drafts, matching companion Human frames,
 * and filtering gallery items.
 */
object GalleryCore {

    private const val HUMAN_SUFFIX = "_human.jpg"
    private const val COLLAGE_PREFIX = "collage_"

    fun humanCompanionFor(draftFile: File): File {
        val base = draftFile.nameWithoutExtension
        return File(draftFile.parentFile, "$base$HUMAN_SUFFIX")
    }

    fun isInternalCompanionFile(fileName: String): Boolean {
        return fileName.endsWith(HUMAN_SUFFIX) || fileName.startsWith(COLLAGE_PREFIX)
    }

    fun parseModeFromFileName(fileName: String): VisionMode {
        // Expected formats: eyesim_<modeId>_<ts>.jpg or eyesim_vid_<modeId>_<ts>.mp4
        val parts = fileName.substringBeforeLast('.').split('_')
        val candidateId = when {
            parts.size >= 4 && parts[1] == "vid" -> parts[2]
            parts.size >= 3 && parts[1] != "vid" -> parts[1]
            else -> ""
        }
        return VisionMode.entries.firstOrNull { it.id == candidateId } ?: VisionMode.NORMAL
    }

    fun buildEntries(files: List<File>): List<GalleryEntry> {
        return files
            .asSequence()
            .filter { it.isFile && it.length() > 0L && !isInternalCompanionFile(it.name) }
            .filter { it.extension.equals("jpg", true) || it.extension.equals("mp4", true) }
            .sortedByDescending { it.lastModified() }
            .map { file ->
                val kind = if (file.extension.equals("mp4", true)) MediaKind.VIDEO else MediaKind.PHOTO
                val companion = if (kind == MediaKind.PHOTO) {
                    humanCompanionFor(file).takeIf { it.exists() }
                } else {
                    null
                }
                GalleryEntry(
                    file = file,
                    humanCompanionFile = companion,
                    kind = kind,
                    mode = parseModeFromFileName(file.name),
                    timestampMs = file.lastModified()
                )
            }
            .toList()
    }

    fun filterEntries(entries: List<GalleryEntry>, filter: GalleryFilter): List<GalleryEntry> {
        return when (filter) {
            GalleryFilter.ALL -> entries
            GalleryFilter.PHOTOS -> entries.filter { it.kind == MediaKind.PHOTO }
            GalleryFilter.VIDEOS -> entries.filter { it.kind == MediaKind.VIDEO }
        }
    }

    fun toggleSelection(selectedPaths: Set<String>, path: String): Set<String> {
        return if (path in selectedPaths) {
            selectedPaths - path
        } else {
            selectedPaths + path
        }
    }

    fun selectAllPaths(entries: List<GalleryEntry>): Set<String> {
        return entries.mapTo(LinkedHashSet(entries.size)) { it.file.absolutePath }
    }

    fun pruneSelection(selectedPaths: Set<String>, availableEntries: List<GalleryEntry>): Set<String> {
        if (selectedPaths.isEmpty()) return emptySet()
        val available = availableEntries.mapTo(HashSet(availableEntries.size)) { it.file.absolutePath }
        return selectedPaths.filterTo(LinkedHashSet()) { it in available }
    }

    fun deleteEntries(entries: List<GalleryEntry>): Int {
        var deletedCount = 0
        entries.forEach { entry ->
            val removed = entry.file.delete()
            entry.humanCompanionFile?.delete()
            entry.file.parentFile?.let { parent ->
                File(parent, "$COLLAGE_PREFIX${entry.file.name}").delete()
            }
            if (removed || !entry.file.exists()) {
                deletedCount++
            }
        }
        return deletedCount
    }
}
