package io.github.filbeq.fuelup.ui.tutorial

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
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
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.filbeq.fuelup.R
import io.github.filbeq.fuelup.data.CompareGroup
import io.github.filbeq.fuelup.data.FuelChoice
import io.github.filbeq.fuelup.data.PriceClass
import io.github.filbeq.fuelup.data.RankedPrice
import io.github.filbeq.fuelup.data.RefreshPolicy
import io.github.filbeq.fuelup.data.Station
import io.github.filbeq.fuelup.ui.isTallWindow
import io.github.filbeq.fuelup.ui.isWideWindow
import io.github.filbeq.fuelup.ui.map.DataDatePill
import io.github.filbeq.fuelup.ui.map.FuelChoiceButton
import io.github.filbeq.fuelup.ui.map.MapSearchBar
import io.github.filbeq.fuelup.ui.map.PriceLegend
import io.github.filbeq.fuelup.ui.map.StationRow
import io.github.filbeq.fuelup.ui.map.formatDistance
import io.github.filbeq.fuelup.ui.map.legendBandCents
import io.github.filbeq.fuelup.ui.map.rememberDataDateClock
import io.github.filbeq.fuelup.ui.readableWidth
import io.github.filbeq.fuelup.ui.theme.floatingSurfaceColor
import java.time.Instant
import java.time.LocalTime
import kotlinx.coroutines.launch

/**
 * The first-run tutorial (issue #19): five pages, each with one part of the
 * app drawn by its own component ([ShowOnly]: nothing reacts to taps), so they
 * follow the theme and the language. The prices download underneath; nothing
 * here shows it. Skip or "Start now" calls [onDone]. Back goes to the previous
 * page; on the first one it isn't handled, so it leaves the app (the tutorial
 * then shows again next time).
 *
 * [choice] is the saved fuel choice, shown on the fuel button and in the examples.
 */
@Composable
fun TutorialScreen(choice: FuelChoice, onDone: () -> Unit, modifier: Modifier = Modifier) {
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
                    TextButton(onClick = onDone) { Text(stringResource(R.string.tutorial_skip)) }
                }
            }
            HorizontalPager(state = pagerState, modifier = Modifier.weight(1f).fillMaxWidth()) { index ->
                TutorialPage(index, choice, onDone)
            }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 24.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                PageDots(page)
                // On the last page "Start now" is in the page itself.
                if (!last) {
                    Button(onClick = { scope.launch { pagerState.animateScrollToPage(page + 1) } }) {
                        Text(stringResource(R.string.tutorial_next))
                    }
                }
            }
        }
    }
}

private const val PAGE_COUNT = 5

