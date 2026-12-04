package tachiyomi.domain.release.interactor

/** Independent Yomifold release ordering. Stable follows rc, beta, alpha and dev. */
object ReleaseVersion {
    private val pattern = Regex("""^v?(\d+)\.(\d+)\.(\d+)(?:-(dev|alpha|beta|rc)\.(\d+))?$""")
    private val channels = listOf("dev", "alpha", "beta", "rc", "")

    private data class Version(val major: Int, val minor: Int, val patch: Int, val channel: Int, val sequence: Int)

    private fun parse(value: String): Version? {
        val match = pattern.matchEntire(value) ?: return null
        val (major, minor, patch, channel, sequence) = match.destructured
        return Version(
            major.toIntOrNull() ?: return null,
            minor.toIntOrNull() ?: return null,
            patch.toIntOrNull() ?: return null,
            channels.indexOf(channel),
            if (sequence.isEmpty()) 0 else sequence.toIntOrNull() ?: return null,
        )
    }

    fun compare(left: String, right: String): Int? {
        val a = parse(left) ?: return null
        val b = parse(right) ?: return null
        return compareValuesBy(
            a,
            b,
            Version::major,
            Version::minor,
            Version::patch,
            Version::channel,
            Version::sequence,
        )
    }

    fun isNewer(candidate: String, installed: String): Boolean = (compare(candidate, installed) ?: 0) > 0

    fun accepts(candidate: String, installed: String): Boolean {
        val next = parse(candidate) ?: return false
        val current = parse(installed) ?: return false
        // Stable never opts into previews; previews can move to a later channel or stable.
        return next.channel >= current.channel && isNewer(candidate, installed)
    }
}
