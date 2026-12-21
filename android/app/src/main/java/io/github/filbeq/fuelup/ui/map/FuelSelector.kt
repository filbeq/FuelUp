package io.github.filbeq.fuelup.ui.map

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.filbeq.fuelup.R
import io.github.filbeq.fuelup.data.FuelChoice
import io.github.filbeq.fuelup.data.FuelKind
import io.github.filbeq.fuelup.data.PriceClass
import io.github.filbeq.fuelup.data.PriceRanking
import io.github.filbeq.fuelup.data.ServiceMode
import io.github.filbeq.fuelup.map.StationIcons
import io.github.filbeq.fuelup.ui.station.choiceLabel
import io.github.filbeq.fuelup.ui.theme.fuelColor
import io.github.filbeq.fuelup.ui.theme.floatingSurfaceColor

/**
 * Floating button over the map, like Google Maps' map-type button, that always
 * shows the current choice ("Gasolio · Self"): it says which stations are on
 * the map. Tapping it opens [FuelChoiceSheet].
 */
@Composable
fun FuelChoiceButton(choice: FuelChoice, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier
            .padding(horizontal = 8.dp)
            .defaultMinSize(minHeight = 48.dp)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.fuel_selector_action), onClick = onClick),
        color = floatingSurfaceColor(),
        shape = MaterialTheme.shapes.extraLarge,
        shadowElevation = 2.dp,
    ) {
        Row(
            Modifier.padding(start = 12.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(painterResource(R.drawable.ic_local_gas_station), contentDescription = null, modifier = Modifier.size(20.dp))
            Text(choiceLabel(choice), style = MaterialTheme.typography.titleSmall)
            Icon(painterResource(R.drawable.ic_expand_more), contentDescription = null, modifier = Modifier.size(20.dp))
        }
    }
}

/**
 * The fuel choice in one place: fuel, self/served (petrol and diesel only) and
 * what the marker colours mean. A choice applies at once; the map updates
 * behind the sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FuelChoiceSheet(choice: FuelChoice, onChoiceChange: (FuelChoice) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 16.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PanelTitle(R.string.fuel_panel_title)
            FuelChoicePanel(choice, onChoiceChange)
            PanelTitle(R.string.legend_title, Modifier.padding(top = 8.dp))
            PriceLegend(bandCents = legendBandCents(choice.fuel))
        }
    }
}

/**
 * The choice itself: a tile per fuel and, for petrol and diesel, Self/Servito
 * (a note for the others, in the same height, so the tiles don't jump). Used
 * by [FuelChoiceSheet] and by the tutorial's second page.
 */
@Composable
internal fun FuelChoicePanel(choice: FuelChoice, onChoiceChange: (FuelChoice) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val kinds = FuelChoice.SELECTABLE
            val tileWidth = (maxWidth - TILE_GAP * (kinds.size - 1)) / kinds.size
            val labelSize = uniformLabelSize(
                labels = kinds.map { stringResource(fuelLabel(it)) },
                width = tileWidth - (TILE_LABEL_PADDING + TILE_BORDER) * 2,
            )
            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(TILE_GAP)) {
                kinds.forEach { kind ->
                    FuelTile(
                        kind = kind,
                        selected = choice.fuel == kind,
                        labelSize = labelSize,
                        onClick = { onChoiceChange(choice.copy(fuel = kind)) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        // Same height either way, so the chips above don't jump when the fuel changes.
        Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
            if (choice.modeApplies) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    val modes = ServiceMode.entries
                    modes.forEachIndexed { index, mode ->
                        SegmentedButton(
                            selected = choice.mode == mode,
                            onClick = { onChoiceChange(choice.copy(mode = mode)) },
                            shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                        ) {
                            Text(stringResource(if (mode == ServiceMode.SELF) R.string.mode_self else R.string.mode_served))
                        }
                    }
                }
            } else {
                Text(
                    stringResource(R.string.mode_not_applicable),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * One fuel: a pump in the fuel's colour ([fuelColor], only used here) with its
 * name below. The selected tile has a thick outline, a tinted background and a
 * check mark, so it stands out without relying on colour.
 */
@Composable
private fun FuelTile(kind: FuelKind, selected: Boolean, labelSize: TextUnit, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        color = if (selected) colors.secondaryContainer else Color.Transparent,
        border = if (selected) BorderStroke(TILE_BORDER, colors.primary) else BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Box {
            Column(
                Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    painterResource(R.drawable.ic_local_gas_station),
                    contentDescription = null,
                    tint = fuelColor(kind, dark = isSystemInDarkTheme()),
                    modifier = Modifier.size(32.dp),
                )
                Text(
                    stringResource(fuelLabel(kind)),
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = labelSize),
                    color = if (selected) colors.onSecondaryContainer else colors.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = TILE_LABEL_PADDING),
                )
            }
            if (selected) {
                Icon(
                    painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    tint = colors.onPrimary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(18.dp)
                        .background(colors.primary, CircleShape)
                        .padding(2.dp),
                )
            }
        }
    }
}

