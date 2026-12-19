package nl.vanvrouwerff.iptv.ui.profilepicker

import nl.vanvrouwerff.iptv.ui.components.ProfileAvatar
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import nl.vanvrouwerff.iptv.R
import nl.vanvrouwerff.iptv.data.db.ProfileEntity
import nl.vanvrouwerff.iptv.ui.components.AppButton
import nl.vanvrouwerff.iptv.ui.components.EnterTransition
import nl.vanvrouwerff.iptv.ui.components.Motion
import nl.vanvrouwerff.iptv.ui.parental.PinPrompt
import nl.vanvrouwerff.iptv.ui.theme.IptvPalette
import nl.vanvrouwerff.iptv.ui.theme.avatarTextColor
import nl.vanvrouwerff.iptv.ui.theme.tvFocus

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfilePickerScreen(
    onPicked: () -> Unit,
    onManageProfiles: () -> Unit = {},
    vm: ProfilePickerViewModel = viewModel(),
) {
    val profiles by vm.profiles.collectAsState()
    val activeId by vm.activeProfileId.collectAsState()
    val locked by vm.needsPin.collectAsState()
    var pendingProfile by remember { mutableStateOf<ProfileEntity?>(null) }
    val firstFocus = remember { FocusRequester() }
    val initial = profiles.firstOrNull { it.id == activeId } ?: profiles.firstOrNull()
    LaunchedEffect(initial?.id, pendingProfile == null) {
        if (initial != null && pendingProfile == null) {
            androidx.compose.runtime.withFrameNanos { }
            runCatching { firstFocus.requestFocus() }
        }
    }
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.profile_picker_title),
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.ExtraBold),
                color = IptvPalette.TextPrimary,
            )
            Spacer(Modifier.height(36.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(24.dp),
                maxItemsInEachRow = 5,
            ) {
                profiles.forEachIndexed { i, profile ->
                    EnterTransition(offsetY = (24 + 14 * i).dp, durationMs = Motion.SLOW) {
                        ProfileTile(
                            profile = profile,
                            locked = locked && profile.id != activeId,
                            modifier = if (profile.id == initial?.id) Modifier.focusRequester(firstFocus) else Modifier,
                            onClick = {
                                if (locked && profile.id != activeId) pendingProfile = profile
                                else vm.onProfileSelected(profile, onPicked)
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.height(32.dp))
            AppButton(
                text = stringResource(R.string.profiles_manage),
                icon = Icons.Filled.Edit,
                onClick = onManageProfiles,
            )
        }
        pendingProfile?.let { target ->
            PinPrompt(
                onUnlocked = {
                    pendingProfile = null
                    vm.onProfileSelected(target, onPicked)
                },
                onCancel = { pendingProfile = null },
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ProfileTile(profile: ProfileEntity, locked: Boolean, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(140.dp)) {
        Surface(
            onClick = onClick,
            shape = ClickableSurfaceDefaults.shape(CircleShape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color(profile.colorArgb),
                contentColor = avatarTextColor(Color(profile.colorArgb)),
                focusedContainerColor = Color(profile.colorArgb),
                focusedContentColor = avatarTextColor(Color(profile.colorArgb)),
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
            modifier = modifier
                .size(120.dp)
                .onFocusChanged { focused = it.isFocused }
                .tvFocus(focused, CircleShape, 1.12f),
        ) {
            ProfileAvatar(profile.avatarEmoji, profile.name, letterSize = if (profile.avatarEmoji != null) 56.sp else 48.sp)
            if (locked) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 8.dp)
                        .size(26.dp)
                        .background(IptvPalette.BackgroundDeep.copy(alpha = 0.8f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Lock, stringResource(R.string.profile_locked), Modifier.size(15.dp), tint = Color.White)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = profile.name,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (focused) IptvPalette.TextPrimary else IptvPalette.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}
