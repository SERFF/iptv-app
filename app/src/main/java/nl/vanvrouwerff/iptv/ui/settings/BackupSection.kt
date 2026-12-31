package nl.vanvrouwerff.iptv.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import nl.vanvrouwerff.iptv.R
import nl.vanvrouwerff.iptv.data.backup.Backup
import nl.vanvrouwerff.iptv.data.settings.PhoneSetupServer
import nl.vanvrouwerff.iptv.ui.components.AppButton
import nl.vanvrouwerff.iptv.ui.components.ButtonTone
import nl.vanvrouwerff.iptv.ui.theme.IptvPalette
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The file goes to and from the phone; the TV only decides what is in it and asks before replacing anything. */
@Composable
internal fun BackupSection(state: SettingsUiState, vm: SettingsViewModel) {
    DisposableEffect(Unit) {
        PhoneSetupServer.backupMaker = vm::makeBackup
        onDispose {
            PhoneSetupServer.backupMaker = null
            PhoneSetupServer.dropUpload()
        }
    }
    // The buttons go away once pressed; without a new place the focus jumps to another section.
    val switchFocus = remember { FocusRequester() }
    val leaveButtons = { runCatching { switchFocus.requestFocus() } }
    Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            BodyText(stringResource(R.string.backup_body))
            SwitchRow(
                title = stringResource(R.string.backup_login_title),
                body = stringResource(R.string.backup_login_body),
                checked = state.backupWithLogin,
                modifier = Modifier.focusRequester(switchFocus),
                onToggle = { vm.setBackupWithLogin(!state.backupWithLogin) },
            )
            state.uploadedBackup?.let {
                ConfirmRestore(
                    backup = it,
                    onRestore = { leaveButtons(); vm.restoreBackup() },
                    onCancel = { leaveButtons(); PhoneSetupServer.dropUpload() },
                )
            }
            RestoreResult(state.restore)
        }
        PhoneSetupPanel(
            modifier = Modifier.width(196.dp),
            titleRes = R.string.backup_phone_title,
            offlineRes = R.string.backup_offline,
        )
    }
}

@Composable
private fun ConfirmRestore(backup: Backup, onRestore: () -> Unit, onCancel: () -> Unit) {
    // On the safe choice: the first press after sending the file must not replace anything.
    val cancelFocus = remember { FocusRequester() }
    LaunchedEffect(backup) {
        androidx.compose.runtime.withFrameNanos { }
        runCatching { cancelFocus.requestFocus() }
    }
    val date = remember(backup) {
        Instant.ofEpochMilli(backup.createdAt).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale("nl", "NL")))
    }
    Text(
        text = stringResource(
            R.string.backup_received,
            date,
            pluralStringResource(R.plurals.backup_profiles, backup.profiles.size, backup.profiles.size),
            pluralStringResource(R.plurals.backup_favorites, backup.favorites.size, backup.favorites.size),
        ),
        style = MaterialTheme.typography.titleSmall,
        color = IptvPalette.TextPrimary,
    )
    BodyText(stringResource(R.string.backup_replaces))
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        AppButton(stringResource(R.string.backup_cancel), onCancel, modifier = Modifier.focusRequester(cancelFocus))
        AppButton(stringResource(R.string.backup_restore), onRestore, tone = ButtonTone.Primary)
    }
}

@Composable
private fun RestoreResult(state: RestoreState?) {
    val text = when (state) {
        null -> return
        RestoreState.Busy -> R.string.backup_restoring
        RestoreState.Done -> R.string.backup_restored
        RestoreState.DoneWithoutSource -> R.string.backup_restored_no_source
        RestoreState.Failed -> R.string.backup_failed
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (state == RestoreState.Busy) Spinner()
        Text(
            stringResource(text),
            style = MaterialTheme.typography.bodyMedium,
            color = if (state == RestoreState.Failed) IptvPalette.AccentSoft else IptvPalette.TextPrimary,
        )
    }
}
