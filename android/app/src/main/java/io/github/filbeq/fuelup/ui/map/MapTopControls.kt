package io.github.filbeq.fuelup.ui.map

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.github.filbeq.fuelup.R
import io.github.filbeq.fuelup.ui.theme.floatingSurfaceColor

/**
 * The controls over the top of the full-screen map: the search bar with the
 * settings button beside it, the data date pill and the fuel button.
 *
 * Narrow windows (portrait phone): the search bar across the top with the gear
 * on its right; under it the date pill on the left and the fuel button on the
 * right. A long pill text wraps inside the pill, beside the button. Only when
 * the room left there is under [MIN_PILL_EMS] (large font, small phone) is the
 * fuel button under the pill. So its place depends on the screen, the font and
 * the chosen fuel, never on the pill's text: it doesn't move when that changes.
 * Wide windows ([wide]: landscape phone, tablet): one row. The search bar is on
 * the left, as wide as the side panel and aligned with it (the panel opens
 * under it), then the gear; the pill is centred in the rest of the row and the
 * fuel button is at the right end. If they don't fit, the pill and the fuel
 * button move to a second row, on the right.
 *
 * Without prices, after the start-up, the [FirstRunCard] takes the pill's
 * place, as wide as the room beside the fuel button (at most 480 dp, centred
 * in the rest of the row when wide). With less than [MIN_CARD_WIDTH] there
 * (large font, small phone) the fuel button goes under it, on the right: it
 * stays visible and usable during the download.
 *
 * [onSearchRowHeight] reports the height of the search bar's row (the side panel
 * starts below it). The caller pads this for the system bars.
 */
@Composable
fun MapTopControls(
    state: MapUiState,
    onRetry: () -> Unit,
    onOpenFuel: () -> Unit,
    onOpenSettings: () -> Unit,
    searchBar: @Composable () -> Unit,
    wide: Boolean,
    onSearchRowHeight: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val firstRun = showsFirstRunCard(state)
    val titleSize = MaterialTheme.typography.titleSmall.fontSize
    Layout(
        contents = listOf(
            // 4 dp above and below: as tall as the gear with its padding, centres aligned.
            { Box(Modifier.padding(start = 8.dp, top = 4.dp, bottom = 4.dp)) { searchBar() } },
            {
                if (firstRun) FirstRunCard(state = state, onRetry = onRetry) else DataStatusCard(state = state)
            },
            { FuelChoiceButton(choice = state.choice, onClick = onOpenFuel) },
            { SettingsButton(onClick = onOpenSettings) },
        ),
        modifier = modifier.fillMaxWidth(),
    ) { (barPart, pillPart, fuelPart, gearPart), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val width = constraints.maxWidth
        val gear = gearPart.first().measure(loose)
        val fuel = fuelPart.first().measure(loose)
        // The side panel's column (margin + width), or all the width the gear leaves.
        val barWidth = (if (wide) (SIDE_PANEL_MARGIN + SIDE_PANEL_WIDTH).roundToPx() else width - gear.width).coerceIn(0, width)
        val bar = barPart.first().measure(loose.copy(minWidth = barWidth, maxWidth = barWidth))
        val rowHeight = maxOf(bar.height, gear.height)
        onSearchRowHeight(rowHeight)
        // The fuel button has no padding above and below: 8 dp lines it up with the pill.
        val fuelDrop = 8.dp.roundToPx()
        val gearX = if (wide) barWidth else width - gear.width
        // Where the pill and the fuel button go, on the search row (wide only) or below it.
        val restStart = if (wide) gearX + gear.width else 0
        if (firstRun) {
            val minCard = MIN_CARD_WIDTH.roundToPx()
            val maxCard = MAX_CARD_WIDTH.roundToPx()
            val sameRow = wide && width - restStart - fuel.width >= minCard
            val left = if (sameRow) restStart else 0
            val cardY = if (sameRow) 0 else rowHeight
            val space = width - left - fuel.width
            val beside = space >= minCard
            val cardWidth = minOf(if (beside) space else width - left, maxCard).coerceAtLeast(0)
            val card = pillPart.first().measure(loose.copy(minWidth = cardWidth, maxWidth = cardWidth))
            val fuelY = if (beside) cardY + fuelDrop else cardY + card.height
            val height = maxOf(rowHeight, cardY + card.height, fuelY + fuel.height)
            return@Layout layout(width, height) {
                bar.place(0, (rowHeight - bar.height) / 2)
                gear.place(gearX, (rowHeight - gear.height) / 2)
                val cardX = when {
                    // Centred in the rest of the row, shifted left only to keep clear of the fuel button.
                    sameRow -> ((restStart + width - cardWidth) / 2).coerceIn(left, left + space - cardWidth)
                    wide -> width - (if (beside) fuel.width else 0) - cardWidth
                    else -> 0
                }
                card.place(cardX, cardY)
                fuel.place(width - fuel.width, fuelY)
            }
        }
        val pillWanted = pillPart.first().maxIntrinsicWidth(Constraints.Infinity)
        val sameRow = wide && pillWanted + fuel.width <= width - restStart
        val left = if (sameRow) restStart else 0
        val pillSpace = (width - left - fuel.width).coerceAtLeast(0)
        // Room for the longest word, in the pill's text size (so it follows the
        // font scale), and the pill's margins and padding. Wide windows always have it.
        val minPill = MIN_PILL_EMS * titleSize.toPx() + PILL_SIDES.toPx()
        val beside = pillSpace >= minPill
        val pill = pillPart.first().measure(loose.copy(maxWidth = if (beside) pillSpace else width))
        val pillY = if (sameRow) 0 else rowHeight
        val fuelY = if (beside) pillY + fuelDrop else pillY + pill.height
        val height = maxOf(rowHeight, pillY + pill.height, fuelY + fuel.height)
        layout(width, height) {
            bar.place(0, (rowHeight - bar.height) / 2)
            gear.place(gearX, (rowHeight - gear.height) / 2)
            val pillX = when {
                // Centred in the rest of the row, shifted left only to keep clear of the fuel button.
                sameRow -> ((restStart + width - pill.width) / 2).coerceAtMost(pillSpace + left - pill.width).coerceAtLeast(left)
                // On the right, next to the fuel button (wide), or on the left under the bar (narrow).
                wide && beside -> width - fuel.width - pill.width
                else -> 0
            }
            pill.place(pillX, pillY)
            fuel.place(width - fuel.width, fuelY)
        }
    }
}

/** Round floating button to Settings, in the style of the fuel button. */
@Composable
private fun SettingsButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier.padding(8.dp).size(SETTINGS_BUTTON_SIZE),
        shape = CircleShape,
        color = floatingSurfaceColor(),
        shadowElevation = 2.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_settings), contentDescription = stringResource(R.string.settings_title))
        }
    }
}

private val SETTINGS_BUTTON_SIZE = 48.dp

/**
 * The narrowest pill text column beside the fuel button, in text sizes (so it
 * grows with the font scale). "Caricamento…", the longest word of any pill
 * text, takes 6.5 of them in the Redmi's Roboto and 6.6 in Android 16's;
 * narrower, it would break in the middle.
 */
private const val MIN_PILL_EMS = 6.8f
/** The pill's margins (8 dp) and padding (12 dp), on both sides. */
private val PILL_SIDES = 40.dp

/** Narrower than this (padding included), the first-run card leaves the fuel button its own row. */
private val MIN_CARD_WIDTH = 180.dp
/** 480 dp of card plus its 8 dp margins, like the pill. */
private val MAX_CARD_WIDTH = 496.dp
