package com.nuvio.app.features.livetv.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Sync
import androidx.compose.runtime.*
import com.nuvio.app.core.ui.DialogButton
import com.nuvio.app.core.ui.DialogButtonStyle
import com.nuvio.app.core.ui.DialogButtons
import com.nuvio.app.core.ui.DialogSurface
import com.nuvio.app.features.livetv.sync.SyncPart
import com.nuvio.app.features.livetv.sync.SyncParts
import com.nuvio.app.features.livetv.sync.TvRelay
import com.nuvio.app.features.settings.SettingsGroupDivider
import com.nuvio.app.features.settings.SettingsNavigationRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal actual fun TvRelayRow(isTablet: Boolean, available: Boolean, withLogins: (() -> Unit) -> Unit) {
    if (TvRelay.nativeSetup) return
    val status by TvRelay.status.collectAsState()
    val scope = rememberCoroutineScope()
    var preview by remember { mutableStateOf<TvRelay.Preview?>(null) }
    var checking by remember { mutableStateOf(false) }
    var manage by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    SettingsNavigationRow(
        title = "Sync from Android TV",
        description = when {
            checking -> "Checking your private relay…"
            status.enabled -> status.message ?: "On · Checks every 15 minutes while Desktop is open."
            else -> error ?: "Preview the Live TV setup from your private SSH relay."
        },
        icon = Icons.Filled.Sync,
        isTablet = isTablet,
        enabled = !checking && (status.enabled || available),
    ) {
        withLogins {
            if (status.enabled) manage = true else scope.launch {
                checking = true
                error = null
                try {
                    preview = TvRelay.preview()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    error = "Check your sign-in, the nuvio-tv-relay SSH connection and the TV’s phone backup screen."
                } finally {
                    checking = false
                }
            }
        }
    }
    SettingsGroupDivider(isTablet = isTablet)
    val snapshot = preview
    if (snapshot != null || manage) {
        val close = { preview = null; manage = false }
        DialogSurface(
            onDismissRequest = close,
            title = "Sync from Android TV",
            message = if (snapshot != null) {
                val info = snapshot
                "The relay has ${info.playlistCount} playlists and ${info.epgCount} guides. " +
                    (if (SyncParts.isOff(SyncPart.LOGINS)) "Playlists and logins are switched off here. " else "") +
                    "Every 15 minutes, Desktop combines enabled Live TV settings with yours and saves a recovery copy before changes. " +
                    "Your existing cloud sync choices still apply. Nothing is sent back to Android TV by the relay."
            } else "Stopping keeps the current setup on this computer. It leaves the relay and TVs alone.",
        ) {
            DialogButtons {
                DialogButton(text = "Cancel", onClick = close)
                if (snapshot != null) {
                    DialogButton(text = "Turn on", style = DialogButtonStyle.Primary, enabled = available,
                        onClick = { TvRelay.enable(snapshot); close() })
                } else {
                    DialogButton(text = "Stop sync", onClick = { TvRelay.stop(); close() })
                    DialogButton(text = "Sync now", style = DialogButtonStyle.Primary,
                        enabled = available && !status.busy, onClick = { TvRelay.refresh(); close() })
                }
            }
        }
    }
}
