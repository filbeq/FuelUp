package io.github.filbeq.fuelup.ui.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import io.github.filbeq.fuelup.R
import io.github.filbeq.fuelup.data.AppReleases
import io.github.filbeq.fuelup.data.AppVersion
import io.github.filbeq.fuelup.ui.map.DataStatus
import io.github.filbeq.fuelup.ui.map.MapUiState
import io.github.filbeq.fuelup.ui.map.NearMeState
import io.github.filbeq.fuelup.ui.map.NearMeStatus

/**
 * "New version available", once per version (issue #7). A dialog rather than a
 * card: it takes no room in the map's layout, so nothing moves, whatever sheet
 * or panel is open. Back is "Not now"; a tap beside it does nothing, since a
 * tap meant for the map would lose the only notice.
 */
@Composable
fun UpdateNotice(version: AppVersion, onDownload: () -> Unit, onNotNow: () -> Unit) {
    AlertDialog(
        onDismissRequest = onNotNow,
        title = { Text(stringResource(R.string.update_title)) },
        text = { Text(stringResource(R.string.update_version, version.toString())) },
        confirmButton = { TextButton(onClick = onDownload) { Text(stringResource(R.string.action_download)) } },
        dismissButton = { TextButton(onClick = onNotNow) { Text(stringResource(R.string.action_not_now)) } },
        properties = DialogProperties(dismissOnClickOutside = false),
    )
}

/**
 * Whether the notice may come up over the map now: nothing else has the user's
 * attention, and no first download is running. A failed download doesn't hold
 * it back: when the data needs a newer app, the update is the cure.
 */
fun mayShowUpdateNotice(
    data: MapUiState,
    nearMe: NearMeState,
    /** Settings, About or the tutorial is on top. */
    covered: Boolean,
    searchOpen: Boolean,
    fuelPanelOpen: Boolean,
    stationSelected: Boolean,
): Boolean {
    // ReadingCache too: until it ends, the app doesn't know whether it has prices.
    val firstDownload = data.snapshot == null && (data.status == DataStatus.ReadingCache || data.status == DataStatus.Loading)
    // Locating, or why there is no position.
    val nearMeMessage = nearMe.open && nearMe.status != NearMeStatus.Located
    return !firstDownload && !nearMeMessage && !covered && !searchOpen && !fuelPanelOpen && !stationSelected
}

/** Opens [version]'s release page in the browser; the APK is downloaded and installed from there, not by the app. */
fun openReleasePage(context: Context, version: AppVersion) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, AppReleases.pageUrl(version).toUri()))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, R.string.error_no_browser, Toast.LENGTH_SHORT).show()
    }
}
