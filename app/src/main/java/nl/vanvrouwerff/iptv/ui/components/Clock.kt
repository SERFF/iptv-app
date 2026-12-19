package nl.vanvrouwerff.iptv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val MINUTE_MS = 60_000L

fun clockTime(ms: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))

/** The time of day as "20:30", changing on the minute. */
@Composable
fun rememberClock(): State<String> = produceState(clockTime(System.currentTimeMillis())) {
    while (true) {
        value = clockTime(System.currentTimeMillis())
        delay(MINUTE_MS - System.currentTimeMillis() % MINUTE_MS + 50)
    }
}
