package com.nuvio.app.features.auth

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nuvio.app.controller.ControllerFocusZone
import com.nuvio.app.controller.controllerFocusable
import com.nuvio.app.core.auth.DesktopAccountRelaunch
import com.nuvio.app.core.storage.DesktopAccounts
import com.nuvio.app.core.storage.DesktopStorage
import com.nuvio.app.core.storage.SavedDesktopAccount
import com.nuvio.app.core.ui.nuvio
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal actual fun PlatformAccountSwitcher(modifier: Modifier, signingIn: Boolean) {
    DesktopAccountSwitcher(modifier, signingIn = signingIn)
}

@Composable
internal actual fun PlatformProfilePickerAccountSwitcher(modifier: Modifier, enabled: Boolean) {
    DesktopAccountSwitcher(modifier, profilePicker = true, enabled = enabled)
}

@Composable
private fun DesktopAccountSwitcher(
    modifier: Modifier,
    signingIn: Boolean = false,
    profilePicker: Boolean = false,
    enabled: Boolean = true,
) {
    val accounts = DesktopStorage.accounts
    val index by accounts.state.collectAsState()
    val restarting by DesktopAccountRelaunch.requested.collectAsState()
    var showMenu by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val currentAccount = index.accounts.firstOrNull { it.id == accounts.currentId }
    val showList = index.accounts.any { it.id != accounts.currentId } || (profilePicker && currentAccount != null)
    if (signingIn && !showList) return
    val canChange = enabled && !restarting
    val action = stringResource(if (showList) Res.string.desktop_account_switch else Res.string.desktop_account_add_another)
    val label = if (profilePicker && currentAccount != null) {
        stringResource(Res.string.desktop_account_signed_in_action, savedAccountLabel(currentAccount), action)
    } else {
        action
    }

    fun changeAccount(change: () -> Unit) {
        showMenu = false
        failed = runCatching(change).isFailure
    }

    Box(modifier) {
        TextButton(
            enabled = canChange,
            onClick = {
                if (showList) showMenu = true else changeAccount { accounts.addAndRelaunch() }
            },
        ) {
            if (profilePicker) {
                Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                Text(label)
            }
        }
        DropdownMenu(expanded = showMenu && canChange, onDismissRequest = { showMenu = false }) {
            for (account in index.accounts) {
                val current = account.id == accounts.currentId
                val accountLabel = savedAccountLabel(account)
                DropdownMenuItem(
                    text = { Text(if (current) stringResource(Res.string.desktop_account_current, accountLabel) else accountLabel) },
                    enabled = !current && canChange,
                    onClick = { changeAccount { accounts.switchAndRelaunch(account.id) } },
                )
            }
            if (!signingIn) {
                DropdownMenuItem(
                    text = {
                        Text(stringResource(if (profilePicker) Res.string.desktop_account_add_another else Res.string.desktop_account_add))
                    },
                    enabled = canChange,
                    onClick = { changeAccount { accounts.addAndRelaunch() } },
                )
            }
        }
    }
    if (failed) AccountSwitchError(modifier)
}

@Composable
internal actual fun PlatformSidebarAccountSwitcher() {
    val accounts = DesktopStorage.accounts
    val index by accounts.state.collectAsState()
    val restarting by DesktopAccountRelaunch.requested.collectAsState()
    var failed by remember { mutableStateOf(false) }

    fun changeAccount(change: () -> Unit) {
        failed = runCatching(change).isFailure
    }

    Column(Modifier.fillMaxWidth()) {
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            color = MaterialTheme.nuvio.colors.borderDefault,
        )
        for (account in index.accounts) {
            if (account.id == accounts.currentId) continue
            SidebarAccountRow(
                id = "sidebar_account_${account.id}",
                label = savedAccountLabel(account),
                enabled = !restarting,
                onClick = { changeAccount { accounts.switchAndRelaunch(account.id) } },
            )
        }
        SidebarAccountRow(
            id = "sidebar_account_add",
            label = stringResource(Res.string.desktop_account_add),
            enabled = !restarting,
            onClick = { changeAccount { accounts.addAndRelaunch() } },
        )
        if (failed) AccountSwitchError(Modifier.padding(horizontal = 8.dp))
    }
}

@Composable
private fun SidebarAccountRow(id: String, label: String, enabled: Boolean, onClick: () -> Unit) {
    val tokens = MaterialTheme.nuvio
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 32.dp)
            .clip(tokens.shapes.compactCard)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .controllerFocusable(
                id = id,
                zone = ControllerFocusZone.Overlay,
                groupKey = "profile_switcher",
                enabled = enabled,
                selectLabel = label,
                onSelect = onClick,
            )
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = tokens.colors.textMuted.copy(alpha = if (enabled) 1f else 0.5f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun savedAccountLabel(account: SavedDesktopAccount): String =
    account.email ?: stringResource(Res.string.desktop_account_no_email, account.userId)

@Composable
private fun AccountSwitchError(modifier: Modifier) {
    Text(
        text = stringResource(Res.string.desktop_account_switch_failed),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = modifier,
    )
}

private fun DesktopAccounts.switchAndRelaunch(id: String) = switchTo(id) { DesktopAccountRelaunch.request() }

private fun DesktopAccounts.addAndRelaunch() = add { DesktopAccountRelaunch.request() }
