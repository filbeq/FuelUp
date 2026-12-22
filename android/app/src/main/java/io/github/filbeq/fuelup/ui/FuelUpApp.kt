package io.github.filbeq.fuelup.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import io.github.filbeq.fuelup.data.isDark
import io.github.filbeq.fuelup.map.CurrentMapProvider
import io.github.filbeq.fuelup.map.MapCamera
import io.github.filbeq.fuelup.map.sketchColors
import io.github.filbeq.fuelup.ui.about.AboutScreen
import io.github.filbeq.fuelup.ui.map.DataStatus
import io.github.filbeq.fuelup.ui.map.MapScreen
import io.github.filbeq.fuelup.ui.map.MapViewModel
import io.github.filbeq.fuelup.ui.map.NearMeViewModel
import io.github.filbeq.fuelup.ui.settings.SettingsScreen
import io.github.filbeq.fuelup.ui.settings.SettingsViewModel
import io.github.filbeq.fuelup.ui.tutorial.TutorialScreen
import io.github.filbeq.fuelup.ui.tutorial.TutorialViewModel
import io.github.filbeq.fuelup.ui.update.UpdateNotice
import io.github.filbeq.fuelup.ui.update.UpdateViewModel
import io.github.filbeq.fuelup.ui.update.openReleasePage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** The app's screens. The back stack is a list of these (Navigation 3). */
@Serializable
data object MapRoute : NavKey

@Serializable
data object SettingsRoute : NavKey

@Serializable
data object AboutRoute : NavKey

/** The tutorial opened again from Settings (issue #25). The first run's is an overlay instead. */
@Serializable
data object TutorialRoute : NavKey

/**
 * Top-level UI. Navigation 3 keeps the back stack (a saved list of screens,
 * starting with the map) and handles system Back between screens.
 *
 * The map screen lives here too, outside the navigation and underneath it:
 * other screens are drawn over it, so the map (and its loaded style, sheet and
 * "near me" list) stays alive and is back at once, without a ~1 s reload. The
 * map's own back-stack entry is an empty placeholder.
 *
 * On a first run the tutorial ([TutorialScreen]) covers all of it while the
 * prices download underneath.
 *
 * The map is not paused while covered: MapLibre draws only when something
 * changes, so an idle map behind Settings costs next to nothing, and pausing it
 * made it flash dark on the way back after the app had been in the background.
 */
