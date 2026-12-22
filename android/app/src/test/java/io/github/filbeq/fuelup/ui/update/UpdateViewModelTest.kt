package io.github.filbeq.fuelup.ui.update

import io.github.filbeq.fuelup.PerfLog
import io.github.filbeq.fuelup.data.AppVersion
import io.github.filbeq.fuelup.data.MemoryPrefs
import io.github.filbeq.fuelup.data.ServerException
import io.github.filbeq.fuelup.data.UpdateStore
import java.io.IOException
import java.net.SocketTimeoutException
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Everything runs at once on the test's thread (`Unconfined`): a check is over when `checkIfDue` returns. */
class UpdateViewModelTest {
    private val prefs = MemoryPrefs()
    private var now = Instant.parse("2026-12-22T08:00:00Z")
    private var requests = 0
    private var answer: () -> String = { releases("0.5.0") }

    @Before
    fun setUp() {
        PerfLog.enabled = false
    }

    @After
    fun tearDown() {
        PerfLog.enabled = true
    }

    /** As after a fresh start of the app; what is saved stays. */
    private fun start(installed: String = "0.4.0", check: Boolean = true) = UpdateViewModel(
        store = UpdateStore(prefs),
        installed = AppVersion.parse(installed),
        fetchReleases = if (check) ({ requests++; answer() }) else null,
        clock = { now },
        ioDispatcher = Dispatchers.Unconfined,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
    )

    private fun nextDay() {
        now = now.plusSeconds(24 * 3600)
    }

    @Test
    fun findsANewerVersionAndAsksOnceADay() {
        val vm = start()
        assertEquals(UpdateState(), vm.state.value)
        vm.checkIfDue()
        assertEquals(UpdateState(available = V050, noticeDue = true), vm.state.value)
        vm.checkIfDue()
        start().checkIfDue()
        assertEquals(1, requests)
        nextDay()
        vm.checkIfDue()
        assertEquals(2, requests)
    }

    @Test
    fun nothingNewer() {
        answer = { releases("0.4.0", "0.3.1") }
        val vm = start()
        vm.checkIfDue()
        assertEquals(UpdateState(), vm.state.value)
        assertEquals(LocalDate.of(2026, 12, 22), UpdateStore(prefs).checkedOn)
    }

    /** GitHub answered, if only to refuse: enough for today. What was found before stays. */
    @Test
    fun anyAnswerCountsAsTodaysCheck() {
        start().checkIfDue()
        val answers = listOf<() -> String>(
            { throw ServerException(403) },
            { throw ServerException(429) },
            { throw ServerException(500) },
            { "<html>" },
            { """{"message":"API rate limit exceeded"}""" },
        )
        for (bad in answers) {
            nextDay()
            requests = 0
            answer = bad
            val vm = start()
            vm.checkIfDue()
            vm.checkIfDue()
            assertEquals(1, requests)
            assertEquals(V050, vm.state.value.available)
        }
    }

    @Test
    fun noAnswerIsTriedAgainTheSameDay() {
        for (failure in listOf(IOException("offline"), SocketTimeoutException())) {
            answer = { throw failure }
            val vm = start()
            vm.checkIfDue()
            assertEquals(UpdateState(), vm.state.value)
            assertNull(UpdateStore(prefs).checkedOn)
        }
        answer = { releases("0.5.0") }
        val vm = start()
        vm.checkIfDue()
        assertEquals(3, requests)
        assertEquals(V050, vm.state.value.available)
    }

    @Test
    fun noticeOncePerVersion() {
        val vm = start()
        vm.checkIfDue()
        vm.showNotice()
        assertEquals(UpdateState(available = V050, noticeOpen = true), vm.state.value)
        // The app killed with the notice open: not again, the row in Settings stays.
        assertEquals(UpdateState(available = V050), start().state.value)
        vm.closeNotice()
        assertEquals(UpdateState(available = V050), vm.state.value)
        vm.showNotice()
        assertFalse(vm.state.value.noticeOpen)
        // The next day's check finds the same version: no second notice.
        nextDay()
        vm.checkIfDue()
        assertEquals(UpdateState(available = V050), vm.state.value)
        // A newer one gets its own.
        nextDay()
        answer = { releases("0.10.0", "0.5.0") }
        vm.checkIfDue()
        assertEquals(UpdateState(available = AppVersion(0, 10, 0), noticeDue = true), vm.state.value)
    }

    @Test
    fun aNoticeNotShownYetIsStillDueAtTheNextStart() {
        start().checkIfDue()
        assertTrue(start().state.value.noticeDue)
        assertEquals(1, requests)
    }

    /** 0.5.0 noticed, 0.6.0 noticed then withdrawn: 0.5.0 is offered in Settings, without a second notice. */
    @Test
    fun aWithdrawnReleaseBringsNoOldNoticeBack() {
        val vm = start()
        vm.checkIfDue()
        vm.showNotice()
        vm.closeNotice()
        nextDay()
        answer = { releases("0.6.0", "0.5.0") }
        vm.checkIfDue()
        vm.showNotice()
        nextDay()
        answer = { releases("0.5.0") }
        vm.checkIfDue()
        assertEquals(V050, vm.state.value.available)
        assertFalse(vm.state.value.noticeDue)
        // Withdrawn too: nothing left to offer, also after a restart.
        nextDay()
        answer = { "[]" }
        vm.checkIfDue()
        assertEquals(UpdateState(), vm.state.value)
        assertEquals(UpdateState(), start().state.value)
    }

    @Test
    fun goneOnceUpdated() {
        start().checkIfDue()
        assertEquals(UpdateState(), start(installed = "0.5.0").state.value)
        assertEquals(UpdateState(), start(installed = "0.6.0").state.value)
    }

    @Test
    fun buildsWithoutTheCheckNeverAskNorShow() {
        start().checkIfDue() // found by a build with the check
        requests = 0
        nextDay()
        val vm = start(check = false)
        vm.checkIfDue()
        vm.showNotice()
        assertEquals(UpdateState(), vm.state.value)
        assertEquals(0, requests)
    }

    private fun releases(vararg versions: String) = versions.joinToString(",", "[", "]") {
        """{"tag_name":"v$it","html_url":"https://github.com/filbeq/FuelUp/releases/tag/v$it","draft":false,"prerelease":true,
            "assets":[{"name":"FuelUp-$it.apk","state":"uploaded"}]}"""
    }

    private companion object {
        val V050 = AppVersion(0, 5, 0)
    }
}
