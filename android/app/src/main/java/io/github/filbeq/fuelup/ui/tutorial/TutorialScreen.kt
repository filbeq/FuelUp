package io.github.filbeq.fuelup.ui.tutorial

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import io.github.filbeq.fuelup.R
import io.github.filbeq.fuelup.data.FuelChoice
import io.github.filbeq.fuelup.data.PriceClass
import io.github.filbeq.fuelup.data.RefreshPolicy
import io.github.filbeq.fuelup.map.SketchColors
import io.github.filbeq.fuelup.map.StationIcons
import io.github.filbeq.fuelup.map.UserLocationLayers
import io.github.filbeq.fuelup.ui.isTallWindow
import io.github.filbeq.fuelup.ui.isWideWindow
import io.github.filbeq.fuelup.ui.map.DataDatePill
import io.github.filbeq.fuelup.ui.map.FuelChoiceButton
import io.github.filbeq.fuelup.ui.map.FuelChoicePanel
import io.github.filbeq.fuelup.ui.map.MapSearchBar
import io.github.filbeq.fuelup.ui.map.rememberDataDateClock
import io.github.filbeq.fuelup.ui.readableWidth
import io.github.filbeq.fuelup.ui.station.StationSheetHeader
import io.github.filbeq.fuelup.ui.station.formatPriceNumber
import io.github.filbeq.fuelup.ui.theme.LOCATION_FILL_DARK
import io.github.filbeq.fuelup.ui.theme.LOCATION_FILL_LIGHT
import io.github.filbeq.fuelup.ui.theme.LocationColorDark
import io.github.filbeq.fuelup.ui.theme.LocationColorLight
import io.github.filbeq.fuelup.ui.theme.LocationDotColor
import io.github.filbeq.fuelup.ui.theme.LocationDotRing
import io.github.filbeq.fuelup.ui.theme.floatingSurfaceColor
import java.time.Instant
import java.time.LocalTime
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * The user's answer to the permission request: true if the approximate or the
 * precise position is allowed. Null = no answer: a second tap asks again while
 * the dialog is still open, and Android answers that request at once with an
 * empty result; the real answer comes later (issue #32).
 */
internal fun locationAnswer(result: Map<String, Boolean>): Boolean? = if (result.isEmpty()) null else result.values.any { it }

/**
 * The first-run tutorial (issue #19): six pages, each with one part of the app
 * drawn by its own component on a drawn stand-in of the map ([DrawnMap]), so
 * they follow the theme, the map style and the language. Only the fuel panel
 * on page 2 works ([onChoiceChange]: the choice is saved as if made on the
 * map); everything else is [ShowOnly]. The prices download underneath; nothing
 * here shows it. Skip or "Start without location" calls [onDone] with false;
 * "Show stations near me" on the last page asks for the location permission
 * (only then) and calls it with true if granted, false if not. Back goes to the previous
 * page; on the first one it isn't handled, so it leaves the app (the tutorial
 * then shows again next time).
 *
 * [replay]: opened again from Settings (issue #25), as a screen of the back
 * stack, so Back on the first page returns there. The last page's text button
 * is then "Close" (it starts nothing), and "Show stations near me" calls
 * [onDone] with true without asking for the permission: the map does, as with
 * its my-location button, and explains a refusal.
 *
 * [choice] is the saved fuel choice; [mapColors] are the colours of the map
 * style the app will show, [mapDark] whether it is a dark one.
 */
@Composable
fun TutorialScreen(
    choice: FuelChoice,
    onChoiceChange: (FuelChoice) -> Unit,
    mapColors: SketchColors,
    mapDark: Boolean,
    onDone: (nearMe: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    replay: Boolean = false,
) {
    // As the my-location button: approximate and precise together, the user picks.
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        // Refused: the app simply starts, without near me or a message (the user said no).
        locationAnswer(result)?.let(onDone)
    }
    val useLocation = {
        val granted = LOCATION_PERMISSIONS.any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
        if (replay || granted) onDone(true) else permissionLauncher.launch(LOCATION_PERMISSIONS)
    }
    // Saved: the same page after a rotation or a process restart.
    val pagerState = rememberPagerState { PAGE_COUNT }
    val scope = rememberCoroutineScope()
    val page = pagerState.currentPage
    val last = page == PAGE_COUNT - 1
    BackHandler(enabled = page > 0) {
        scope.launch { pagerState.animateScrollToPage(page - 1) }
    }
    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            // The same height on every page, so the pages don't move when Skip goes.
            Box(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterEnd) {
                if (!last) {
                    TextButton(onClick = { onDone(false) }) { Text(stringResource(R.string.tutorial_skip)) }
                }
            }
            HorizontalPager(state = pagerState, modifier = Modifier.weight(1f).fillMaxWidth()) { index ->
                TutorialPage(
                    index,
                    choice,
                    onChoiceChange,
                    mapColors,
                    mapDark,
                    closeLabel = if (replay) R.string.action_close else R.string.tutorial_start_without_location,
                    onClose = { onDone(false) },
                    onUseLocation = useLocation,
                )
            }
            // Back, dots, Next. The two sides share the spare width equally, so the
            // dots stay centred whichever buttons show.
            Row(
                Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    // A visible way back: with TalkBack on, a swipe moves between items, not pages.
                    if (page > 0) {
                        TextButton(onClick = { scope.launch { pagerState.animateScrollToPage(page - 1) } }) {
                            Text(stringResource(R.string.action_back))
                        }
                    }
                }
                PageDots(page, Modifier.padding(horizontal = 8.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    // On the last page the ways out are in the page itself.
                    if (!last) {
                        Button(onClick = { scope.launch { pagerState.animateScrollToPage(page + 1) } }) {
                            Text(stringResource(R.string.tutorial_next))
                        }
                    }
                }
            }
        }
    }
}

