package nl.vanvrouwerff.iptv.ui.parental

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import kotlinx.coroutines.launch
import nl.vanvrouwerff.iptv.IptvApp
import nl.vanvrouwerff.iptv.R
import nl.vanvrouwerff.iptv.data.settings.PinResult
import nl.vanvrouwerff.iptv.ui.theme.FocusStyle
import nl.vanvrouwerff.iptv.ui.theme.IptvPalette
import nl.vanvrouwerff.iptv.ui.theme.tvFocus

const val PIN_LENGTH = 4

/** Asks for the parental PIN and calls [onUnlocked] once it is right. Too many misses lock it. */
@Composable
fun PinPrompt(onUnlocked: () -> Unit, onCancel: () -> Unit, title: String = stringResource(R.string.pin_enter)) {
    val settings = IptvApp.get().settings
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var attempts by remember { mutableIntStateOf(0) }
    var checking by remember { mutableStateOf(false) }
    PinPad(
        title = title,
        error = error,
        attempt = attempts,
        onComplete = { pin ->
            if (!checking) {
                checking = true
                scope.launch {
                    when (val result = settings.verifyPin(pin)) {
                        PinResult.Correct -> onUnlocked()
                        is PinResult.Wrong -> {
                            error = context.resources.getQuantityString(
                                R.plurals.pin_wrong_left, result.attemptsLeft, result.attemptsLeft,
                            )
                            attempts++
                        }
                        is PinResult.Locked -> {
                            val seconds = ((result.remainingMs + 999) / 1000).toInt()
                            error = if (seconds < 90) context.getString(R.string.pin_locked_seconds, seconds)
                            else context.getString(R.string.pin_locked_minutes, (seconds + 59) / 60)
                            attempts++
                        }
                    }
                    checking = false
                }
            }
        },
        onCancel = onCancel,
    )
}

/** Choose a new PIN: entered twice, so a slip on the remote can't lock the parent out. */
@Composable
fun NewPinPrompt(onChosen: (String) -> Unit, onCancel: () -> Unit) {
    var first by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempts by remember { mutableIntStateOf(0) }
    val mismatch = stringResource(R.string.pin_mismatch)
    PinPad(
        title = stringResource(if (first == null) R.string.pin_new else R.string.pin_repeat),
        error = error,
        attempt = attempts,
        onComplete = { pin ->
            when (first) {
                null -> {
                    first = pin
                    error = null
                }
                pin -> onChosen(pin)
                else -> {
                    first = null
                    error = mismatch
                    attempts++
                }
            }
        },
        onCancel = onCancel,
    )
}

/**
 * Four-digit PIN entry: an on-screen keypad plus the remote's number keys. Calls
 * [onComplete] once four digits are entered; the caller shows [error] and bumps [attempt],
 * which shakes the dots.
 */
@Composable
fun PinPad(
    title: String,
    error: String?,
    onComplete: (String) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    attempt: Int = 0,
) {
    val shake = remember { Animatable(0f) }
    LaunchedEffect(attempt) {
        if (attempt > 0) {
            shake.snapTo(0f)
            shake.animateTo(
                0f,
                keyframes {
                    durationMillis = 360
                    -14f at 50
                    12f at 120
                    -8f at 190
                    5f at 260
                },
            )
        }
    }
    var digits by remember { mutableStateOf("") }
    val firstKey = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstKey.requestFocus() } }
    BackHandler(onBack = onCancel)

    fun type(d: Char) {
        if (digits.length >= PIN_LENGTH) return
        digits += d
        if (digits.length == PIN_LENGTH) {
            val pin = digits
            digits = ""
            onComplete(pin)
        }
    }
    fun erase() {
        digits = digits.dropLast(1)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(IptvPalette.BackgroundDeep.copy(alpha = 0.92f))
            .onPreviewKeyEvent { event ->
                if (event.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                val code = event.nativeKeyEvent.keyCode
                when {
                    code in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> {
                        type('0' + (code - KeyEvent.KEYCODE_0)); true
                    }
                    code in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> {
                        type('0' + (code - KeyEvent.KEYCODE_NUMPAD_0)); true
                    }
                    code == KeyEvent.KEYCODE_DEL -> { erase(); true }
                    else -> false
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = IptvPalette.TextPrimary,
            )
            Spacer(Modifier.height(18.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.graphicsLayer { translationX = shake.value.dp.toPx() },
            ) {
                repeat(PIN_LENGTH) { i ->
                    val fill = animateFloatAsState(
                        targetValue = if (i < digits.length) 1f else 0f,
                        animationSpec = spring(dampingRatio = 0.55f, stiffness = 900f),
                        label = "pin-dot",
                    )
                    Box(Modifier.size(18.dp).border(2.dp, IptvPalette.TextSecondary, CircleShape)) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = fill.value
                                    scaleY = fill.value
                                }
                                .background(IptvPalette.Accent, CircleShape),
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = error ?: " ",
                style = MaterialTheme.typography.bodyMedium,
                color = IptvPalette.AccentSoft,
            )
            Spacer(Modifier.height(10.dp))
            val rows = listOf(listOf('1', '2', '3'), listOf('4', '5', '6'), listOf('7', '8', '9'), listOf(null, '0', '⌫'))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                rows.forEachIndexed { r, row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEachIndexed { c, key ->
                            if (key == null) {
                                Spacer(Modifier.size(72.dp))
                            } else {
                                PadKey(
                                    label = key.toString(),
                                    description = if (key == '⌫') stringResource(R.string.pin_erase) else null,
                                    modifier = if (r == 0 && c == 0) Modifier.focusRequester(firstKey) else Modifier,
                                    onClick = { if (key == '⌫') erase() else type(key) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PadKey(label: String, description: String?, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = IptvPalette.SurfaceElevated,
            contentColor = IptvPalette.TextPrimary,
            focusedContainerColor = FocusStyle.Fill,
            focusedContentColor = IptvPalette.TextPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = modifier
            .size(72.dp)
            .onFocusChanged { focused = it.isFocused }
            .tvFocus(focused, shape, FocusStyle.ChipScale),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (description != null) {
                Icon(Icons.AutoMirrored.Outlined.Backspace, contentDescription = description, modifier = Modifier.size(24.dp))
            } else {
                Text(text = label, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
            }
        }
    }
}
