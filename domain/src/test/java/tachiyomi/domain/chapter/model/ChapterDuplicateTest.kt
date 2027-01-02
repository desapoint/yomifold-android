package tachiyomi.domain.chapter.model

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class ChapterDuplicateTest {

    @Test
    fun `same chapter in different volumes is not a duplicate`() {
        val first = chapter("Volume 1 Chapter 4")
        first.isDuplicateOf(chapter("Vol. 2 Chapter 4")) shouldBe false
        first.isDuplicateOf(chapter("Vol.01 Ch. 4")) shouldBe true
    }

    @Test
    fun `unknown volume cannot identify a known volume`() {
        val first = chapter("Chapter 4")
        first.isDuplicateOf(chapter("Chapter 4 - alternate translation")) shouldBe true
        first.isDuplicateOf(chapter("Vol. 1 Chapter 4")) shouldBe false
        chapter("Vol. 1 Chapter 4").isDuplicateOf(first) shouldBe false
    }

    @Test
    fun `unnumbered chapters are never automatically duplicates`() {
        val first = Chapter.create().copy(name = "Bonus")
        first.isDuplicateOf(first.copy(name = "Announcement")) shouldBe false
    }

    @Test
    fun `variant chapter numbers remain separate`() {
        chapter("Vol. 1 Chapter 4").isDuplicateOf(
            chapter("Vol. 1 Chapter 4.5").copy(chapterNumber = 4.5),
        ) shouldBe false
    }

    private fun chapter(name: String) = Chapter.create().copy(name = name, chapterNumber = 4.0)
}
