package nl.vanvrouwerff.iptv.ui.wizard

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import nl.vanvrouwerff.iptv.R
import nl.vanvrouwerff.iptv.data.settings.PhoneSetupServer
import nl.vanvrouwerff.iptv.ui.components.AppButton
import nl.vanvrouwerff.iptv.ui.components.ButtonTone
import nl.vanvrouwerff.iptv.ui.components.EnterTransition
import nl.vanvrouwerff.iptv.ui.components.Motion
import nl.vanvrouwerff.iptv.ui.settings.PhoneSetupPanel
import nl.vanvrouwerff.iptv.ui.theme.IptvPalette

/**
 * First run: scan with the phone (by far the easiest), or type with the remote. Also when the
 * stored login can't be read any more ([loginLost]); everything else is still there then.
 */
@Composable
fun WelcomeScreen(loginLost: Boolean = false, onConfigure: () -> Unit) {
    // A form sent from the phone lands in Instellingen: go there so it can be tested/saved.
    val phoneSubmission by PhoneSetupServer.submission.collectAsState()
    val uploadedBackup by PhoneSetupServer.uploaded.collectAsState()
    LaunchedEffect(phoneSubmission, uploadedBackup) { if (phoneSubmission != null || uploadedBackup != null) onConfigure() }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        androidx.compose.runtime.withFrameNanos { }
        runCatching { focus.requestFocus() }
    }
    Row(
        modifier = Modifier.fillMaxSize().padding(horizontal = 72.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EnterTransition(modifier = Modifier.weight(1f), offsetY = 20.dp, durationMs = Motion.SLOW) {
            Column {
                Image(
                    painter = painterResource(R.drawable.ic_iptv_logo),
                    contentDescription = stringResource(R.string.app_name),
                    modifier = Modifier.size(width = 150.dp, height = 66.dp),
                )
                Spacer(Modifier.height(24.dp))
                Text(
                    text = stringResource(if (loginLost) R.string.wizard_login_lost_title else R.string.wizard_welcome_title),
                    style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.ExtraBold),
                    color = IptvPalette.TextPrimary,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(if (loginLost) R.string.wizard_login_lost_body else R.string.wizard_welcome_body),
                    style = MaterialTheme.typography.bodyLarge,
                    color = IptvPalette.TextSecondary,
                )
                Spacer(Modifier.height(32.dp))
                AppButton(
                    text = stringResource(R.string.wizard_configure),
                    icon = Icons.Filled.Keyboard,
                    tone = ButtonTone.Primary,
                    large = true,
                    onClick = onConfigure,
                    modifier = Modifier.focusRequester(focus),
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.wizard_keyboard_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = IptvPalette.TextTertiary,
                )
            }
        }
        Spacer(Modifier.width(64.dp))
        EnterTransition(offsetY = 44.dp, durationMs = Motion.SLOW) {
            PhoneSetupPanel(modifier = Modifier.width(264.dp), qrSize = 228.dp)
        }
    }
}
