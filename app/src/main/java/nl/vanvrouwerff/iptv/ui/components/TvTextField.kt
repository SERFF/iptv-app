package nl.vanvrouwerff.iptv.ui.components

import android.view.KeyEvent
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import nl.vanvrouwerff.iptv.ui.theme.IptvPalette

/**
 * Text field that behaves on a TV: walking past it with the D-pad only highlights it; OK opens
 * the on-screen keyboard. ▲▼ always leave the field, ◄► once the cursor is at the edge, also
 * with remotes that Android sees as a virtual keyboard (HDMI-CEC, phone apps), where a stock
 * field keeps the focus trapped. A physical keyboard can type straight away.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    password: Boolean = false,
    imeAction: ImeAction = ImeAction.Done,
    startEditing: Boolean = false,
    onDone: () -> Unit = {},
) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var focused by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(startEditing) }
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    if (field.text != value) field = TextFieldValue(value, TextRange(value.length))

    LaunchedEffect(editing, focused) {
        if (editing && focused) keyboard?.show() else if (focused) keyboard?.hide()
    }

    OutlinedTextField(
        value = field,
        onValueChange = {
            field = it
            if (it.text != value) onValueChange(it.text)
        },
        readOnly = !editing,
        singleLine = true,
        label = { Text(label) },
        supportingText = supportingText?.let { { Text(it) } },
        leadingIcon = leadingIcon,
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (password) KeyboardType.Password else keyboardType,
            capitalization = capitalization,
            autoCorrect = false,
            imeAction = imeAction,
        ),
        keyboardActions = KeyboardActions(
            onAny = {
                editing = false
                onDone()
            },
        ),
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = IptvPalette.TextPrimary,
            unfocusedBorderColor = IptvPalette.Outline,
            focusedLabelColor = IptvPalette.TextPrimary,
            unfocusedLabelColor = IptvPalette.TextSecondary,
            focusedContainerColor = IptvPalette.SurfaceElevated,
            unfocusedContainerColor = IptvPalette.SurfaceLift,
            focusedTextColor = IptvPalette.TextPrimary,
            unfocusedTextColor = IptvPalette.TextPrimary,
            cursorColor = IptvPalette.Accent,
            focusedSupportingTextColor = IptvPalette.TextSecondary,
            unfocusedSupportingTextColor = IptvPalette.TextTertiary,
        ),
        modifier = modifier
            .onFocusChanged {
                // Also called once before the field gets the focus: startEditing must survive that.
                if (focused && !it.isFocused) editing = false
                focused = it.isFocused
            }
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                val down = native.action == KeyEvent.ACTION_DOWN
                when (native.keyCode) {
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        if (down) focusManager.moveFocus(FocusDirection.Up)
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (down) focusManager.moveFocus(FocusDirection.Down)
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT ->
                        if (editing && field.selection.start > 0) false
                        else { if (down) focusManager.moveFocus(FocusDirection.Left); true }
                    KeyEvent.KEYCODE_DPAD_RIGHT ->
                        if (editing && field.selection.end < field.text.length) false
                        else { if (down) focusManager.moveFocus(FocusDirection.Right); true }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER ->
                        if (!editing) {
                            if (!down) editing = true
                            true
                        } else if (native.keyCode == KeyEvent.KEYCODE_DPAD_CENTER) {
                            if (!down) keyboard?.show()
                            true
                        } else {
                            if (!down) {
                                editing = false
                                onDone()
                            }
                            true
                        }
                    KeyEvent.KEYCODE_DEL -> {
                        if (isStrayKeyboardKey(editing, native.flags)) {
                            true
                        } else if (!editing && down) {
                            editing = true
                            onValueChange(value.dropLast(1))
                            true
                        } else false
                    }
                    else -> {
                        val typed = native.unicodeChar
                        if (isStrayKeyboardKey(editing, native.flags)) {
                            true
                        } else if (!editing && down && typed > 31) {
                            editing = true
                            onValueChange(value + typed.toChar())
                            true
                        } else false
                    }
                }
            },
    )
}

/**
 * The on-screen keyboard only has business with a field that is being edited. When it closes
 * while a key is still held, it can go on repeating that key: a stuck backspace emptied the
 * search as soon as the focus passed the field.
 */
internal fun isStrayKeyboardKey(editing: Boolean, keyFlags: Int): Boolean =
    !editing && keyFlags and KeyEvent.FLAG_SOFT_KEYBOARD != 0
