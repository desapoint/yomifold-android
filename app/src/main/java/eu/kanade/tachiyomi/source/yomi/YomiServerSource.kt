package eu.kanade.tachiyomi.source.yomi

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.Request
import java.io.IOException

@Inject
@SingleIn(AppScope::class)
class YomiServerSource(
    private val connection: YomiServerConnection,
    private val json: Json,
) : HttpSource() {

    override val id = ID
    override val name = "Yomi Server"
    override val lang = "all"
    override val supportsLatest = true
    override val baseUrl get() = connection.browseUrl().removeSuffix("/")
    override val client get() = connection.client

    @Serializable
    private class SeriesPage(val total: Long, val items: List<Series>)

    @Serializable
    private class Series(
        val rootId: String,
        val key: String,
        val title: String,
        val hasCover: Boolean,
        val coverRevision: String? = null,
    )

    @Serializable
    private class SeriesDetails(
        val title: String,
        val hasCover: Boolean,
        val chapters: List<Chapter>,
        val coverRevision: String? = null,
        val author: String? = null,
        val artist: String? = null,
        val description: String? = null,
    )

    @Serializable
    private class Chapter(val contentId: String, val title: String, val chapter: String? = null)

    @Serializable
    private class Manifest(val pageCount: Int, val pageRevision: Long? = null)

    @Serializable
    private class LayoutSwitchResponse(val match: YomiLayoutMatch? = null)

    override suspend fun getPopularManga(page: Int) = catalogPage(page, "series")

    override fun getFilterList() = YomiCatalogFilters.list()

    override suspend fun getSearchManga(page: Int, query: String, filters: FilterList) = catalogPage(
        page,
        "series",
        query,
        filters,
    )

    override suspend fun getLatestUpdates(page: Int): MangasPage = try {
        catalogPage(page, "series/latest")
    } catch (e: HttpException) {
        if (e.code != 404) throw e
        throw IOException("Update Yomifold Server to use the Latest tab.", e)
    }

    private suspend fun catalogPage(
        page: Int,
        endpoint: String,
        query: String = "",
        filters: FilterList = FilterList(),
    ): MangasPage {
        val server = connection.serverId()
        val offset = YomiCatalogFilters.offset(page, PAGE_SIZE, filters)
        val catalogEndpoint = if (YomiCatalogFilters.active(filters)) "series/filter" else endpoint
        val url = connection.url(catalogEndpoint, server) {
            addQueryParameter("offset", offset.toString())
            addQueryParameter("limit", PAGE_SIZE.toString())
            if (query.isNotBlank()) addQueryParameter("search", query.trim().take(160))
            YomiCatalogFilters.apply(this, filters)
        }
        val result = try {
            fetch<SeriesPage>(url)
        } catch (e: HttpException) {
            if (e.code != 404 || catalogEndpoint == endpoint) throw e
            throw IOException("Update Yomifold Server to filter the catalog.", e)
        }
        val manga = result.items.map { item ->
            val root = checked(item.rootId, UUID)
            val key = checked(item.key, SERIES_KEY)
            val path = "series/$root/$key"
            seriesManga(server, path, item.title, item.hasCover, item.coverRevision)
        }
        return MangasPage(manga, offset + result.items.size < result.total)
    }

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        if (!fetchDetails && !fetchChapters) return SMangaUpdate(manga, chapters)
        val match = SERIES_PATH.matchEntire(manga.url) ?: throw IOException("Invalid Yomi Server series.")
        val (_, server, root, key) = match.groupValues
        val path = "series/$root/$key"
        val details = fetch<SeriesDetails>(connection.url(path, server))
        return SMangaUpdate(
            if (fetchDetails) {
                seriesManga(
                    server,
                    path,
                    details.title,
                    details.hasCover,
                    details.coverRevision,
                    initialized = true,
                ).apply {
                    author = details.author
                    artist = details.artist
                    description = details.description
                }
            } else {
                manga
            },
            if (fetchChapters) {
                details.chapters.map { item ->
                    SChapter.create().apply {
                        name = item.title
                        url = "/$server/chapters/$root/${checked(item.contentId, CONTENT_ID)}"
                        chapter_number = item.chapter?.toFloatOrNull() ?: -2F
                    }
                }
            } else {
                chapters
            },
        )
    }

    override suspend fun getPageList(chapter: SChapter): List<Page> {
        NATIVE_CHAPTER_PATH.matchEntire(chapter.url)?.let { match ->
            val (server, path, revision) = match.destructured
            return List(layoutPageCount(server, path, revision)) { index ->
                Page(index, imageUrl = "/$server/$path/pages/$index?revision=$revision")
            }
        }
        val match = CHAPTER_PATH.matchEntire(chapter.url) ?: throw IOException("Invalid Yomi Server chapter.")
        val (_, server, root, content) = match.groupValues
        val path = "chapters/$root/$content"
        val manifest = fetch<Manifest>(connection.url(path, server))
        if (manifest.pageCount <= 0) throw IOException("The server returned an empty archive.")
        val revision = manifest.pageRevision?.takeIf { it > 0 }?.let { "?revision=$it" }.orEmpty()
        return List(manifest.pageCount) { index ->
            Page(index, imageUrl = "/$server/$path/pages/$index$revision")
        }
    }

    suspend fun layoutPageCount(chapterUrl: String): Int {
        val match = NATIVE_CHAPTER_PATH.matchEntire(chapterUrl) ?: throw IOException("Invalid Yomi Server section.")
        val (server, path, revision) = match.destructured
        return layoutPageCount(server, path, revision)
    }

    private suspend fun layoutPageCount(server: String, path: String, revision: String): Int {
        val manifest = fetch<Manifest>(connection.url(path, server))
        if (manifest.pageRevision != revision.toLongOrNull()) {
            throw IOException("This release changed. Reopen its layout to load the current pages.")
        }
        if (manifest.pageCount <= 0) throw IOException("The server returned an empty reading section.")
        return manifest.pageCount
    }

    override fun imageRequest(page: Page): Request {
        NATIVE_PAGE_PATH.matchEntire(page.imageUrl.orEmpty())?.let { match ->
            val (server, path, index, revision) = match.destructured
            return GET(
                connection.url("$path/pages/$index", server) {
                    addQueryParameter("revision", revision)
                }.toString(),
            )
        }
        val match = PAGE_PATH.matchEntire(page.imageUrl.orEmpty()) ?: throw IOException("Invalid Yomi Server page.")
        val (server, root, content, index, revision) = match.destructured
        return GET(
            connection.url("chapters/$root/$content/pages/$index", server) {
                if (revision.isNotEmpty()) addQueryParameter("revision", revision)
            }.toString(),
        )
    }

    suspend fun readLayout(mangaUrl: String, release: String? = null, chapters: Boolean = false): YomiReaderLayout {
        val (server, root, series) = seriesIdentity(mangaUrl)
        val layout = fetch<YomiReaderLayout>(
            connection.url("series/$root/$series/layout-reader", server) {
                if (release != null) addQueryParameter("release", checked(release, CONTENT_ID))
                if (chapters) addQueryParameter("chapters", "true")
            },
        )
        if (layout.chapters.any {
                val path = NATIVE_CHAPTER_PATH.matchEntire(it.readerUrl(server))?.groupValues?.get(2)
                path == null || !path.startsWith("layouts/$root/$series/${layout.release}/")
            }
        ) {
            throw IOException("The server returned a section from a different release.")
        }
        return layout
    }

    suspend fun setPreferredLayout(mangaUrl: String, release: String?) {
        val (server, root, series) = seriesIdentity(mangaUrl)
        connection.setPreferredLayout(server, root, series, release?.let { checked(it, CONTENT_ID) })
    }

    suspend fun matchLayout(chapterUrl: String, page: Int, target: String): YomiLayoutMatch? {
        val match = NATIVE_CHAPTER_PATH.matchEntire(chapterUrl) ?: return null
        val (server, path, revision) = match.destructured
        return fetch<LayoutSwitchResponse>(
            connection.url("$path/switch", server) {
                addQueryParameter("target", checked(target, CONTENT_ID))
                addQueryParameter("page", page.toString())
                addQueryParameter("revision", revision)
            },
        ).match
    }

    fun layoutChapterUrl(mangaUrl: String, chapter: YomiLayoutChapter): String = chapter.readerUrl(
        seriesIdentity(mangaUrl).first,
    )

    fun layoutChapterUrl(mangaUrl: String, release: String, node: String, revision: Long): String {
        val (server, root, series) = seriesIdentity(mangaUrl)
        return "/$server/layouts/$root/$series/${checked(
            release,
            CONTENT_ID,
        )}/${checked(node, CONTENT_ID)}?revision=$revision"
    }

    fun layoutRelease(chapterUrl: String): String? = NATIVE_CHAPTER_PATH.matchEntire(chapterUrl)
        ?.groupValues?.get(2)?.substringBeforeLast('/')?.substringAfterLast('/')

    private fun seriesIdentity(mangaUrl: String): Triple<String, String, String> {
        val match = SERIES_PATH.matchEntire(mangaUrl) ?: throw IOException("Invalid Yomi Server series.")
        val (server, root, series) = match.destructured
        return Triple(server, root, series)
    }

    override fun getMangaUrl(manga: SManga): String = baseUrl

    override fun getChapterUrl(chapter: SChapter): String = baseUrl

    private fun seriesManga(
        server: String,
        path: String,
        title: String,
        cover: Boolean,
        coverRevision: String?,
        initialized: Boolean = false,
    ): SManga =
        SManga.create().apply {
            this.title = title
            url = "/$server/$path"
            thumbnail_url = if (cover) {
                connection.url("$path/cover", server) {
                    coverRevision?.let { addQueryParameter("revision", it) }
                }.toString()
            } else {
                null
            }
            this.initialized = initialized
        }

    private suspend inline fun <reified T> fetch(url: HttpUrl): T = withContext(Dispatchers.IO) {
        client.newCall(GET(url.toString())).awaitSuccess().use { json.decodeFromString<T>(it.body.string()) }
    }

    private fun checked(value: String, pattern: Regex): String {
        if (!pattern.matches(value)) throw IOException("The server returned an invalid library identifier.")
        return value
    }

    companion object {
        const val ID = 0x594F4D4953455256L
        const val EXTENSION_PACKAGE = "eu.kanade.tachiyomi.extension.all.yomiserver"
        private const val PAGE_SIZE = 50
        private const val UUID_PATTERN = "[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}"
        private const val SERIES_KEY_PATTERN = "[a-f0-9]{64}"
        private const val CONTENT_ID_PATTERN = "[a-f0-9]{32}"
        private const val LAYOUT_PATH = "layouts/$UUID_PATTERN/$SERIES_KEY_PATTERN/" +
            "$CONTENT_ID_PATTERN/$CONTENT_ID_PATTERN"
        private val UUID = Regex(UUID_PATTERN)
        private val SERIES_KEY = Regex(SERIES_KEY_PATTERN)
        private val CONTENT_ID = Regex(CONTENT_ID_PATTERN)
        private val SERIES_PATH = Regex("/($UUID_PATTERN)/series/($UUID_PATTERN)/($SERIES_KEY_PATTERN)")
        private val CHAPTER_PATH = Regex("/($UUID_PATTERN)/chapters/($UUID_PATTERN)/($CONTENT_ID_PATTERN)")
        private val NATIVE_CHAPTER_PATH = Regex("/($UUID_PATTERN)/($LAYOUT_PATH)\\?revision=([1-9][0-9]*)")
        private val NATIVE_PAGE_PATH = Regex("/($UUID_PATTERN)/($LAYOUT_PATH)/pages/([0-9]+)\\?revision=([1-9][0-9]*)")
        private val PAGE_PATH =
            Regex(
                "/($UUID_PATTERN)/chapters/($UUID_PATTERN)/($CONTENT_ID_PATTERN)/pages/([0-9]+)(?:\\?revision=([1-9][0-9]*))?",
            )
    }
}
