package eu.kanade.tachiyomi.source.yomi

import android.content.Context

internal class YomiLayoutProgress(context: Context) {
    private val preferences = context.getSharedPreferences("yomi-layout-reading", Context.MODE_PRIVATE)

    data class Position(val url: String, val page: Int, val finished: Boolean)

    fun read(mangaUrl: String, release: String): Position? {
        val key = "$mangaUrl/$release"
        val url = preferences.getString("$key/section", null) ?: return null
        return Position(url, preferences.getInt("$key/page", 0), preferences.getBoolean("$key/finished", false))
    }

    fun save(mangaUrl: String, release: String, position: Position) {
        val key = "$mangaUrl/$release"
        preferences.edit()
            .putString("$key/section", position.url)
            .putInt("$key/page", position.page)
            .putBoolean("$key/finished", position.finished)
            .apply()
    }
}
