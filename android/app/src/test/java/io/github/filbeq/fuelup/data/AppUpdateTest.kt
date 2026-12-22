package io.github.filbeq.fuelup.data

import java.time.Instant
import java.time.LocalDate
import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateTest {
    @Test
    fun newerIsByNumbersNotByText() {
        assertTrue(isNewer("0.10.0", "0.9.0"))
        assertFalse(isNewer("0.9.0", "0.10.0"))
        assertTrue(isNewer("1.0.0", "0.99.99"))
        assertTrue(isNewer("0.4.1", "0.4.0"))
        assertTrue(isNewer("0.4.10", "0.4.9"))
    }

    @Test
    fun equalOrOlderIsNotNewer() {
        assertFalse(isNewer("0.4.0", "0.4.0"))
        assertFalse(isNewer("0.3.9", "0.4.0"))
        assertFalse(isNewer("0.4.99", "1.0.0"))
    }

    @Test
    fun malformedIsNeverNewer() {
        val malformed = listOf(
            null, "", " ", "0.4", "1", "1.2.3.4", "0.4.0-beta", "v0.4.0", "0.100.0", "0.04.0",
            " 0.4.0", "0.4.0\n", "0,4,0", "-1.0.0", "0..4", "٠.٤.٠", "99999999999.0.0",
        )
        for (text in malformed) {
            assertNull("$text", AppVersion.parse(text))
            assertFalse("$text as candidate", isNewer(text, "0.0.1"))
            assertFalse("$text as installed", isNewer("99.0.0", text))
        }
    }

    @Test
    fun versionTextComesBack() {
        for (text in listOf("0.0.0", "0.3.1", "10.20.99")) assertEquals(text, AppVersion.parse(text).toString())
    }

    /** GitHub's real answer (22 Dec 2026, fields trimmed): only pre-releases, each with an APK and a mapping file. */
    @Test
    fun realAnswer() {
        val json = checkNotNull(javaClass.getResource("/fixtures/releases.json")).readText()
        assertEquals(v("0.3.1"), AppReleases.newest(json, installed = v("0.3.0")))
        assertEquals(v("0.3.1"), AppReleases.newest(json, installed = v("0.1.0")))
        assertNull(AppReleases.newest(json, installed = v("0.3.1")))
        assertNull(AppReleases.newest(json, installed = v("0.4.0")))
    }

    @Test
    fun highestVersionWinsWhateverTheOrder() {
        val json = list(release("0.9.0"), release("0.10.0"), release("0.4.0"))
        assertEquals(v("0.10.0"), AppReleases.newest(json, INSTALLED))
    }

    @Test
    fun preReleasesAndFinalReleasesCount() {
        assertEquals(v("0.5.0"), AppReleases.newest(list(release("0.5.0", more = """"prerelease":true,""")), INSTALLED))
        assertEquals(v("1.0.0"), AppReleases.newest(list(release("1.0.0", more = """"prerelease":false,""")), INSTALLED))
    }

    /** Each unusable release is skipped, and an older good one still counts. */
    @Test
    fun unusableReleasesAreSkipped() {
        val page = "https://github.com/filbeq/FuelUp/releases/tag/v0.9.0"
        val unusable = mapOf(
            "draft" to release("0.9.0", more = """"draft":true,"""),
            "no files" to release("0.9.0", assets = ""),
            "no APK" to release("0.9.0", assets = asset("mapping-0.9.0.txt")),
            "APK still uploading" to release("0.9.0", assets = asset("FuelUp-0.9.0.apk", state = "starter")),
            "tag without v" to release("0.9.0", tag = "0.9.0"),
            "tag with a suffix" to release("0.9.0", tag = "v0.9.0-rc1"),
            "null tag" to """{"tag_name":null,"html_url":"$page","draft":false,"assets":[${asset("a.apk")}]}""",
            "another repository" to release("0.9.0", page = "https://github.com/someone/FuelUp/releases/tag/v0.9.0"),
            "another site" to release("0.9.0", page = "https://example.com/filbeq/FuelUp/releases/tag/v0.9.0"),
            "look-alike host" to release("0.9.0", page = "https://github.com.example.com/filbeq/FuelUp/releases/tag/v0.9.0"),
            "user info trick" to release("0.9.0", page = "https://github.com@example.com/filbeq/FuelUp/releases/tag/v0.9.0"),
            "plain http" to release("0.9.0", page = page.replace("https", "http")),
            "another version's page" to release("0.9.0", page = page.replace("0.9.0", "0.8.0")),
            "path out of the repository" to release("0.9.0", page = "$page/../../../../../someone/x"),
            "no page" to release("0.9.0", page = ""),
        )
        for ((why, release) in unusable) {
            assertNull(why, AppReleases.newest(list(release), INSTALLED))
            assertEquals(why, v("0.5.0"), AppReleases.newest(list(release, release("0.5.0")), INSTALLED))
        }
    }

    @Test
    fun noReleases() {
        assertNull(AppReleases.newest("[]", INSTALLED))
    }

    @Test
    fun notAListOfReleases() {
        for (text in listOf("", "<html>", "[{", """{"message":"API rate limit exceeded for 1.2.3.4"}""")) {
            assertThrows(text, SerializationException::class.java) { AppReleases.newest(text, INSTALLED) }
        }
    }

    @Test
    fun pageIsAlwaysInThisRepository() {
        assertEquals("https://github.com/filbeq/FuelUp/releases/tag/v0.10.0", AppReleases.pageUrl(v("0.10.0")))
    }

    @Test
    fun dueOncePerItalianDay() {
        val morning = Instant.parse("2026-12-22T07:00:00Z")
        val day = LocalDate.of(2026, 12, 22)
        assertTrue(UpdatePolicy.isDue(null, morning))
        assertFalse(UpdatePolicy.isDue(day, morning))
        assertFalse(UpdatePolicy.isDue(day, Instant.parse("2026-12-22T22:59:00Z"))) // 23:59 in Italy
        assertTrue(UpdatePolicy.isDue(day, Instant.parse("2026-12-22T23:00:00Z"))) // midnight in Italy
        // The next morning, earlier than the day before: less than 24 hours later.
        assertTrue(UpdatePolicy.isDue(day, Instant.parse("2026-12-23T06:00:00Z")))
        // The phone's clock was ahead at the last check.
        assertTrue(UpdatePolicy.isDue(LocalDate.of(2027, 5, 1), morning))
    }

    @Test
    fun storeSavesAndLoads() {
        val prefs = MemoryPrefs(mapOf("theme" to "DARK"))
        val store = UpdateStore(prefs)
        assertNull(store.checkedOn)
        assertNull(store.newest)
        assertNull(store.noticeShown)
        store.checkedOn = LocalDate.of(2026, 12, 22)
        store.newest = v("0.10.0")
        store.noticeShown = v("0.9.0")
        with(UpdateStore(prefs)) {
            assertEquals(LocalDate.of(2026, 12, 22), checkedOn)
            assertEquals(v("0.10.0"), newest)
            assertEquals(v("0.9.0"), noticeShown)
        }
        store.newest = null
        assertNull(UpdateStore(prefs).newest)
        assertEquals("DARK", prefs.getString("theme", null)) // other settings untouched
    }

    @Test
    fun unreadableSavedValuesCountAsNone() {
        val store = UpdateStore(MemoryPrefs(mapOf("updateCheckedOn" to "2026-13-45", "updateVersion" to "x", "updateNoticeShown" to "")))
        assertNull(store.checkedOn)
        assertNull(store.newest)
        assertNull(store.noticeShown)
    }

    private fun v(text: String) = checkNotNull(AppVersion.parse(text))

    private fun list(vararg releases: String) = releases.joinToString(",", "[", "]")

    private fun asset(name: String, state: String = "uploaded") = """{"name":"$name","state":"$state","size":1}"""

    private fun release(
        version: String,
        tag: String = "v$version",
        page: String = "https://github.com/filbeq/FuelUp/releases/tag/v$version",
        assets: String = asset("mapping-$version.txt") + "," + asset("FuelUp-$version.apk"),
        more: String = "",
    ) = """{"tag_name":"$tag","html_url":"$page",$more"assets":[$assets]}"""

    private companion object {
        val INSTALLED = AppVersion(0, 4, 0)
    }
}