/** Which page is shown: the current one larger and in the primary colour. Read as "Page 2 of 5". */
@Composable
private fun PageDots(page: Int) {
    val label = stringResource(R.string.tutorial_page, page + 1, PAGE_COUNT)
    Row(
        Modifier.clearAndSetSemantics {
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
private fun TutorialPage(page: Int, choice: FuelChoice, onDone: () -> Unit) {
    val (title, line) = when (page) {
        0 -> R.string.tutorial_colors_title to R.string.tutorial_colors_line
        1 -> R.string.tutorial_fuel_title to R.string.tutorial_fuel_line
        2 -> R.string.tutorial_date_title to R.string.tutorial_date_line
        3 -> R.string.tutorial_search_title to null
        else -> R.string.tutorial_ready_title to null
    }
    val twoColumns = isWideWindow() && !isTallWindow()
    val illustration = @Composable { modifier: Modifier ->
        when (page) {
            0 -> ColorsIllustration(choice, modifier)
            1 -> FuelIllustration(choice, modifier)
            2 -> DateIllustration(modifier)
            3 -> SearchIllustration(choice, modifier)
            else -> ReadyIllustration(modifier)
        }
    }
    val text = @Composable { modifier: Modifier ->
        PageText(title, line, centred = !twoColumns, startButton = if (page == PAGE_COUNT - 1) onDone else null, modifier = modifier)
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val fullHeight = Modifier.fillMaxWidth().heightIn(min = maxHeight)
        // The same illustration area on every page (larger only if its content needs
        // it), so the titles stay at one height while swiping.
        val area = if (twoColumns) maxHeight - 16.dp else minOf(maxHeight * 0.6f, MAX_ILLUSTRATION_HEIGHT)
        // The same on every page too: the page sits about in the middle of tall windows.
        val top = ((maxHeight - area - TEXT_HEIGHT) / 2).coerceAtLeast(0.dp)
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            if (twoColumns) {
                Row(
                    fullHeight.padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(32.dp),
                ) {
                    illustration(Modifier.weight(1f).heightIn(min = area))
                    text(Modifier.weight(1f))
                }
            } else {
                Column(
                    fullHeight.readableWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp + top, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(32.dp),
                ) {
                    illustration(Modifier.fillMaxWidth().heightIn(min = area))
                    text(Modifier.fillMaxWidth().padding(horizontal = 8.dp))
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
private fun PageText(@StringRes title: Int, @StringRes line: Int?, centred: Boolean, startButton: (() -> Unit)?, modifier: Modifier) {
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
        if (startButton != null) {
            Button(onClick = startButton, modifier = Modifier.padding(top = 12.dp)) {
                Text(stringResource(R.string.tutorial_start))
            }
        }
    }
}

/** Stands for the map: the components float over it as they do in the app. */
@Composable
private fun Stage(modifier: Modifier, content: @Composable () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(12.dp),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/** A floating card like the fuel panel or the station sheet, on the [Stage]. */
@Composable
private fun FloatingCard(content: @Composable () -> Unit) {
    Surface(
        Modifier.fillMaxWidth(),
        color = floatingSurfaceColor(),
        shape = MaterialTheme.shapes.large,
        shadowElevation = 2.dp,
    ) {
        Box(Modifier.padding(12.dp)) { content() }
    }
}

@Composable
private fun ColorsIllustration(choice: FuelChoice, modifier: Modifier) {
    Stage(modifier) {
        FloatingCard {
            ShowOnly {
                PriceLegend(
                    bandCents = legendBandCents(choice.fuel),
                    classes = listOf(PriceClass.CHEAP, PriceClass.AVERAGE, PriceClass.EXPENSIVE),
                )
            }
        }
    }
}

@Composable
private fun FuelIllustration(choice: FuelChoice, modifier: Modifier) {
    Stage(modifier) {
        ShowOnly { FuelChoiceButton(choice = choice, onClick = {}) }
    }
}

@Composable
private fun DateIllustration(modifier: Modifier) {
    val now = rememberDataDateClock()
    // An example: yesterday's prices, which is what the app normally shows.
    val pricesAt = remember(now) { yesterdayAtEight(now).atZone(RefreshPolicy.ITALY).toOffsetDateTime().toString() }
    Stage(modifier) {
        ShowOnly { DataDatePill(pricesAt = pricesAt, now = now) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchIllustration(choice: FuelChoice, modifier: Modifier) {
    val now = rememberDataDateClock()
    val locale = LocalConfiguration.current.locales[0]
    val reported = remember(now) { yesterdayAtEight(now).epochSecond }
    // Invented stations, both average (grey): the price colours belong to the first page.
    val examples = listOf(
        Triple(stringResource(R.string.tutorial_example_station_1), 1.2, 1_749L),
        Triple(stringResource(R.string.tutorial_example_station_2), 3.4, 1_759L),
    )
    Stage(modifier) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ShowOnly(Modifier.fillMaxWidth()) {
                MapSearchBar(rememberSearchBarState(), rememberTextFieldState(), Modifier.fillMaxWidth())
            }
            ShowOnly(Modifier.align(Alignment.End)) {
                FloatingActionButton(onClick = {}) {
                    Icon(painterResource(R.drawable.ic_my_location), contentDescription = null)
                }
            }
            FloatingCard {
                Column {
                    Text(
                        stringResource(R.string.tutorial_example),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                    ShowOnly {
                        Column {
                            examples.forEachIndexed { index, (name, km, priceMilli) ->
                                StationRow(
                                    station = exampleStation(index, name),
                                    brand = "",
                                    price = RankedPrice(priceMilli, reported, CompareGroup.ROAD, PriceClass.AVERAGE, diffFromMedianMilli = 0.0),
                                    choice = choice,
                                    where = formatDistance(km, approximate = false, locale = locale),
                                    now = now,
                                    onClick = {},
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadyIllustration(modifier: Modifier) {
    // The app's pump, as on its icon.
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(112.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_local_gas_station),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(56.dp),
            )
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

private fun exampleStation(index: Int, name: String) = Station(
    id = -1 - index,
    name = name,
    brand = 0,
    motorway = 0,
    address = "",
    municipality = "",
    province = "",
    lat = 0.0,
    lon = 0.0,
    prices = emptyList(),
)