/**
 * One text size for all tile labels: the largest, from labelLarge down to
 * [MIN_LABEL_SIZE], at which the longest label fits [width]. All tiles look
 * alike at every font scale and in every language.
 */
@Composable
private fun uniformLabelSize(labels: List<String>, width: Dp): TextUnit {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val widthPx = with(LocalDensity.current) { width.roundToPx() }
    return remember(labels, widthPx, style, measurer) {
        var size = style.fontSize.value
        while (size > MIN_LABEL_SIZE.value) {
            val fits = labels.all { label ->
                measurer.measure(label, style.copy(fontSize = size.sp), maxLines = 1, softWrap = false).size.width <= widthPx
            }
            if (fits) break
            size -= 0.5f
        }
        size.coerceAtLeast(MIN_LABEL_SIZE.value).sp
    }
}

private val TILE_GAP = 8.dp
private val TILE_BORDER = 2.dp
private val TILE_LABEL_PADDING = 4.dp
private val MIN_LABEL_SIZE = 10.sp

@Composable
private fun PanelTitle(@StringRes title: Int, modifier: Modifier = Modifier) {
    Text(
        stringResource(title),
        style = MaterialTheme.typography.titleMedium,
        modifier = modifier.semantics { heading() },
    )
}

/** The legend's band for [kind]: how many cents from the local typical price count as cheap or expensive. */
internal fun legendBandCents(kind: FuelKind): Int = PriceRanking.THRESHOLDS.getValue(kind).bandMilli / 10

/** Localized fuel name for the selector (the standard product of each type). */
fun fuelLabel(kind: FuelKind): Int = when (kind) {
    FuelKind.PETROL -> R.string.fuel_petrol
    FuelKind.DIESEL -> R.string.fuel_diesel
    FuelKind.LPG -> R.string.fuel_lpg
    FuelKind.CNG -> R.string.fuel_cng
    FuelKind.LNG -> R.string.fuel_lng
    FuelKind.OTHER -> R.string.fuel_other
}

/** Every price class, in the order the legend lists them. */
private val ALL_CLASSES = listOf(PriceClass.CHEAP, PriceClass.AVERAGE, PriceClass.EXPENSIVE, PriceClass.TO_VERIFY, PriceClass.NOT_COMPARED)

/**
 * What the marker shapes and colours mean (the same icons as on the map), in
 * words: [classes] (all of them in the fuel panel, a few in the tutorial).
 */
@Composable
internal fun PriceLegend(bandCents: Int, classes: List<PriceClass> = ALL_CLASSES) {
    val density = LocalDensity.current.density
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        classes.forEach { priceClass ->
            val (label, detail) = when (priceClass) {
                PriceClass.CHEAP -> R.string.legend_cheap to pluralStringResource(R.plurals.legend_cheap_detail, bandCents, bandCents)
                PriceClass.AVERAGE -> R.string.legend_average to pluralStringResource(R.plurals.legend_average_detail, bandCents, bandCents)
                PriceClass.EXPENSIVE -> R.string.legend_expensive to pluralStringResource(R.plurals.legend_expensive_detail, bandCents, bandCents)
                PriceClass.TO_VERIFY -> R.string.legend_to_verify to stringResource(R.string.legend_to_verify_detail)
                PriceClass.NOT_COMPARED -> R.string.legend_not_compared to stringResource(R.string.legend_not_compared_detail)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val icon = remember(priceClass, density) { StationIcons.draw(priceClass, density).asImageBitmap() }
                Image(icon, contentDescription = null, modifier = Modifier.size(24.dp))
                Column {
                    Text(stringResource(label), style = MaterialTheme.typography.bodyLarge)
                    Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
