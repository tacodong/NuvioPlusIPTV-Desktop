package com.nuvio.app.features.auth

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.nuvio.app.core.auth.DesktopAccountRelaunch
import com.nuvio.app.core.storage.DesktopStorage
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal actual fun PlatformAccountSwitcher(modifier: Modifier, signingIn: Boolean) {
    val accounts = DesktopStorage.accounts
    val index by accounts.state.collectAsState()
    val restarting by DesktopAccountRelaunch.requested.collectAsState()
    var showMenu by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val showList = index.accounts.any { it.id != accounts.currentId }
    if (signingIn && !showList) return

    fun changeAccount(change: () -> Unit) {
        showMenu = false
        failed = runCatching(change).isFailure
    }

    Box(modifier) {
        TextButton(
            enabled = !restarting,
            onClick = {
                if (showList) showMenu = true else changeAccount { accounts.add { DesktopAccountRelaunch.request() } }
            },
        ) {
            Text(stringResource(if (showList) Res.string.desktop_account_switch else Res.string.desktop_account_add_another))
        }
        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            for (account in index.accounts) {
                val current = account.id == accounts.currentId
                val label = account.email ?: stringResource(Res.string.desktop_account_no_email, account.userId)
                DropdownMenuItem(
                    text = { Text(if (current) stringResource(Res.string.desktop_account_current, label) else label) },
                    enabled = !current && !restarting,
                    onClick = { changeAccount { accounts.switchTo(account.id) { DesktopAccountRelaunch.request() } } },
                )
            }
            if (!signingIn) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.desktop_account_add)) },
                    enabled = !restarting,
                    onClick = { changeAccount { accounts.add { DesktopAccountRelaunch.request() } } },
                )
            }
        }
    }
    if (failed) {
        Text(
            text = stringResource(Res.string.desktop_account_switch_failed),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = modifier,
        )
    }
}
