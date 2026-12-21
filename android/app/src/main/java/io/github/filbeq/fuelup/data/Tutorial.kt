package io.github.filbeq.fuelup.data

import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * Where a user is with the first-run tutorial (issue #19). It counts as seen
 * only once finished or skipped: closed halfway, it shows again next time.
 */
enum class TutorialState {
    /** Never shown. */
    NONE,

    /** Shown, not finished yet (closed halfway, or still open). */
    STARTED,

    /** Finished or skipped: never again. */
    SEEN,
    ;

    companion object {
        /** Rebuilds a saved state; anything unknown counts as never shown. */
        fun decode(value: String?): TutorialState = entries.firstOrNull { it.name == value } ?: NONE
    }
}

object Tutorial {
    /**
     * Whether the app opens on the tutorial: a first run (no prices saved on the
     * phone, never shown) or one left halfway. Users who already have prices
     * (an update from a version without it) don't get it, and once seen it
     * doesn't come back, not even after a failed download ([hasCache] false
     * again): the first-run card then shows the download alone.
     */
    fun shouldShow(state: TutorialState, hasCache: Boolean): Boolean =
        state == TutorialState.STARTED || (state == TutorialState.NONE && !hasCache)
}

/** Saves the [TutorialState] in the app's settings file. */
class TutorialStore(private val prefs: SharedPreferences) {
    fun load(): TutorialState = TutorialState.decode(prefs.getString(KEY, null))

    fun save(state: TutorialState) {
        prefs.edit { putString(KEY, state.name) }
    }

    private companion object {
        const val KEY = "tutorial"
    }
}
