package tachiyomi.data.release

import android.os.Build
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.parseAs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import tachiyomi.domain.release.interactor.GetApplicationRelease
import tachiyomi.domain.release.interactor.ReleaseVersion
import tachiyomi.domain.release.model.Release
import tachiyomi.domain.release.service.ReleaseService

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class ReleaseServiceImpl(
    private val networkService: NetworkHelper,
    private val json: Json,
) : ReleaseService {

    override suspend fun latest(arguments: GetApplicationRelease.Arguments): Release? {
        val releases = withContext(Dispatchers.IO) {
            with(json) {
                networkService.client
                    .newCall(GET("https://api.github.com/repos/${arguments.repository}/releases?per_page=100"))
                    .awaitSuccess()
                    .parseAs<List<GithubRelease>>()
            }
        }

        val release = releases
            .filter { !it.draft && it.prerelease == it.version.contains("-") }
            .filter { ReleaseVersion.accepts(it.version, arguments.versionName) }
            .filter { getDownloadLink(it, arguments.isFoss) != null }
            .maxWithOrNull { a, b -> ReleaseVersion.compare(a.version, b.version) ?: 0 }
            ?: return null
        val downloadLink = getDownloadLink(release, arguments.isFoss) ?: return null

        return Release(
            version = release.version,
            info = release.info.substringBeforeLast("<!-->").replace(gitHubUsernameMentionRegex) { mention ->
                "[${mention.value}](https://github.com/${mention.value.substring(1)})"
            },
            releaseLink = release.releaseLink,
            downloadLink = downloadLink,
        )
    }

    private fun getDownloadLink(release: GithubRelease, isFoss: Boolean): String? {
        if (isFoss) return null
        val abi = Build.SUPPORTED_ABIS.firstOrNull()
        val expected = listOf("yomifold-$abi-${release.version}.apk", "yomifold-${release.version}.apk")
        return expected.firstNotNullOfOrNull { name ->
            release.assets.firstOrNull { it.name == name }?.downloadLink
        }
    }

    companion object {
        /**
         * Regular expression that matches a mention to a valid GitHub username, like it's
         * done in GitHub Flavored Markdown. It follows these constraints:
         *
         * - Alphanumeric with single hyphens (no consecutive hyphens)
         * - Cannot begin or end with a hyphen
         * - Max length of 39 characters
         *
         * Reference: https://stackoverflow.com/a/30281147
         */
        private val gitHubUsernameMentionRegex = """\B@([a-z0-9](?:-(?=[a-z0-9])|[a-z0-9]){0,38}(?<=[a-z0-9]))"""
            .toRegex(RegexOption.IGNORE_CASE)
    }
}
