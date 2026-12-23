package io.github.filbeq.fuelup.ui.map

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBarValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import io.github.filbeq.fuelup.PerfLog
import io.github.filbeq.fuelup.R
import io.github.filbeq.fuelup.data.FavoriteStation
import io.github.filbeq.fuelup.data.FuelChoice
import io.github.filbeq.fuelup.data.MapArea
import io.github.filbeq.fuelup.data.MapStyleMode
import io.github.filbeq.fuelup.data.Municipality
import io.github.filbeq.fuelup.data.Nearby
import io.github.filbeq.fuelup.data.NearbySort
import io.github.filbeq.fuelup.data.PlaceNames
import io.github.filbeq.fuelup.data.SearchResults
import io.github.filbeq.fuelup.data.isDark
import io.github.filbeq.fuelup.map.AreaInsets
import io.github.filbeq.fuelup.map.CameraCommand
import io.github.filbeq.fuelup.map.CameraMove
import io.github.filbeq.fuelup.map.CurrentMapProvider
import io.github.filbeq.fuelup.map.LabelLanguage
import io.github.filbeq.fuelup.map.MapCamera
import io.github.filbeq.fuelup.map.MapLabels
import io.github.filbeq.fuelup.map.MapLibreMap
import io.github.filbeq.fuelup.map.MapViewport
import io.github.filbeq.fuelup.map.StationColors
import io.github.filbeq.fuelup.map.loadColor
import io.github.filbeq.fuelup.map.styleUrl
import io.github.filbeq.fuelup.ui.isTallWindow
import io.github.filbeq.fuelup.ui.isWideWindow
import io.github.filbeq.fuelup.ui.station.StationDetails
import io.github.filbeq.fuelup.ui.station.StationSheetBody
import io.github.filbeq.fuelup.ui.station.StationSheetHeader
import io.github.filbeq.fuelup.ui.station.stationDetails
import io.github.filbeq.fuelup.ui.theme.ClusterColorDark
import io.github.filbeq.fuelup.ui.theme.ClusterColorLight
import io.github.filbeq.fuelup.ui.theme.FavoriteOutlineDark
import io.github.filbeq.fuelup.ui.theme.FavoriteOutlineLight
import io.github.filbeq.fuelup.ui.theme.LOCATION_FILL_DARK
import io.github.filbeq.fuelup.ui.theme.LOCATION_FILL_LIGHT
import io.github.filbeq.fuelup.ui.theme.LocationColorDark
import io.github.filbeq.fuelup.ui.theme.LocationColorLight
import io.github.filbeq.fuelup.ui.theme.LocationDotColor
import io.github.filbeq.fuelup.ui.theme.LocationDotRing
import io.github.filbeq.fuelup.ui.update.mayShowUpdateNotice
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The map with the station details and the "near me" list beside it: in a
 * non-modal bottom sheet on narrow windows (portrait phones), in a side panel
 * on wide ones ([isWideWindow]: landscape phones, tablets). The map stays
 * interactive; tapping another station switches the details to it.
 * Sheet states: hidden (nothing selected), collapsed (header), expanded (all).
 * The side panel always shows it all.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(
    /** Another screen is on top: Back and accessibility belong to it. */
    covered: Boolean,
    state: MapUiState,
    onRetry: () -> Unit,
    onChoiceChange: (FuelChoice) -> Unit,
    mapStyle: MapStyleMode,
    camera: MapCamera,
    onCameraChange: (MapCamera) -> Unit,
    selectedStationId: Int?,
    onStationClick: (Int) -> Unit,
    onDismissStation: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit,
    nearMe: NearMeState,
    /** "My location" tapped (before any permission question). */
    onOpenNearMe: () -> Unit,
    /** Permission granted: find the position. */
    onLocate: () -> Unit,
    /** Permission refused; true if the system won't ask again. */
    onLocationDenied: (Boolean) -> Unit,
    onCloseNearMe: () -> Unit,
    onRadiusChange: (Int) -> Unit,
    onSortChange: (NearbySort) -> Unit,
    onToggleFavorite: (Int) -> Unit,
    onRemoveFavorite: (Int) -> Unit,
    onReplaceFavorite: (FavoriteStation, Int) -> Unit,
    /**
     * Raised by one for each "use my location" from outside the map (the
     * tutorial, replayed or on a first run): opens near me exactly as the
     * my-location button does. A counter, so a rotation doesn't repeat it.
     */
    nearMeRequest: Int = 0,
    /** A notice about a new version waits for a quiet moment on the map; then [onShowUpdateNotice]. */
    updateNoticeDue: Boolean = false,
    onShowUpdateNotice: () -> Unit = {},
) {
    val provider = CurrentMapProvider
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    // Side panel instead of the bottom sheet. Switching means a rotation or a
    // window resize, which rebuilds the screen: saved state carries over.
    val wide = isWideWindow()
    val currentOnDismiss by rememberUpdatedState(onDismissStation)
    val currentOnCloseNearMe by rememberUpdatedState(onCloseNearMe)

    // Location permission, asked only when "my location" is tapped. Approximate
    // and precise together: on Android 12+ the user picks, approximate is enough.
    val context = LocalContext.current
    val activity = LocalActivity.current
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.any { it }) {
            onLocate()
        } else {
            val willAskAgain = activity != null &&
                ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.ACCESS_COARSE_LOCATION)
            onLocationDenied(!willAskAgain)
        }
    }
    // Whether a camera move asked for earlier may still happen: not once the user has moved the map.
    val autoCamera = rememberSaveable(saver = AutoCamera.Saver) { AutoCamera() }
    val requestLocation = {
        autoCamera.askCircle()
        val granted = LOCATION_PERMISSIONS.any {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
        if (granted) onLocate() else permissionLauncher.launch(LOCATION_PERMISSIONS)
    }

    val details = remember(state.snapshot, selectedStationId) {
        selectedStationId?.let { id -> state.snapshot?.stationDetails(id) }
    }
    // Keep showing the last station while the sheet slides away.
    var shownDetails by remember { mutableStateOf<StationDetails?>(null) }
    if (details != null) shownDetails = details
    // Where the station's details are scrolled to; back at the top for another station.
    val stationScroll = rememberSaveable(shownDetails?.id, saver = ScrollState.Saver) { ScrollState(0) }

    // The area list: the stations in a part of the map (after a municipality
    // search, or "Search this area"). Exclusive with "near me". Saved: which part
    // of the map it lists (its corners) and the municipality it was opened for.
    var areaOpen by rememberSaveable { mutableStateOf(false) }
    var listedAreaCorners by rememberSaveable { mutableStateOf<DoubleArray?>(null) }
    val listedArea = remember(listedAreaCorners) { listedAreaCorners?.let(MapArea::fromArray) }
    var areaTown by rememberSaveable { mutableStateOf<String?>(null) }
    var areaProvince by rememberSaveable { mutableStateOf<String?>(null) }
    // The user moved the map since the list was made: "Search this area" shows.
    var areaMoved by rememberSaveable { mutableStateOf(false) }
    // Asks the map for the ground in its free part.
    val viewport = remember { MapViewport() }
    // A municipality from the search, waiting for the camera to frame it.
    var pendingTown by remember { mutableStateOf<Pair<Long, Municipality>?>(null) }

    // At start-up the prices saved on the phone are still being read (~1 s).
    val readingCache = state.snapshot == null && state.status == DataStatus.ReadingCache
    // Opened by the app at launch: shown with its list, so the sheet opens and the map moves once (issue #26).
    val nearMeShown = nearMe.open && !(nearMe.openedAtLaunch && readingCache)
    // The sheet shows the selected station, else the "near me" or area list; with none, it hides.
    val sheetWanted = selectedStationId != null || nearMeShown || areaOpen
    // Which one it shows, kept while it slides away (else closing "near
    // me" after visiting a station would show that station on the way out).
    var shownContent by remember { mutableStateOf(SheetContent.None) }
    if (sheetWanted) {
        shownContent = when {
            selectedStationId != null -> SheetContent.Station
            areaOpen -> SheetContent.Area
            else -> SheetContent.NearMe
        }
    }
    val listShown = selectedStationId == null && state.snapshot != null &&
        (areaOpen || (nearMe.open && nearMe.status == NearMeStatus.Located))
    // An empty-map tap lowers the list to its header ("minimised"); the title,
    // a drag up or the my-location button bring it back. Kept across a station visit.
    var nearbyMinimised by rememberSaveable { mutableStateOf(false) }
    // Near me is opening (the app's launch, the my-location button) and where its
    // list stops, two stations or the header, isn't decided yet (issue #48). Once
    // per opening, as soon as the list is measured; saved, so a rotation or
    // anything later never decides again. Until then the sheet and the map wait.
    var launchStopDecided by rememberSaveable { mutableStateOf(false) }
    var buttonStopPending by rememberSaveable { mutableStateOf(false) }
    val stopPending = buttonStopPending || (nearMe.openedAtLaunch && !launchStopDecided)
    val decidingStop = stopPending && listShown && !areaOpen && !wide
    val nearbyListState = rememberLazyListState()
    // The sheet is expanded, or the side panel shows more than a collapsed sheet
    // would (it's scrolled): a rotation to the other layout keeps that.
    var sheetExpanded by rememberSaveable { mutableStateOf(false) }

    // Only the narrow layout has a sheet. It starts as saved here (hidden,
    // collapsed or expanded), whichever layout was on screen before a rotation.
    val sheetState = if (wide) {
        null
    } else {
        remember {
            MapSheetState(
                when {
                    !sheetWanted -> SheetStop.Hidden
                    sheetExpanded -> SheetStop.Expanded
                    listShown && nearbyMinimised -> SheetStop.Header
                    else -> SheetStop.Collapsed
                },
            )
        }
    }
    val currentDecidingStop by rememberUpdatedState(decidingStop)
    // The selection too: a station tapped while the user's drag closes the sheet opens it again.
    LaunchedEffect(sheetWanted, selectedStationId, sheetState) {
        if (!sheetWanted) sheetExpanded = false
        if (sheetState == null) return@LaunchedEffect
        if (sheetWanted) {
            if (sheetState.target == SheetStop.Hidden) {
                // Opens once, to the right stop. Not a key: a sheet already on its way isn't interrupted.
                snapshotFlow { currentDecidingStop }.first { !it }
                sheetState.moveTo(if (listShown && nearbyMinimised) SheetStop.Header else SheetStop.Collapsed)
            }
        } else if (sheetState.target != SheetStop.Hidden) {
            sheetState.moveTo(SheetStop.Hidden)
        }
    }
    LaunchedEffect(sheetState) {
        if (sheetState == null) return@LaunchedEffect
        var previous = sheetState.settled
        snapshotFlow { sheetState.settled }.collect { value ->
            // Dragged all the way up: the list is back in full.
            if (value == SheetStop.Expanded) nearbyMinimised = false
            // Back to the collapsed sheet: show the first rows again.
            if ((value == SheetStop.Collapsed || value == SheetStop.Header) && previous == SheetStop.Expanded) nearbyListState.scrollToItem(0)
            sheetExpanded = value == SheetStop.Expanded
            previous = value
        }
    }
    // Dragging the sheet away deselects the station and closes "near me".
    val onSheetClosed = {
        currentOnDismiss()
        autoCamera.dropWaitingCircle()
        currentOnCloseNearMe()
        areaOpen = false
        areaMoved = false
        nearbyMinimised = false
    }
    // Side panel: scrolling its contents counts as expanding the sheet;
    // a minimised list as a collapsed one.
    LaunchedEffect(wide, selectedStationId != null, stationScroll) {
        if (!wide) return@LaunchedEffect
        val station = selectedStationId != null
        snapshotFlow {
            val scrolled = if (station) {
                stationScroll.value > 0
            } else {
                nearbyListState.firstVisibleItemIndex > 0 || nearbyListState.firstVisibleItemScrollOffset > 0
            }
            scrolled to (!station && nearbyMinimised)
        }.collect { (scrolled, minimised) -> sheetExpanded = !minimised && (scrolled || sheetExpanded) }
    }
    // The station is gone from newly downloaded data: close the sheet.
    LaunchedEffect(details, state.snapshot) {
        if (selectedStationId != null && state.snapshot != null && details == null) currentOnDismiss()
    }

    // Another station, or back to the list: like the sheet, which shows it collapsed.
    // The last known spot of a favourite missing from the data, shown from the
    // search as a hollow dot (like a station without a marker); null = none.
    var missingSpot by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    // The my-location button: near me open with a fresh position, the circle framed (#17 rules).
    val openNearMe = {
        // Two stations or the header: once the list is measured. A list on its header isn't raised first.
        buttonStopPending = true
        if (wide) nearbyMinimised = false
        missingSpot = null
        areaOpen = false
        areaMoved = false
        onOpenNearMe()
        requestLocation()
        // A sheet left expanded (or on its way out): the list opens collapsed, with its circle in view.
        sheetExpanded = false
        if (sheetState != null && sheetState.target != sheetState.settled || sheetState?.settled == SheetStop.Expanded) {
            scope.launch { sheetState.moveTo(SheetStop.Collapsed) }
        }
    }
    // The same from the tutorial; the requests already handled are saved, so a
    // rotation or a restored process doesn't run one again.
    var nearMeHandled by rememberSaveable { mutableIntStateOf(nearMeRequest) }
    LaunchedEffect(nearMeRequest) {
        if (nearMeRequest > nearMeHandled) {
            nearMeHandled = nearMeRequest
            openNearMe()
        }
    }
    val selectStation = { id: Int ->
        missingSpot = null
        onStationClick(id)
        if (wide) sheetExpanded = false
    }
    val leaveStation = {
        onDismissStation()
        if (wide) sheetExpanded = false
    }
    // The panel's close button, and Back once the sheet is collapsed:
    // a station opened from "near me" goes back to the list, else close.
    val closePanel = {
        if (selectedStationId != null) {
            leaveStation()
        } else {
            if (areaOpen) {
                areaOpen = false
                areaMoved = false
            } else {
                autoCamera.dropWaitingCircle()
                onCloseNearMe()
            }
            nearbyMinimised = false
        }
    }
    // Back: expanded → collapsed → closed; a station opened from "near me" goes back to it.
    BackHandler(enabled = sheetWanted && !covered) {
        scope.launch {
            if (sheetState?.settled == SheetStop.Expanded) sheetState.moveTo(SheetStop.Collapsed) else closePanel()
        }
    }
    // Minimised or brought back other than by hand (a map tap, the title, the my-location button).
    LaunchedEffect(nearbyMinimised, sheetState) {
        if (sheetState == null || !listShown || sheetState.target == SheetStop.Hidden) return@LaunchedEffect
        if (nearbyMinimised) {
            if (sheetState.target != SheetStop.Header) sheetState.moveTo(SheetStop.Header)
        } else if (sheetState.target == SheetStop.Header) {
            sheetState.moveTo(SheetStop.Collapsed)
        }
    }
    // An empty spot on the map: leave the station (back to what was there before),
    // else lower the "near me" list.
    val onMapTapEmpty = {
        missingSpot = null
        when {
            selectedStationId != null -> leaveStation()
            listShown -> nearbyMinimised = true
        }
    }

    // Collapsed height = drag handle + header (+ gesture/navigation bar), measured.
    val handleHeightPx = sheetState?.handlePx ?: 0
    var headerHeightPx by remember { mutableIntStateOf(0) }
    // The "near me" list's header (the minimised sheet) and its collapsed height (header + first rows).
    var nearbyHeaderPx by remember { mutableIntStateOf(0) }
    var nearbyCollapsedPx by remember { mutableIntStateOf(0) }
    val navBarPx = WindowInsets.navigationBars.getBottom(density)
    // While the list's stop is being decided the sheet stays as it was: the heights may be an earlier list's.
    val heldCollapsedPx = remember { intArrayOf(0) }
    val collapsedPx = if (decidingStop) heldCollapsedPx[0] else handleHeightPx + (if (listShown) nearbyCollapsedPx else headerHeightPx) + navBarPx
    SideEffect { heldCollapsedPx[0] = collapsedPx }

    // The fuel choice panel (fuel, self/served, legend); kept open across rotation.
    var fuelPanelOpen by rememberSaveable { mutableStateOf(false) }
    if (fuelPanelOpen && !covered) {
        FuelChoiceSheet(choice = state.choice, onChoiceChange = onChoiceChange, onDismiss = { fuelPanelOpen = false })
    }

    // Search: the text survives rotation; open = keyboard and results over the map.
    val searchBarState = rememberSearchBarState()
    val searchText = rememberTextFieldState()
    val searchOpen = searchBarState.targetValue == SearchBarValue.Expanded
    // Results in a dropdown under the bar only where several fit above the
    // keyboard (tablets); landscape phones get the full-screen search, like portrait.
    val searchDocked = wide && isTallWindow()
    val showNotice = updateNoticeDue &&
        mayShowUpdateNotice(state, nearMe, covered, searchOpen, fuelPanelOpen, stationSelected = selectedStationId != null)
    LaunchedEffect(showNotice) {
        if (!showNotice) return@LaunchedEffect
        // Not on the heels of what just closed; and near me, asked for by the tutorial, has opened by then.
        delay(NOTICE_QUIET_MS)
        onShowUpdateNotice()
    }
    // Latest results, with the text they are for. Recomputed off the main thread on
    // every keystroke (the previous search is dropped), and when the fuel or data change.
    var searchResults by remember { mutableStateOf<Pair<String, SearchResults>?>(null) }
    // Nearest first: from the user when the position is known, else from the map centre.
    val currentCamera by rememberUpdatedState(camera)
    LaunchedEffect(state.search, state.ranking, nearMe.position) {
        val search = state.search ?: return@LaunchedEffect
        val position = nearMe.position
        snapshotFlow { searchText.text.toString() }.collectLatest { query ->
            val refLat = position?.lat ?: currentCamera.latitude
            val refLon = position?.lon ?: currentCamera.longitude
            val results = withContext(Dispatchers.Default) {
                PerfLog.time("search '$query'") { search.search(query, state.ranking, refLat, refLon) }
            }
            searchResults = query to results
        }
    }
    var mapHeightPx by remember { mutableIntStateOf(0) }
    var mapWidthPx by remember { mutableIntStateOf(0) }
    // How much of the map the sheet covers right now; changes on every frame of a move.
    val sheetCoverPx = { (mapHeightPx - (sheetState?.top ?: Float.NaN)).let { if (it.isNaN()) 0f else it.coerceAtLeast(0f) } }
    // Where the side panel ends (window x, 0 when closed) and the map starts.
    var panelRightPx by remember { mutableFloatStateOf(0f) }
    var mapLeftPx by remember { mutableFloatStateOf(0f) }
    // Height of the controls over the top of the map (fuel chips, status card).
    var topControlsPx by remember { mutableIntStateOf(0) }
    // The system bars and camera cutout beside the map (landscape).
    val layoutDirection = LocalLayoutDirection.current
    val safeLeftPx = WindowInsets.safeDrawing.getLeft(density, layoutDirection)
    val safeRightPx = WindowInsets.safeDrawing.getRight(density, layoutDirection)
    // The part of the map the open side panel covers, from its left edge: fixed,
    // for camera moves (the measured edge moves while the panel slides in).
    val panelCoverPx = if (wide) safeLeftPx + with(density) { (SIDE_PANEL_WIDTH + SIDE_PANEL_MARGIN * 2).roundToPx() } else 0
    // The same, as drawn right now, for the controls over the map.
    val panelShownPx = (panelRightPx - mapLeftPx).coerceAtLeast(0f).roundToInt()
    // Height of the search bar's row; on wide windows the side panel starts below it.
    var searchRowPx by remember { mutableIntStateOf(0) }
    val safeTopPx = WindowInsets.safeDrawing.getTop(density)

    // The map runs under the status bar: its icons follow the map's darkness
    // (dark icons on the light map), and the app theme while another screen is on top.
    val appDark = isSystemInDarkTheme()
    val mapIsDark = mapStyle.isDark(darkTheme = appDark)
    val view = LocalView.current
    // The full-screen search covers the map like another screen.
    val mapHidden = covered || (searchOpen && !searchDocked)
    LaunchedEffect(activity, mapHidden, mapIsDark, appDark) {
        val window = activity?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !(if (mapHidden) appDark else mapIsDark)
    }

    // The "near me" list: recomputed when the position, radius, order, fuel or data change (~ms).
    val nearby = remember(nearMe.position, nearMe.settings, nearMe.radiusKm, state.ranking, state.snapshot) {
        val position = nearMe.position
        val snapshot = state.snapshot
        if (position == null || snapshot == null) {
            emptyList()
        } else {
            Nearby.find(snapshot.stations.stations, state.ranking, position.lat, position.lon, nearMe.radiusKm, nearMe.settings.sort)
        }
    }

    // The area list: recomputed when the area, position, order, fuel or data change.
    // Distances from the user when known, else from the middle of the area.
    val areaStations = remember(listedArea, nearMe.position, nearMe.settings.sort, state.ranking, state.snapshot) {
        val area = listedArea
        val snapshot = state.snapshot
        if (area == null || snapshot == null || area.tooLarge) {
            emptyList()
        } else {
            val position = nearMe.position
            Nearby.inArea(
                snapshot.stations.stations,
                state.ranking,
                area,
                position?.lat ?: area.centreLat,
                position?.lon ?: area.centreLon,
                nearMe.settings.sort,
            )
        }
    }

    // What re-orders the list: a choice of the user (fuel, order, radius, area) shows
    // its first rows; anything else (new prices, a fresher position) only if the
    // first row was in view (issue #29). The rows are keyed by station, so by
    // itself the list keeps its first visible station in view, wherever that goes.
    // Saved, so a rotation or a restored app keeps the scroll. The fuel is that of
    // the rows, not the one just picked: null until there are prices.
    val listChoices = state.prices?.choice?.let { fuel ->
        "${nearMe.settings.sort} $fuel ${if (areaOpen) listedAreaCorners?.contentToString() else nearMe.radiusKm}"
    }
    var listedChoices by rememberSaveable { mutableStateOf<String?>(null) }
    // Not a LaunchedEffect: that would run after the new rows had been drawn once in the old place.
    DisposableEffect(listChoices, if (areaOpen) areaStations else nearby) {
        val atTop = nearbyListState.firstVisibleItemIndex == 0 && nearbyListState.firstVisibleItemScrollOffset == 0
        if (listGoesToTop(listedChoices, listChoices, atTop)) nearbyListState.requestScrollToItem(0)
        if (listChoices != null) listedChoices = listChoices
        onDispose { }
    }

    // The list now to be shown, and the last one laid out: until they are the same,
    // the measured heights belong to an earlier list (issue #26).
    val nearbyId = remember(nearby, nearMe.radiusKm, nearMe.fixCount) { Any() }
    var laidOutId by remember { mutableStateOf<Any?>(null) }

    // A new position or radius: fit the search circle in the free part of the map.
    var cameraCommand by remember { mutableStateOf<CameraCommand?>(null) }
    val radiusKm = nearMe.radiusKm
    // Opened by the app at launch, but the user opened an area list before the
    // position came: that stays (the position is kept, for the distances).
    LaunchedEffect(nearMe.openedAtLaunch) {
        if (nearMe.openedAtLaunch && areaOpen) onCloseNearMe()
    }
    // The map's rotation and tilt, updated on every camera frame; the compass shows while either isn't zero.
    var bearing by remember { mutableFloatStateOf(0f) }
    var tilt by remember { mutableFloatStateOf(0f) }
    val mapTurned by remember { derivedStateOf { minOf(bearing, 360f - bearing) > TURNED_DEGREES || tilt > TURNED_DEGREES } }
    // Height of the credits line, margins included; more with large text or on narrow phones.
    var creditsPx by remember { mutableIntStateOf(0) }
    // Where the credits and buttons over the map are (read when needed: the measured sizes change).
    val overlays = {
        MapOverlays(
            density = density,
            mapHeight = mapHeightPx,
            top = topControlsPx,
            left = if (wide) panelCoverPx else safeLeftPx,
            right = safeRightPx,
            navBar = navBarPx,
            credits = creditsPx,
            wide = wide,
        )
    }
    val space = circleSpace(
        located = nearMe.status == NearMeStatus.Located,
        readingCache = readingCache,
        hasPrices = state.snapshot != null,
        wide = wide,
        listMeasured = laidOutId === nearbyId && !decidingStop,
    )
    // The list is measured (always before the circle is framed): two stations, or the header if they leave the circle too little room.
    val decideStop = {
        nearbyMinimised = overlays().opensOnHeader(
            mapWidth = mapWidthPx,
            header = handleHeightPx + nearbyHeaderPx + navBarPx,
            two = handleHeightPx + nearbyCollapsedPx + navBarPx,
            compass = mapTurned,
        )
        launchStopDecided = true
        buttonStopPending = false
    }
    // Turning to the search while the circle waits: it isn't framed later either.
    LaunchedEffect(searchOpen) {
        if (searchOpen) autoCamera.dropWaitingCircle()
    }
    LaunchedEffect(nearMe.fixCount, radiusKm, space, wide) {
        val position = nearMe.position ?: return@LaunchedEffect
        if (!nearMe.open || areaOpen) return@LaunchedEffect
        // The top controls may have changed too (the first-run card goes when the prices come): measured by the next frame.
        withFrameNanos { }
        // Measured in the first frame, like the controls; the circle is framed only once, so be sure.
        snapshotFlow { creditsPx }.first { it > 0 }
        when (autoCamera.circleMove(nearMe.fixCount, radiusKm, space)) {
            CircleMove.NONE -> return@LaunchedEffect
            CircleMove.LEAVE -> {
                // The map isn't on the listed circle: offer the stations in view.
                areaMoved = true
                return@LaunchedEffect
            }
            CircleMove.FIT -> Unit
        }
        val sheetPx = when {
            wide -> 0
            space == CircleSpace.ESTIMATE -> (mapHeightPx * SHEET_SHARE).roundToInt()
            else -> handleHeightPx + (if (nearbyMinimised) nearbyHeaderPx else nearbyCollapsedPx) + navBarPx
        }
        cameraCommand = CameraCommand(
            id = (cameraCommand?.id ?: 0) + 1,
            move = CameraMove.FitCircle(
                position.lat,
                position.lon,
                radiusKm.toDouble(),
                insets = overlays().circleInsets(sheetPx),
                buttons = overlays().cornerButtons(sheetPx, compass = mapTurned),
                marginDp = CIRCLE_MARGIN_DP,
            ),
        )
    }

    // Waits until the sheet has finished moving (after a selection opened, lowered
    // or closed it), so the free part of the map is known.
    suspend fun awaitSheetSettled() {
        val sheet = sheetState ?: return
        // The selection reaches the sheet's own effect a frame or two later.
        repeat(2) { withFrameNanos { } }
        withTimeoutOrNull(SHEET_SETTLE_TIMEOUT_MS) { snapshotFlow { sheet.settled == sheet.target && !sheet.animating }.first { it } }
        withFrameNanos { }
    }
    val freeBottomPx = { sheetCoverPx().roundToInt() }
    // What a collapsed list covers at the bottom of the map (measured, else estimated):
    // the area list lists the map above it, so its first rows never hide a listed station.
    val listBottomPx = {
        when {
            wide -> 0
            nearbyCollapsedPx > 0 -> handleHeightPx + nearbyCollapsedPx + navBarPx
            else -> (mapHeightPx * SHEET_SHARE).roundToInt()
        }
    }
    // The ground in the free part of the map (above a collapsed list, beside the
    // side panel) as the screen is laid out now: never kept for later (issue #20).
    val areaNow = { viewport.freeArea(AreaInsets(left = panelCoverPx, top = topControlsPx, right = 0, bottom = listBottomPx())) }
    val moveCamera = { move: CameraMove -> cameraCommand = CameraCommand(id = (cameraCommand?.id ?: 0) + 1, move = move) }

    // Issue #16: the selected station kept in view across a rotation. The map
    // tells whether it's in the free part (beside the side panel, between the top
    // controls and a collapsed sheet: an expanded sheet isn't a move of the map).
    // Saved, so the screen rebuilt after a rotation knows how it was before.
    val stationInsets = AreaInsets(
        left = if (wide) panelCoverPx else safeLeftPx,
        top = topControlsPx,
        right = safeRightPx,
        bottom = if (wide) navBarPx else handleHeightPx + headerHeightPx + navBarPx,
    )
    val stationInsetsMeasured = mapHeightPx > 0 && topControlsPx > 0 && (wide || (handleHeightPx > 0 && headerHeightPx > 0))
    var selectedVisible by rememberSaveable { mutableStateOf(false) }
    // As it was before this screen was built: the new map checks again at once, for its own layout.
    val selectedVisibleBefore = remember { selectedVisible }
    // Once per screen built (a rotation, a theme or language change, a restored
    // app): a station that was in view is brought back into view, with the
    // smallest pan. Not a user action, so it cancels no camera move asked for; a
    // user action since cancels it. Open for a short while, and done again
    // whenever the free area changes in that time: the new layout settles over a
    // few frames (the window insets arrive after the first one).
    var keepRequest by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(Unit) {
        if (selectedStationId == null || !selectedVisibleBefore) return@LaunchedEffect
        keepRequest = autoCamera.mark()
        delay(KEEP_IN_VIEW_WINDOW_MS)
        keepRequest = null
    }
    LaunchedEffect(keepRequest, stationInsets, stationInsetsMeasured, details) {
        val request = keepRequest ?: return@LaunchedEffect
        val station = details ?: return@LaunchedEffect
        if (!stationInsetsMeasured) return@LaunchedEffect
        awaitSheetSettled()
        if (!autoCamera.stillWanted(request)) {
            keepRequest = null
            return@LaunchedEffect
        }
        // Brought in above the credits line and the my-location button too. (They
        // don't count for "in view" before: the credits are see-through and the
        // button is small, so a station beside them is still seen.)
        val bottomRowPx = with(density) { BOTTOM_ROW.roundToPx() }
        moveCamera(CameraMove.BringIntoView(station.lat, station.lon, stationInsets.copy(bottom = stationInsets.bottom + bottomRowPx)))
    }

    // A station from the "near me" list or the search: selected as by a tap,
    // then shown in the free part of the map, zoomed in enough to show it alone
    // (unless the user moves the map while the sheet settles, as below).
    val openStation = { lat: Double, lon: Double, id: Int ->
        selectStation(id)
        val request = autoCamera.ask()
        scope.launch {
            // From the expanded sheet: show the station collapsed (its chosen-fuel price).
            if (sheetState?.settled == SheetStop.Expanded) sheetState.moveTo(SheetStop.Collapsed)
            awaitSheetSettled()
            if (!autoCamera.stillWanted(request)) return@launch
            moveCamera(CameraMove.Show(lat, lon, minZoom = STATION_ZOOM, topPx = topControlsPx, bottomPx = freeBottomPx(), leftPx = panelCoverPx))
        }
    }
    // A favourite missing from the data: its last known spot, nothing selected.
    val showSpot = { lat: Double, lon: Double ->
        onMapTapEmpty()
        missingSpot = lat to lon
        val request = autoCamera.ask()
        scope.launch {
            awaitSheetSettled()
            if (!autoCamera.stillWanted(request)) return@launch
            moveCamera(CameraMove.Show(lat, lon, minZoom = STATION_ZOOM, topPx = topControlsPx, bottomPx = freeBottomPx(), leftPx = if (nearMe.open || areaOpen) panelCoverPx else 0))
        }
    }
    // The area list for [area] (from a municipality search when [town] is given):
    // replaces "near me", first rows in view.
    val showArea = { area: MapArea, town: Municipality? ->
        autoCamera.dropWaitingCircle()
        if (nearMe.open) onCloseNearMe()
        missingSpot = null
        listedAreaCorners = area.toArray()
        areaTown = town?.name
        areaProvince = town?.province
        areaOpen = true
        areaMoved = false
        nearbyMinimised = false
        scope.launch { nearbyListState.scrollToItem(0) }
        // The new list's height, which the area stops above, is known only once
        // it's laid out: read the area again then, unless the user has acted
        // since. Once only, as that height depends on the number of rows.
        if (!wide) {
            val request = autoCamera.mark()
            scope.launch {
                awaitSheetSettled()
                if (areaOpen && autoCamera.stillWanted(request)) areaNow()?.let { listedAreaCorners = it.toArray() }
            }
        }
    }
    // Every time the camera stops: a municipality just framed gets its list;
    // a list that said "zoom in" fills in once the area is small enough.
    val onCameraStopped = {
        if (areaOpen && listedArea?.tooLarge == true) areaNow()?.takeIf { !it.tooLarge }?.let { showArea(it, null) }
    }
    // The searched town is framed: list it, unless the user has turned to something else since.
    val onTownFramed = {
        val pending = pendingTown
        pendingTown = null
        if (pending != null && autoCamera.stillWanted(pending.first)) {
            areaNow()?.let { showArea(it, pending.second) }
        }
    }
    // A municipality from the search: leave the station, frame all its stations
    // above where the list will be, then list the stations in that frame
    // (nearby towns' too) once the camera is there.
    val openMunicipality = { municipality: Municipality ->
        missingSpot = null
        if (selectedStationId != null) leaveStation()
        val request = autoCamera.ask()
        scope.launch {
            awaitSheetSettled()
            if (!autoCamera.stillWanted(request)) return@launch
            pendingTown = request to municipality
            moveCamera(
                CameraMove.FitPoints(
                    municipality.mainStations().map { doubleArrayOf(it.lat, it.lon) },
                    maxZoom = STATION_ZOOM + 1,
                    topPx = topControlsPx,
                    bottomPx = listBottomPx(),
                    leftPx = panelCoverPx,
                ),
            )
        }
    }

    if (!covered) {
        val query = searchText.text.toString()
        MapSearchExpanded(
            searchBarState = searchBarState,
            textFieldState = searchText,
            docked = searchDocked,
            ready = state.search != null,
            query = query,
            results = searchResults?.takeIf { it.first == query }?.second,
            choice = state.rankedChoice,
            ranking = state.ranking,
            brands = state.snapshot?.stations?.brands.orEmpty(),
            favorites = FavoritesInSearch(
                list = state.favorites,
                file = state.snapshot?.stations,
                onShowSpot = { favorite ->
                    scope.launch { searchBarState.animateToCollapsed() }
                    showSpot(favorite.lat, favorite.lon)
                },
                onRemove = onRemoveFavorite,
                onReplace = { favorite, station -> onReplaceFavorite(favorite, station.id) },
            ),
            position = nearMe.position,
            onMunicipalityClick = { municipality ->
                scope.launch { searchBarState.animateToCollapsed() }
                openMunicipality(municipality)
            },
            onStationClick = { station ->
                scope.launch { searchBarState.animateToCollapsed() }
                openStation(station.lat, station.lon, station.id)
            },
        )
    }

    // The sheet's or the side panel's contents; the panel has a close button.
    val panelContent: @Composable (closeButton: (@Composable () -> Unit)?) -> Unit = { closeButton ->
        val station = shownDetails
        // The station has priority; while the sheet slides away, the last content stays.
        if (station != null && shownContent == SheetContent.Station) {
            StationSheetHeader(
                details = station,
                choice = state.rankedChoice,
                ranked = state.ranking[station.id],
                onOpenStation = selectStation,
                favorite = state.favorites.any { it.id == station.id },
                onToggleFavorite = { onToggleFavorite(station.id) },
                modifier = Modifier.onSizeChanged { size -> headerHeightPx = size.height },
                closeButton = closeButton,
            )
            StationSheetBody(station, state.rankedChoice, stationScroll)
        } else if (
            state.snapshot != null &&
            (shownContent == SheetContent.Area || (shownContent == SheetContent.NearMe && nearMe.status == NearMeStatus.Located))
        ) {
            val area = shownContent == SheetContent.Area
            val town = areaTown
            NearbyList(
                state = nearMe,
                choice = state.rankedChoice,
                stations = if (area) areaStations else nearby,
                brands = state.snapshot.stations.brands,
                listState = nearbyListState,
                minimised = nearbyMinimised,
                onExpand = { nearbyMinimised = false },
                onRadiusChange = { km ->
                    if (km != nearMe.radiusKm) {
                        // The map goes back to the circle, also if the user had moved it.
                        autoCamera.askCircle()
                        areaMoved = false
                    }
                    onRadiusChange(km)
                },
                onSortChange = onSortChange,
                onStationClick = { item -> openStation(item.station.lat, item.station.lon, item.station.id) },
                onMeasured = { headerPx, collapsedPx ->
                    nearbyHeaderPx = headerPx
                    nearbyCollapsedPx = collapsedPx
                },
                listId = if (area) AREA_LIST_ID else nearbyId,
                onLaidOut = {
                    laidOutId = it
                    if (it === nearbyId && stopPending) decideStop()
                },
                // The minimised side panel is just the header (the sheet hides the rows by its height).
                showRows = !(wide && nearbyMinimised),
                closeButton = closeButton,
                area = if (!area) {
                    null
                } else {
                    AreaListInfo(
                        place = town?.let { stringResource(R.string.place_with_province, PlaceNames.municipality(it), areaProvince.orEmpty()) },
                        tooLarge = listedArea?.tooLarge == true,
                        fromCentre = nearMe.position == null,
                    )
                },
            )
        } else if (shownContent == SheetContent.NearMe) {
            NearMeStatusPanel(
                state = nearMe,
                onTryAgain = requestLocation,
                modifier = Modifier.onSizeChanged { size -> headerHeightPx = size.height },
                closeButton = closeButton,
            )
        }
    }

    // The map and the controls over it; on wide windows the side panel too.
    // Full screen, edge to edge: the sheet floats over the map, which stays full height.
    val mapArea: @Composable () -> Unit = {
        Box(
            Modifier
                .fillMaxSize()
                .onGloballyPositioned {
                    val bounds = it.boundsInWindow()
                    mapLeftPx = bounds.left
                    mapHeightPx = it.size.height
                    mapWidthPx = it.size.width
                },
        ) {
            MapLibreMap(
                styleUrl = provider.styleUrl(mapStyle, darkTheme = appDark),
                loadColor = provider.loadColor(mapStyle, darkTheme = appDark),
                camera = camera,
                onCameraIdle = {
                    onCameraChange(it)
                    onCameraStopped()
                },
                stationsGeoJson = state.stationsGeoJson,
                stationColors = StationColors(
                    // Clusters contrast with the map itself: dark on the light map, pale on the dark one.
                    cluster = (if (mapIsDark) ClusterColorDark else ClusterColorLight).toArgb(),
                    selected = MaterialTheme.colorScheme.tertiary.toArgb(),
                    labelText = MaterialTheme.colorScheme.onSurface.toArgb(),
                    labelHalo = MaterialTheme.colorScheme.surface.toArgb(),
                    favoriteOutline = (if (mapIsDark) FavoriteOutlineDark else FavoriteOutlineLight).toArgb(),
                ),
                labelFont = provider.labelFont,
                mapLabels = mapLabels(),
                labelLanguage = LabelLanguage.forLocale(LocalConfiguration.current.locales[0]),
                selectedStationId = selectedStationId,
                // A station picked in the search that has no marker (doesn't sell the chosen fuel).
                favoriteIds = remember(state.favorites) { state.favorites.mapTo(HashSet()) { it.id } },
                // Or a missing favourite's last known spot.
                selectedOffMap = details?.takeIf { it.id !in state.ranking }?.let { it.lat to it.lon } ?: missingSpot,
                onStationClick = { id ->
                    // Looking at a station: a late "near me" move mustn't take the map away from it.
                    autoCamera.userMoved()
                    selectStation(id)
                    // A station under the side panel's place or the controls: bring it out beside / below them.
                    val target = if (wide) state.snapshot?.stationDetails(id) else null
                    if (target != null) {
                        cameraCommand = CameraCommand(
                            id = (cameraCommand?.id ?: 0) + 1,
                            move = CameraMove.Reveal(target.lat, target.lon, leftPx = panelCoverPx, topPx = topControlsPx),
                        )
                    }
                },
                onMapTapEmpty = onMapTapEmpty,
                onUserMovedCamera = {
                    autoCamera.userMoved()
                    // A list is open: offer the stations now in view.
                    if (areaOpen || (nearMe.open && nearMe.status == NearMeStatus.Located)) areaMoved = true
                },
                onBearingTilt = { b, t ->
                    bearing = b
                    tilt = t
                },
                // Shown only while "near me" (or the area list, whose distances are from it) is open.
                userPosition = nearMe.position.takeIf { nearMeShown || areaOpen },
                searchRadiusKm = radiusKm.toDouble().takeIf { nearMeShown },
                // Like the clusters, by the map's darkness (the app theme may differ).
                locationColor = (if (mapIsDark) LocationColorDark else LocationColorLight).toArgb(),
                locationFillAlpha = if (mapIsDark) LOCATION_FILL_DARK else LOCATION_FILL_LIGHT,
                locationDot = LocationDotColor.toArgb(),
                locationDotRing = LocationDotRing.toArgb(),
                viewport = viewport,
                watchedPoint = details?.let { it.lat to it.lon },
                watchedInsets = stationInsets,
                onWatchedVisible = { selectedVisible = it },
                cameraCommand = cameraCommand,
                onPointsFramed = onTownFramed,
                modifier = Modifier.fillMaxSize(),
            )
            // A faint wash of the map's own tone under the status bar, so place
            // names don't mix with the clock and icons.
            val scrim = if (mapIsDark) Color.Black.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.7f)
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(with(density) { (WindowInsets.statusBars.getTop(density) * 1.5f).toDp() })
                    .background(Brush.verticalGradient(0f to scrim, 0.6f to scrim, 1f to Color.Transparent)),
            )
            MapTopControls(
                state = state,
                onRetry = onRetry,
                onOpenFuel = { fuelPanelOpen = true },
                onOpenSettings = onOpenSettings,
                searchBar = { MapSearchBar(searchBarState, searchText) },
                wide = wide,
                onSearchRowHeight = { searchRowPx = it },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    // Measured with the insets, from the top of the map: includes the status bar.
                    .onSizeChanged { topControlsPx = it.height }
                    // Below the status bar, clear of the cutout and a side navigation bar.
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                    .padding(
                        start = with(density) { safeLeftPx.toDp() },
                        end = with(density) { safeRightPx.toDp() },
                    ),
            )
            // Lift the credits and the button above the sheet so they're never covered;
            // move the credits beside the side panel. Always above a navigation bar.
            val lift = { overlays().lift(sheetCoverPx()) }
            val aboveSheet = Modifier.offset { IntOffset(0, -lift()) }
            val besidePanel = Modifier.offset { IntOffset(maxOf(panelShownPx, safeLeftPx), -lift()) }
            MapAttributionBar(
                onClick = onOpenAbout,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .then(if (wide) besidePanel else aboveSheet)
                    .onSizeChanged { creditsPx = it.height },
            )
            // The my-location button's place: above the sheet, or clear of the navigation bar (at the side or the bottom).
            val fabPlace = if (wide) Modifier.offset { IntOffset(-safeRightPx, -lift()) } else aboveSheet
            FloatingActionButton(
                onClick = openNearMe,
                // Above the credits line, at the right edge.
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .then(fabPlace)
                    .padding(end = FAB_END, bottom = FAB_BOTTOM),
            ) {
                Icon(painterResource(R.drawable.ic_my_location), contentDescription = stringResource(R.string.action_my_location))
            }
            // Our compass, above the my-location button and moving with it; only while the map is turned or tilted.
            AnimatedVisibility(
                visible = mapTurned,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .then(fabPlace)
                    .padding(end = COMPASS_END, bottom = COMPASS_BOTTOM),
            ) {
                CompassButton(bearing = { bearing }, onClick = { moveCamera(CameraMove.ResetNorth) })
            }
            // "Search this area" after the user moved the map with a list open: above
            // the list, level with the my-location button; centred in the free map.
            AnimatedVisibility(
                visible = areaMoved && listShown,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .then(if (wide) Modifier.offset { IntOffset(panelShownPx / 2, -lift()) } else aboveSheet)
                    .padding(bottom = FAB_BOTTOM + (FAB_SIZE - SEARCH_AREA_BUTTON_HEIGHT) / 2),
            ) {
                SearchAreaButton(onClick = { areaNow()?.let { showArea(it, null) } })
            }
            if (wide) {
                SidePanel(
                    visible = sheetWanted,
                    onClose = closePanel,
                    onRightEdge = { panelRightPx = it },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        // Under the search bar, which is aligned with it.
                        .padding(top = with(density) { (safeTopPx + searchRowPx).toDp() })
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Bottom))
                        .padding(start = SIDE_PANEL_MARGIN, end = SIDE_PANEL_MARGIN, bottom = SIDE_PANEL_MARGIN),
                ) { closeButton ->
                    panelContent(closeButton)
                }
            }
        }
    }

    // Behind another screen: hidden from TalkBack, which would otherwise read the map too.
    val screenModifier = if (covered) Modifier.clearAndSetSemantics { } else Modifier
    Box(screenModifier) {
        mapArea()
        if (sheetState != null) {
            MapSheet(
                sheetState,
                collapsedPx = collapsedPx,
                list = listShown,
                headerPx = (handleHeightPx + nearbyHeaderPx + navBarPx).takeIf { listShown && nearbyHeaderPx > 0 },
                minimised = nearbyMinimised,
                onMinimised = { nearbyMinimised = it },
                onClosed = onSheetClosed,
            ) {
                // Fully expanded, the sheet stops just below the status bar (the map runs under it).
                val sheetMaxPx = mapHeightPx - WindowInsets.statusBars.getTop(density) - handleHeightPx - with(density) { 8.dp.roundToPx() }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .then(if (sheetMaxPx > 0) Modifier.heightIn(max = with(density) { sheetMaxPx.toDp() }) else Modifier),
                ) {
                    panelContent(null)
                }
            }
        }
    }
}

