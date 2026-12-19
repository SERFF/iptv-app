package nl.vanvrouwerff.iptv.ui.components

import coil.compose.AsyncImage
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import nl.vanvrouwerff.iptv.R

/** Illustrated avatars. Stored in the profile's avatar column as "art:fox", next to plain emoji. */
object AvatarArt {
    private const val PREFIX = "art:"

    private val figures = linkedMapOf(
        "fox" to R.drawable.avatar_fox,
        "owl" to R.drawable.avatar_owl,
        "tiger" to R.drawable.avatar_tiger,
        "frog" to R.drawable.avatar_frog,
        "polarbear" to R.drawable.avatar_polarbear,
        "octopus" to R.drawable.avatar_octopus,
        "bear" to R.drawable.avatar_bear,
        "cat" to R.drawable.avatar_cat,
        "axolotl" to R.drawable.avatar_axolotl,
        "robot" to R.drawable.avatar_robot,
        "panda" to R.drawable.avatar_panda,
        "puppy" to R.drawable.avatar_puppy,
    )

    val choices: List<String> = figures.keys.map { PREFIX + it }

    @DrawableRes
    fun drawable(avatar: String?): Int? = avatar?.takeIf { it.startsWith(PREFIX) }?.let { figures[it.removePrefix(PREFIX)] }

    /** The first figure nobody has yet, so a new profile looks different from the others. */
    fun firstUnused(used: Collection<String?>): String = choices.firstOrNull { it !in used } ?: choices.first()
}

/** Fills its parent with the figure, or centres the emoji or first letter of [name] in it. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ProfileAvatar(avatar: String?, name: String, letterSize: TextUnit, modifier: Modifier = Modifier) {
    val art = AvatarArt.drawable(avatar)
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (art != null) {
            AsyncImage(
                model = art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.Medium,
                modifier = Modifier.fillMaxSize().clip(CircleShape),
            )
        } else {
            Text(
                text = avatar?.takeUnless { it.contains(':') } ?: name.take(1).uppercase(),
                fontSize = letterSize,
                fontWeight = FontWeight.Black,
            )
        }
    }
}
