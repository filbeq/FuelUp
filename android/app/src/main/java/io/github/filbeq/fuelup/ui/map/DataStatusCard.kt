package io.github.filbeq.fuelup.ui.map

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.filbeq.fuelup.R
import io.github.filbeq.fuelup.data.DataDateLabel
import io.github.filbeq.fuelup.ui.theme.floatingSurfaceColor
import java.time.Instant

/**
 * Small card over the map: the data date ("Prezzi di ieri", or "Prezzi di
 * mar 06/10" when older, see [DataDateLabel]) with "update
 * delayed" under it when the data is older than it should be by now, and, when
 * relevant, "Loading…" at start-up and offline / error / "update the app"
 * messages over the saved prices. Without prices, past the start-up, the
 * [FirstRunCard] takes its place.
 */
@Composable
fun DataStatusCard(state: MapUiState, modifier: Modifier = Modifier) {
    val snapshot = state.snapshot
    val loading = state.status == DataStatus.ReadingCache || state.status == DataStatus.Loading
    // Short texts: they wrap beside the fuel button on a narrow phone (see
    // MapTopControls, which also counts on the longest word here).
    val message: Int? = when (state.status) {
        DataStatus.ReadingCache -> if (snapshot == null) R.string.status_reading_cache else null
        DataStatus.Loading, DataStatus.Ready -> null
        DataStatus.Offline -> R.string.status_offline
        DataStatus.Failed -> R.string.status_update_failed
        DataStatus.UpdateRequired -> R.string.status_update_required
    }
    val isError = state.status == DataStatus.UpdateRequired
    val now = rememberDataDateClock()
    val label = snapshot?.let { DataDateLabel.of(pricesAtDate(it.meta.pricesAt), now) }

    PillSurface(modifier) {
        // Flows: beside a long date on a narrow phone, the spinner goes under it
        // (in a Row it would be left with no width).
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val centred = Modifier.align(Alignment.CenterVertically)
            if (snapshot != null) {
                DataDateTitle(snapshot.meta.pricesAt, now, centred)
            }
            if (loading) {
                CircularProgressIndicator(centred.size(16.dp), strokeWidth = 2.dp)
            }
            if (snapshot == null && message != null && loading) {
                Text(stringResource(message), centred, style = MaterialTheme.typography.bodyMedium)
            }
        }
        // Older than what should exist by now: said plainly, not as an error.
        if (message == null && label?.late == true) {
            Text(
                stringResource(R.string.status_update_late),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (message != null && !loading) {
            Text(
                stringResource(message),
                style = MaterialTheme.typography.bodyMedium,
                color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Just the data date ("Prezzi di ieri"), as the pill shows it: the tutorial
 * draws it with an example date.
 */
@Composable
fun DataDatePill(pricesAt: String, now: Instant, modifier: Modifier = Modifier) {
    PillSurface(modifier) {
        DataDateTitle(pricesAt, now)
    }
}

@Composable
private fun DataDateTitle(pricesAt: String, now: Instant, modifier: Modifier = Modifier) {
    Text(dataDateText(pricesAt, now, inSentence = false), modifier, style = MaterialTheme.typography.titleSmall)
}

/** The pill's card: the floating surface, at least as tall as the buttons beside it. */
@Composable
private fun PillSurface(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.padding(8.dp).widthIn(max = 480.dp).heightIn(min = 48.dp),
        color = floatingSurfaceColor(),
        shape = MaterialTheme.shapes.medium,
        shadowElevation = 2.dp,
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.Center, content = content)
    }
}