private const val PAGE_COUNT = 6

private val LOCATION_PERMISSIONS = arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)

/** Which page is shown: the current one larger and in the primary colour. Read as "Page 2 of 6". */
@Composable
private fun PageDots(page: Int, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.tutorial_page, page + 1, PAGE_COUNT)
    Row(
        modifier.clearAndSetSemantics {
            contentDescription = label
            // Heard when the page changes (Next, or a swipe).
            liveRegion = LiveRegionMode.Polite
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        repeat(PAGE_COUNT) { index ->
            val current = index == page
            Box(
                Modifier
                    .size(if (current) 10.dp else 8.dp)
                    .clip(CircleShape)
                    .background(if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
            )
        }
    }
}

/**
 * One page: illustration, title and at most one short line. Portrait: one
 * column; a wide but short window (phone in landscape): illustration left,
 * text right; a tablet: one column at most 600 dp wide. Scrolls when it
 * doesn't fit (large font, landscape).
 */
@Composable
private fun TutorialPage(
    page: Int,
    choice: FuelChoice,
    onChoiceChange: (FuelChoice) -> Unit,
    mapColors: SketchColors,
    mapDark: Boolean,
    @StringRes closeLabel: Int,
    onClose: () -> Unit,
    onUseLocation: () -> Unit,
) {
    val (title, line) = when (page) {
        0 -> R.string.tutorial_welcome_title to R.string.tutorial_welcome_line
        1 -> R.string.tutorial_fuel_title to R.string.tutorial_fuel_line
        2 -> R.string.tutorial_colors_title to R.string.tutorial_colors_line
        3 -> R.string.tutorial_date_title to R.string.tutorial_date_line
        4 -> R.string.tutorial_favorites_title to null
        else -> R.string.tutorial_ready_title to null
    }
    val twoColumns = isWideWindow() && !isTallWindow()
    val illustration = @Composable { modifier: Modifier ->
        DrawnMap(mapColors, page, modifier) {
            when (page) {
                0 -> Logo()
                1 -> FloatingCard { FuelChoicePanel(choice, onChoiceChange) }
                2 -> ColorsIllustration(choice)
                3 -> DateIllustration(choice)
                4 -> FavoritesIllustration(choice)
                else -> NearMeIllustration(choice, mapDark, Modifier.matchParentSize())
            }
        }
    }
    val text = @Composable { modifier: Modifier ->
        PageText(
            title,
            line,
            centred = !twoColumns,
            buttons = if (page == PAGE_COUNT - 1) LastPageButtons(closeLabel, onClose, onUseLocation) else null,
            // TalkBack reads the title and line before the illustration above them
            // (page 2's fuel panel), so the page says what it is first.
            // One group: traversalIndex moves only a group, not its children one by one.
            modifier = modifier.semantics {
                isTraversalGroup = true
                traversalIndex = -1f
            },
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val fullHeight = Modifier.fillMaxWidth().heightIn(min = maxHeight)
        // The same illustration area on every page (larger only if its content needs
        // it), so the titles stay at one height while swiping.
        val area = if (twoColumns) maxHeight - 16.dp else minOf(maxHeight * 0.6f, MAX_ILLUSTRATION_HEIGHT)
        // The same on every page too: a third of the spare height above, the rest
        // below, so the page sits a little above the middle (the eye starts higher).
        val top = ((maxHeight - area - TEXT_HEIGHT) / 3).coerceAtLeast(0.dp)
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            if (twoColumns) {
                Row(
                    fullHeight.padding(horizontal = 24.dp, vertical = 8.dp).semantics { isTraversalGroup = true },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(32.dp),
                ) {
                    illustration(Modifier.weight(1f).heightIn(min = area))
                    text(Modifier.weight(1f))
                }
            } else {
                Column(
                    fullHeight.readableWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp + top, bottom = 8.dp)
                        .semantics { isTraversalGroup = true },
                    verticalArrangement = Arrangement.spacedBy(32.dp),
                ) {
                    illustration(Modifier.fillMaxWidth().heightIn(min = area))
                    text(Modifier.fillMaxWidth().padding(horizontal = 12.dp))
                }
            }
        }
    }
}

