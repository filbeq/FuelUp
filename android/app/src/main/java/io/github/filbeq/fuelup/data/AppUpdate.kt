package io.github.filbeq.fuelup.data

import android.content.SharedPreferences
import androidx.core.content.edit
import io.github.filbeq.fuelup.BuildConfig
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** An app version, "MAJOR.MINOR.PATCH" with numbers 0-99 (the rule of `versionCodeOf` in app/build.gradle.kts). */
data class AppVersion(val major: Int, val minor: Int, val patch: Int) : Comparable<AppVersion> {
    override fun compareTo(other: AppVersion): Int = compareValuesBy(this, other, { it.major }, { it.minor }, { it.patch })

    override fun toString(): String = "$major.$minor.$patch"

    companion object {
        private val FORMAT = Regex("""(0|[1-9]\d?)\.(0|[1-9]\d?)\.(0|[1-9]\d?)""")

        /** Null for anything else ("0.4", "0.4.0-beta", null…). */
        fun parse(text: String?): AppVersion? {
            val (major, minor, patch) = FORMAT.matchEntire(text ?: return null)?.destructured ?: return null
            return AppVersion(major.toInt(), minor.toInt(), patch.toInt())
        }
    }
}

/** Whether [candidate] is a newer version than [installed]; false if either isn't a version. */
fun isNewer(candidate: String?, installed: String?): Boolean {
    val new = AppVersion.parse(candidate) ?: return false
    val old = AppVersion.parse(installed) ?: return false
    return new > old
}

/** The app's releases on GitHub (issue #7). `BuildConfig.TEST_*` as in [DataSource]. */
object AppReleases {
    /**
     * The list, not `/releases/latest`: that one skips pre-releases, which all
     * 0.x versions are. Anonymous, 60 requests an hour per IP address; an ETag
     * wouldn't help (a 304 counts too without a login).
     */
    val API_URL = BuildConfig.TEST_RELEASES_URL.ifEmpty { "https://api.github.com/repos/filbeq/FuelUp/releases?per_page=10" }

    private const val PAGE = "https://github.com/filbeq/FuelUp/releases/tag/"

    /** The page of [version]'s release: always built here, never an address from the network. */
    fun pageUrl(version: AppVersion): String = "${PAGE}v$version"

    /**
     * The newest release in GitHub's answer that is newer than [installed] and
     * can be installed, or null. Pre-releases count. Ignored: drafts, tags other
     * than vX.Y.Z, releases without an uploaded APK or whose page isn't in this
     * repository. GitHub documents no order for the list, so the highest version wins.
     *
     * @throws SerializationException if [json] isn't a list of releases
     */
    fun newest(json: String, installed: AppVersion): AppVersion? =
        format.decodeFromString<List<Release>>(json).mapNotNull(::usableVersion).filter { it > installed }.maxOrNull()

    private fun usableVersion(release: Release): AppVersion? {
        if (release.draft || !release.tag.startsWith("v")) return null
        val version = AppVersion.parse(release.tag.removePrefix("v")) ?: return null
        val hasApk = release.assets.any { it.name.endsWith(".apk", ignoreCase = true) && it.state == "uploaded" }
        return version.takeIf { hasApk && release.page == pageUrl(it) }
    }

    // Null or missing fields take the defaults below: that release is then ignored, not the whole list.
    private val format = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    @Serializable
    private class Release(
        @SerialName("tag_name") val tag: String = "",
        @SerialName("html_url") val page: String = "",
        val draft: Boolean = false,
        val assets: List<Asset> = emptyList(),
    )

    @Serializable
    private class Asset(val name: String = "", val state: String = "")
}

object UpdatePolicy {
    /**
     * Whether to ask GitHub now: once per calendar day, in Italian time like the
     * prices. (Not every 24 hours: opening the app a little earlier each morning
     * would skip days.) A day ahead of [now], from a phone clock since
     * corrected, doesn't block the check.
     */
    fun isDue(checkedOn: LocalDate?, now: Instant): Boolean = checkedOn != today(now)

    fun today(now: Instant): LocalDate = now.atZone(RefreshPolicy.ITALY).toLocalDate()
}

/** What the app remembers about updates, in its settings file (not backed up). */
class UpdateStore(private val prefs: SharedPreferences) {
    /** The last day GitHub answered, whatever the answer. */
    var checkedOn: LocalDate?
        get() = prefs.getString(KEY_CHECKED_ON, null)?.let {
            try {
                LocalDate.parse(it)
            } catch (_: DateTimeException) {
                null
            }
        }
        set(value) = prefs.edit { putString(KEY_CHECKED_ON, value?.toString()) }

    /** The newest version found at the last good check; it may have been installed since. */
    var newest: AppVersion?
        get() = AppVersion.parse(prefs.getString(KEY_NEWEST, null))
        set(value) = prefs.edit { putString(KEY_NEWEST, value?.toString()) }

    /** The highest version a notice was shown for. */
    var noticeShown: AppVersion?
        get() = AppVersion.parse(prefs.getString(KEY_NOTICE_SHOWN, null))
        set(value) = prefs.edit { putString(KEY_NOTICE_SHOWN, value?.toString()) }

    private companion object {
        const val KEY_CHECKED_ON = "updateCheckedOn"
        const val KEY_NEWEST = "updateVersion"
        const val KEY_NOTICE_SHOWN = "updateNoticeShown"
    }
}