/**
 * Map credits, always visible in a corner of the map (OSMF attribution
 * guidelines). Tapping them opens About, which has the links.
 */
@Composable
private fun MapAttributionBar(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val text = CurrentMapProvider.attributions.map { stringResource(it.label) }.joinToString(" ")
    Surface(
        modifier = modifier.padding(CREDITS_MARGIN),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
        // Explicit: a translucent surface isn't a theme colour, so Surface can't pick the text colour.
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.extraSmall,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier
                .clickable(onClickLabel = stringResource(R.string.action_show_credits), onClick = onClick)
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

/** What the sheet (or side panel) shows; None until something is opened. */
private enum class SheetContent { None, Station, NearMe, Area }

private val LOCATION_PERMISSIONS = arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)

/** Zoom at which stations show one by one (clusters end at 13). */
private const val STATION_ZOOM = 14.0

/** The credits line and the my-location button above it, at the bottom of the free map. */
private val BOTTOM_ROW = FAB_BOTTOM + FAB_SIZE

/** The area list, for [NearbyList]'s heights: never the "near me" list. */
private val AREA_LIST_ID = Any()

/** Rotation or tilt (degrees) from which the map counts as turned: the compass shows. */
private const val TURNED_DEGREES = 0.5f

/** How long the map must have been left alone (nothing open over it) before the update notice. */
private const val NOTICE_QUIET_MS = 500L

/** Longest wait for the sheet to stop moving before a camera move. */
private const val SHEET_SETTLE_TIMEOUT_MS = 1_500L

/**
 * How long after a rotation the selected station is kept in view as the layout
 * settles (in a restored app, the prices must be loaded first: ~1.6 s).
 */
private const val KEEP_IN_VIEW_WINDOW_MS = 5_000L

/** Height of [SearchAreaButton], to line it up with the my-location button. */
private val SEARCH_AREA_BUTTON_HEIGHT = 40.dp

/** Share of the map's height the sheet is assumed to cover before the list is measured. */
private const val SHEET_SHARE = 0.4f

/** Map label texts in the app language (see [MapLabels]). */
@Composable
private fun mapLabels(): MapLabels {
    val locale = LocalConfiguration.current.locales[0]
    val template = stringResource(R.string.cluster_from_price)
    val (prefix, suffix) = template.split("%1\$s", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
    return MapLabels(localeTag = locale.toLanguageTag(), clusterPricePrefix = prefix, clusterPriceSuffix = suffix)
}