/** On tall windows (tablets) the illustrations need no more than this. */
private val MAX_ILLUSTRATION_HEIGHT = 460.dp

/** About the height of a page's text (title, line or button), to centre the pages as a whole. */
private val TEXT_HEIGHT = 160.dp

@Composable
private fun PageText(@StringRes title: Int, @StringRes line: Int?, centred: Boolean, buttons: LastPageButtons?, modifier: Modifier) {
    val align = if (centred) TextAlign.Center else TextAlign.Start
    Column(
        modifier,
        horizontalAlignment = if (centred) Alignment.CenterHorizontally else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = align,
            modifier = Modifier.semantics { heading() },
        )
        if (line != null) {
            Text(
                stringResource(line),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = align,
            )
        }
        if (buttons != null) {
            // The main way in first; starting without the location is the quieter choice.
            Column(
                Modifier.padding(top = 12.dp),
                horizontalAlignment = if (centred) Alignment.CenterHorizontally else Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Button(onClick = buttons.onUseLocation) {
                    Text(stringResource(R.string.tutorial_near_me), textAlign = TextAlign.Center)
                }
                TextButton(onClick = buttons.onClose) {
                    Text(stringResource(buttons.closeLabel), textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/** The last page's two ways out. */
private class LastPageButtons(@param:StringRes val closeLabel: Int, val onClose: () -> Unit, val onUseLocation: () -> Unit)

/** A floating card like the fuel panel or the station sheet, on the drawn map. */
@Composable
private fun FloatingCard(content: @Composable () -> Unit) {
    Surface(
        Modifier.fillMaxWidth(),
        color = floatingSurfaceColor(),
        shape = MaterialTheme.shapes.large,
        shadowElevation = 2.dp,
    ) {
        // Narrow sides: the fuel panel and the sheet header need the width (large fonts).
        Box(Modifier.padding(horizontal = 8.dp, vertical = 12.dp)) { content() }
    }
}

/** The app's icon: the launcher's white pump on its blue, in a circle. */
@Composable
private fun Logo() {
    Surface(shape = CircleShape, color = colorResource(R.color.brand), shadowElevation = 2.dp) {
        Box(Modifier.size(LOGO_SIZE), contentAlignment = Alignment.Center) {
            // The adaptive icon's layer is 108 dp, of which a launcher shows the middle 72.
            Image(
                painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier.requiredSize(LOGO_SIZE * 1.5f),
            )
        }
    }
}

private val LOGO_SIZE = 120.dp

/** Three markers as the map draws them, with example prices of [choice] and their class in words. */
@Composable
private fun ColorsIllustration(choice: FuelChoice) {
    val prices = TutorialExamples.pricesMilli(choice)
    ShowOnly(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            // Not in a line, as on a map. Padding, not an offset: the row makes room for the lowest one.
            listOf(
                Triple(PriceClass.CHEAP, R.string.legend_cheap, 0.dp),
                Triple(PriceClass.AVERAGE, R.string.legend_average, 36.dp),
                Triple(PriceClass.EXPENSIVE, R.string.legend_expensive, 12.dp),
            ).forEach { (priceClass, word, down) ->
                Marker(priceClass, prices.getValue(priceClass), stringResource(word), Modifier.padding(top = down))
            }
        }
    }
}

/**
 * A station marker and its price under it, like the map's (20 dp icon, 12 sp
 * bold with a halo), then what its colour means ([word], if given).
 */
@Composable
private fun Marker(priceClass: PriceClass, priceMilli: Long, word: String?, modifier: Modifier = Modifier) {
    val density = LocalDensity.current.density
    val icon = remember(priceClass, density) { StationIcons.draw(priceClass, density).asImageBitmap() }
    val price = formatPriceNumber(priceMilli, LocalConfiguration.current.locales[0])
    val priceStyle = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Image(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        HaloText(price, priceStyle)
        if (word != null) HaloText(word, MaterialTheme.typography.titleSmall, Modifier.padding(top = 2.dp))
    }
}

/** Text with a halo in the surface colour, readable over the drawn map like the map's labels. */
@Composable
private fun HaloText(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    val halo = 1.5f * 2 * LocalDensity.current.density
    Box(modifier) {
        Text(text, style = style.copy(drawStyle = Stroke(width = halo)), color = MaterialTheme.colorScheme.surface)
        Text(text, style = style, color = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * The map's date pill, larger, with the fuel button beside it as on the map,
 * dimmed: the pill is what the page is about.
 */
@Composable
private fun DateIllustration(choice: FuelChoice) {
    val now = rememberDataDateClock()
    // An example: yesterday's prices, which is what the app normally shows.
    val pricesAt = remember(now) { yesterdayAtEight(now).atZone(RefreshPolicy.ITALY).toOffsetDateTime().toString() }
    ShowOnly {
        Enlarged(DATE_SCALE) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DataDatePill(pricesAt = pricesAt, now = now)
                Box {
                    FuelChoiceButton(choice = choice, onClick = {})
                    // Its icons and text faded into its own surface; the button itself
                    // stays solid (with alpha the map showed through it).
                    Box(
                        Modifier
                            .matchParentSize()
                            .padding(horizontal = 8.dp) // The button's own margin.
                            .clip(MaterialTheme.shapes.extraLarge)
                            .background(floatingSurfaceColor().copy(alpha = DIMMED)),
                    )
                }
            }
        }
    }
}

private const val DATE_SCALE = 1.25f
/** How much of the fuel button's text and icons is covered by its surface colour. */
private const val DIMMED = 0.5f

/**
 * Draws [content] at its own size times [scale], or smaller if it wouldn't fit
 * the width (a long fuel name, large font), and takes the room it shows in.
 */
@Composable
private fun Enlarged(scale: Float, content: @Composable () -> Unit) {
    Layout(content) { measurables, constraints ->
        val placeable = measurables.first().measure(Constraints())
        val fit = if (placeable.width == 0) scale else minOf(scale, constraints.maxWidth.toFloat() / placeable.width)
        val width = (placeable.width * fit).roundToInt()
        val height = (placeable.height * fit).roundToInt()
        layout(width, height) {
            // Scaled about its centre, so its middle goes to the middle of the room.
            placeable.placeWithLayer((width - placeable.width) / 2, (height - placeable.height) / 2) {
                scaleX = fit
                scaleY = fit
            }
        }
    }
}

/**
 * What "Show stations near me" opens: the user's position as the map draws it
 * (accuracy disc, small centre mark), the near-me circle around it and a few
 * stations inside, with example prices of [choice]. Colours as on the map:
 * by its darkness, not the app theme.
 */
@Composable
private fun NearMeIllustration(choice: FuelChoice, mapDark: Boolean, modifier: Modifier) {
    val color = if (mapDark) LocationColorDark else LocationColorLight
    val fillAlpha = if (mapDark) LOCATION_FILL_DARK else LOCATION_FILL_LIGHT
    val prices = TutorialExamples.pricesMilli(choice)
    // Where the stations are, as a fraction of the circle's radius from its centre.
    val stations = listOf(
        Triple(PriceClass.CHEAP, prices.getValue(PriceClass.CHEAP), Offset(0.45f, -0.5f)),
        Triple(PriceClass.AVERAGE, prices.getValue(PriceClass.AVERAGE), Offset(-0.6f, -0.2f)),
        Triple(PriceClass.AVERAGE, prices.getValue(PriceClass.AVERAGE) + 10, Offset(0.55f, 0.35f)),
        Triple(PriceClass.EXPENSIVE, prices.getValue(PriceClass.EXPENSIVE), Offset(-0.3f, 0.55f)),
    )
    ShowOnly(modifier) {
        Layout(
            content = {
                Canvas(Modifier) {
                    val centre = this.center
                    val radius = size.minDimension * CIRCLE_FRACTION
                    // The search circle: a light fill and a dashed line, as on the map.
                    drawCircle(color.copy(alpha = fillAlpha), radius, centre)
                    val line = UserLocationLayers.CIRCLE_LINE_DP.dp.toPx()
                    val dashes = PathEffect.dashPathEffect(
                        floatArrayOf(UserLocationLayers.CIRCLE_DASH * line, UserLocationLayers.CIRCLE_GAP * line),
                    )
                    drawCircle(color, radius, centre, style = Stroke(line, pathEffect = dashes))
                    // The accuracy disc, then the centre mark ("you are here").
                    drawCircle(color.copy(alpha = UserLocationLayers.ACCURACY_OPACITY), radius * 0.14f, centre)
                    drawCircle(LocationDotRing, UserLocationLayers.DOT_RING_DP.dp.toPx(), centre)
                    drawCircle(LocationDotColor, UserLocationLayers.DOT_DP.dp.toPx(), centre)
                }
                stations.forEach { (priceClass, price, _) -> Marker(priceClass, price, word = null) }
            },
        ) { measurables, constraints ->
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            val canvas = measurables.first().measure(Constraints.fixed(width, height))
            val markers = measurables.drop(1).map { it.measure(Constraints()) }
            val radius = minOf(width, height) * CIRCLE_FRACTION
            // The icon's centre on the station's spot, its price under it.
            val iconCentre = 10.dp.roundToPx()
            layout(width, height) {
                canvas.place(0, 0)
                markers.forEachIndexed { index, marker ->
                    val at = stations[index].third
                    val x = width / 2f + at.x * radius - marker.width / 2f
                    val y = height / 2f + at.y * radius - iconCentre
                    marker.place(x.roundToInt(), y.roundToInt())
                }
            }
        }
    }
}

/** The near-me circle's radius, as a fraction of the illustration's shorter side. */
private const val CIRCLE_FRACTION = 0.4f

/** The search bar, and an invented station in the collapsed sheet, starred. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FavoritesIllustration(choice: FuelChoice) {
    val now = rememberDataDateClock()
    val name = stringResource(R.string.tutorial_example_station)
    val (details, ranked) = remember(name, choice, now) { TutorialExamples.station(name, choice, yesterdayAtEight(now)) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        ShowOnly(Modifier.fillMaxWidth()) {
            MapSearchBar(rememberSearchBarState(), rememberTextFieldState(), Modifier.fillMaxWidth())
        }
        FloatingCard {
            Column {
                Text(
                    stringResource(R.string.tutorial_example),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    // Silent like the card it labels: alone it says nothing.
                    modifier = Modifier.padding(start = 4.dp, bottom = 4.dp).clearAndSetSemantics {},
                )
                ShowOnly {
                    StationSheetHeader(
                        details = details,
                        choice = choice,
                        ranked = ranked,
                        onOpenStation = {},
                        favorite = true,
                        onToggleFavorite = {},
                    )
                }
            }
        }
    }
}

/**
 * Draws a real component for show: taps, ripples and focus don't reach it,
 * and TalkBack skips it (the page's text says what it is). Swipes still
 * reach the pager around it.
 */
@Composable
private fun ShowOnly(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier
            .clearAndSetSemantics { }
            .focusProperties { onEnter = { cancelFocusChange() } }
            .focusGroup(),
    ) {
        content()
        // On top of the component, so touches stop here instead of reaching it;
        // as its parents, the pager and the page's scroll still get the drags.
        Box(Modifier.matchParentSize().pointerInput(Unit) { })
    }
}

/** 08:00 Italian time yesterday: when the example prices were in force. */
private fun yesterdayAtEight(now: Instant): Instant =
    now.atZone(RefreshPolicy.ITALY).toLocalDate().minusDays(1).atTime(LocalTime.of(8, 0)).atZone(RefreshPolicy.ITALY).toInstant()