@Composable
fun FuelUpApp(
    mapViewModel: MapViewModel = viewModel(factory = MapViewModel.Factory),
    settingsViewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory),
    nearMeViewModel: NearMeViewModel = viewModel(),
    tutorialViewModel: TutorialViewModel = viewModel(factory = TutorialViewModel.Factory),
    updateViewModel: UpdateViewModel = viewModel(factory = UpdateViewModel.Factory),
) {
    val mapState by mapViewModel.state.collectAsStateWithLifecycle()
    val settings by settingsViewModel.settings.collectAsStateWithLifecycle()
    val nearMe by nearMeViewModel.state.collectAsStateWithLifecycle()
    var camera by rememberSaveable(stateSaver = MapCamera.Saver) { mutableStateOf(MapCamera.Italy) }
    var selectedStationId by rememberSaveable { mutableStateOf<Int?>(null) }
    val backStack = rememberNavBackStack(MapRoute)
    val update by updateViewModel.state.collectAsStateWithLifecycle()
    // In front for a moment: the start is over, whatever the prices do. Only
    // then ask for a newer version (once a day) or show its notice.
    var settled by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        val job = lifecycleScope.launch {
            delay(UPDATE_CHECK_DELAY_MS)
            settled = true
            updateViewModel.checkIfDue()
        }
        onPauseOrDispose {
            job.cancel()
            settled = false
        }
    }
    // Once per fresh start (not after a rotation or a restored process): if the
    // location may already be used, open on the user's position. Never asks.
    val context = LocalContext.current
    var launchLocateDone by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (launchLocateDone) return@LaunchedEffect
        launchLocateDone = true
        val granted = listOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION).any {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
        if (granted) nearMeViewModel.locateOnLaunch()
    }
    // The first-run tutorial (issue #19), over everything while the prices download.
    var tutorialOpen by rememberSaveable { mutableStateOf(tutorialViewModel.showAtStart) }
    // Each "show stations near me" from the tutorial (first run or replay), for the map to act on once.
    var nearMeRequest by rememberSaveable { mutableIntStateOf(0) }
    // Another screen is on top: the map gives up Back and accessibility.
    val mapCovered = backStack.last() != MapRoute || tutorialOpen
    PortraitOnPhones(locked = tutorialOpen || TutorialRoute in backStack)

    val tutorial = @Composable { replay: Boolean, onDone: (nearMe: Boolean) -> Unit ->
        TutorialScreen(
            choice = mapState.choice,
            // Saved and used as if chosen on the map.
            onChoiceChange = mapViewModel::setChoice,
            mapColors = CurrentMapProvider.sketchColors(settings.mapStyle, darkTheme = isSystemInDarkTheme()),
            mapDark = settings.mapStyle.isDark(isSystemInDarkTheme()),
            onDone = onDone,
            replay = replay,
        )
    }

    Box {
        MapScreen(
            covered = mapCovered,
            state = mapState,
            onRetry = mapViewModel::retry,
            onChoiceChange = mapViewModel::setChoice,
            mapStyle = settings.mapStyle,
            camera = camera,
            onCameraChange = { camera = it },
            selectedStationId = selectedStationId,
            onStationClick = { selectedStationId = it },
            onDismissStation = { selectedStationId = null },
            onOpenSettings = { backStack.add(SettingsRoute) },
            onOpenAbout = { backStack.add(AboutRoute) },
            nearMe = nearMe,
            onOpenNearMe = {
                selectedStationId = null
                nearMeViewModel.open()
            },
            onLocate = nearMeViewModel::locate,
            onLocationDenied = nearMeViewModel::denied,
            onCloseNearMe = nearMeViewModel::close,
            onRadiusChange = nearMeViewModel::setRadius,
            onSortChange = nearMeViewModel::setSort,
            onToggleFavorite = mapViewModel::toggleFavorite,
            onRemoveFavorite = mapViewModel::removeFavorite,
            onReplaceFavorite = mapViewModel::replaceFavorite,
            nearMeRequest = nearMeRequest,
            updateNoticeDue = settled && update.noticeDue,
            onShowUpdateNotice = updateViewModel::showNotice,
        )
        NavDisplay(
            backStack = backStack,
            onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
            entryProvider = entryProvider {
                // Nothing to draw: the map is underneath.
                entry<MapRoute> { }
                entry<SettingsRoute> {
                    // As it was when Settings opened: the row doesn't push the switches down under a finger.
                    val newVersion = remember { update.available }
                    SettingsScreen(
                        newVersion = newVersion,
                        onOpenNewVersion = { newVersion?.let { openReleasePage(context, it) } },
                        settings = settings,
                        language = settingsViewModel.language(),
                        onThemeChange = settingsViewModel::setTheme,
                        onMapStyleChange = settingsViewModel::setMapStyle,
                        onLanguageChange = settingsViewModel::setLanguage,
                        dataUpdate = mapState.manualUpdate,
                        lastChecked = mapState.lastChecked,
                        currentPricesAt = mapState.snapshot?.meta?.pricesAt,
                        origin = mapState.snapshot?.origin,
                        showMimitNote = mapState.showMimitNote,
                        lastCheckFailed = mapState.status == DataStatus.Failed,
                        onUpdateNow = mapViewModel::updateNow,
                        onReplayTutorial = backStack::openTutorial,
                        onOpenAbout = { backStack.add(AboutRoute) },
                        onBack = { backStack.removeAt(backStack.lastIndex) },
                    )
                }
                entry<AboutRoute> {
                    AboutScreen(onBack = { backStack.removeAt(backStack.lastIndex) })
                }
                entry<TutorialRoute> {
                    // The saved "seen" isn't touched: this isn't the first run.
                    tutorial(true) { nearMe ->
                        if (nearMe) {
                            if (backStack.leaveTutorialForMap()) nearMeRequest++
                        } else {
                            backStack.closeTutorial()
                        }
                    }
                }
            },
        )
        // An overlay, not a back-stack entry: Back on its first page is then the
        // system's own (leave the app), predictive back included.
        if (tutorialOpen) {
            tutorial(false) { nearMe ->
                tutorialViewModel.finish()
                tutorialOpen = false
                // Location granted on its last page: the map opens near me, as with its button.
                if (nearMe) nearMeRequest++
            }
        }
    }
    val noticeVersion = update.available
    if (update.noticeOpen && noticeVersion != null) {
        UpdateNotice(
            version = noticeVersion,
            onDownload = {
                updateViewModel.closeNotice()
                openReleasePage(context, noticeVersion)
            },
            onNotNow = updateViewModel::closeNotice,
        )
    }
}

/** How long the app is in front before it looks for a newer version: past the start (stations drawn at ~2 s on the test phone). */
private const val UPDATE_CHECK_DELAY_MS = 3_000L

/**
 * Holds a phone in portrait while [locked] (the tutorial is open: its pages are
 * laid out for it). Large screens (smallest width >= 600 dp) keep both
 * orientations; Android ignores orientation locks there anyway from targetSdk 36.
 *
 * The lock belongs to the activity and outlives a recreation (a rotation, a
 * theme change), so each new activity sets what is right for the screen it
 * shows. Never "what it was before": after a recreation that is the lock
 * itself. The app asks for no orientation anywhere else, so not locked always
 * means unspecified.
 */
// Deliberate, phones only and only while the tutorial is open (owner's decision).
@SuppressLint("SourceLockedOrientationActivity")
@Composable
private fun PortraitOnPhones(locked: Boolean) {
    val activity = LocalActivity.current ?: return
    val phone = LocalConfiguration.current.smallestScreenWidthDp < 600
    val wanted = if (locked && phone) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    LaunchedEffect(activity, wanted) {
        if (activity.requestedOrientation != wanted) activity.requestedOrientation = wanted
    }
}
