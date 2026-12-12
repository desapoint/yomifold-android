package eu.kanade.tachiyomi.source.yomi

import kotlinx.serialization.Serializable

@Serializable
data class YomiReleaseChoice(val id: String, val name: String, val pages: Int)

@Serializable
data class YomiReaderLayout(
    val preferred: String? = null,
    val release: String? = null,
    val releases: List<YomiReleaseChoice>,
    val chapters: List<YomiLayoutChapter>,
)

@Serializable
data class YomiLayoutChapter(val title: String, val path: String, val pageRevision: Long) {
    val node: String get() = path.substringAfterLast('/')

    fun readerUrl(server: String): String = "/$server/$path?revision=$pageRevision"
}

@Serializable
data class YomiLayoutMatch(val node: String, val pageIndex: Int? = null, val pageRevision: Long)
