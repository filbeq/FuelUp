package io.github.filbeq.fuelup.ui.map

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.filbeq.fuelup.R
import io.github.filbeq.fuelup.data.LoadProgress
import io.github.filbeq.fuelup.ui.theme.floatingSurfaceColor

/**
 * Whether the first-run card takes the date pill's place: no prices on screen,
 * and past the start-up's cache read (which stays a "Loading…" pill, so a
 * normal start never flashes the card).
 */
fun showsFirstRunCard(state: MapUiState): Boolean =
    state.snapshot == null && state.status in FIRST_RUN_STATUSES

private val FIRST_RUN_STATUSES = setOf(DataStatus.Loading, DataStatus.Offline, DataStatus.Failed, DataStatus.UpdateRequired)

/**
 * The first download, in the date pill's place (issue #19): "Downloading
 * prices… 42%" over a bar, then "Preparing prices…", or what went wrong with
 * Retry. One short line; the bar's own semantics give the percentage to
 * TalkBack, which hears the line when its text changes, not every percent.
 */
@Composable
fun FirstRunCard(state: MapUiState, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val loading = state.status == DataStatus.Loading
    val canRetry = state.status == DataStatus.Offline || state.status == DataStatus.Failed
    val percent = (state.progress as? LoadProgress.Downloading)?.percent
    val text = when (state.status) {
        DataStatus.Offline -> R.string.error_no_connection
        DataStatus.Failed -> R.string.error_download_failed
        DataStatus.UpdateRequired -> R.string.status_update_required
        else -> if (state.progress == LoadProgress.Preparing) R.string.status_preparing else R.string.status_loading
    }

    Surface(
        // At least as tall as the fuel button beside it.
        modifier = modifier.padding(8.dp).heightIn(min = 48.dp),
        color = floatingSurfaceColor(),
        shape = MaterialTheme.shapes.medium,
        shadowElevation = 2.dp,
    ) {
        Column(
            Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = if (canRetry) 0.dp else 8.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // The same node in every state, so TalkBack announces each change.
                Text(
                    stringResource(text),
                    style = MaterialTheme.typography.bodyMedium,
                    // Errors keep Material's red: there are no prices to confuse it with.
                    color = if (loading) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (loading && percent != null) {
                    Text(
                        stringResource(R.string.download_percent, percent),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
            }
            if (loading) {
                val bar = Modifier.fillMaxWidth().padding(top = 8.dp)
                if (percent != null) {
                    LinearProgressIndicator(progress = { percent / 100f }, modifier = bar)
                } else {
                    LinearProgressIndicator(modifier = bar)
                }
            }
            // Under the text, not beside it: the card can be narrow (beside the fuel
            // button, large font), and the text needs all its width.
            if (canRetry) {
                TextButton(onClick = onRetry, modifier = Modifier.align(Alignment.End)) {
                    Text(stringResource(R.string.action_retry))
                }
            }
        }
    }
}
