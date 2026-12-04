package tachiyomi.domain.release.interactor

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class ReleaseVersionTest {
    @Test
    fun `Compare versions lexicographically and reject downgrades`() {
        ReleaseVersion.isNewer("v0.9.9", "1.0.0") shouldBe false
        ReleaseVersion.isNewer("v1.0.0", "0.9.9") shouldBe true
        ReleaseVersion.isNewer("v0.1.0-beta.10", "0.1.0-beta.2") shouldBe true
        ReleaseVersion.isNewer("v0.1.0", "0.1.0-beta.9") shouldBe true
        ReleaseVersion.isNewer("v0.1.0-beta.1", "0.1.0-beta.1") shouldBe false
        ReleaseVersion.isNewer("invalid", "0.1.0") shouldBe false
    }

    @Test
    fun `Preview accepts later channels but stable never accepts previews`() {
        ReleaseVersion.accepts("v0.2.0-beta.1", "0.1.0") shouldBe false
        ReleaseVersion.accepts("v0.2.0-alpha.1", "0.1.0-beta.1") shouldBe false
        ReleaseVersion.accepts("v0.1.0-beta.2", "0.1.0-beta.1") shouldBe true
        ReleaseVersion.accepts("v0.1.0", "0.1.0-beta.1") shouldBe true
    }
}
