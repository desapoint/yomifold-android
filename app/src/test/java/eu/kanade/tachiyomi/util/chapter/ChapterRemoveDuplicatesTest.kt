package eu.kanade.tachiyomi.util.chapter

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter

class ChapterRemoveDuplicatesTest {

    @Test
    fun `keeps different volumes and unnumbered entries while preferring selected edition`() {
        val volumeOne = chapter(1, "Vol. 1 Ch. 1", 1.0)
        val alternate = chapter(2, "Volume 1 Chapter 1", 1.0)
        val volumeTwo = chapter(3, "Vol. 2 Ch. 1", 1.0)
        val missingVolume = chapter(4, "Chapter 1", 1.0)
        val extra = chapter(5, "Extra", -1.0)
        val announcement = chapter(6, "Announcement", -1.0)

        listOf(volumeOne, alternate, volumeTwo, missingVolume, extra, announcement)
            .removeDuplicates(alternate) shouldBe listOf(alternate, volumeTwo, missingVolume, extra, announcement)
    }

    private fun chapter(id: Long, name: String, number: Double) =
        Chapter.create().copy(id = id, name = name, chapterNumber = number)
}
