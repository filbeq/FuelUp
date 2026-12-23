package io.github.filbeq.fuelup.data

import android.content.SharedPreferences
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Preferences whose first save is slow: it waits for the second to be done, for
 * half a second at most. Two saves running at once then end with the first one's
 * values; one after the other, with the second's (issue #38).
 */
internal class SlowFirstSave(private val prefs: MemoryPrefs = MemoryPrefs()) : SharedPreferences by prefs {
    private val saves = AtomicInteger()
    private val firstStarted = CountDownLatch(1)
    private val secondDone = CountDownLatch(1)
    private val bothDone = CountDownLatch(2)

    override fun edit(): SharedPreferences.Editor {
        val first = saves.incrementAndGet() == 1
        if (first) {
            firstStarted.countDown()
            secondDone.await(500, TimeUnit.MILLISECONDS)
        }
        val editor = prefs.edit()
        return object : SharedPreferences.Editor by editor {
            override fun putString(key: String?, value: String?) = apply { editor.putString(key, value) }

            override fun apply() {
                editor.apply()
                if (!first) secondDone.countDown()
                bothDone.countDown()
            }
        }
    }

    /** To be called between the two choices, so the first save is really the first. */
    fun awaitFirst() = check(firstStarted.await(5, TimeUnit.SECONDS)) { "no save" }

    fun awaitBoth() = check(bothDone.await(5, TimeUnit.SECONDS)) { "two saves expected" }
}
