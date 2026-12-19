package nl.vanvrouwerff.iptv.ui.categories

import androidx.annotation.DrawableRes
import nl.vanvrouwerff.iptv.R
import nl.vanvrouwerff.iptv.data.AdultContent

/** [focusY] is how far down the picture its subject sits (0..1), so a low strip still shows it. */
internal data class Genre(@DrawableRes val art: Int, val focusY: Float)

/** Picks an atmospheric picture from the words in a category name (Dutch, English, German, French). */
internal object GenreArt {
    private val rules: List<Pair<Genre, List<String>>> = listOf(
        Genre(R.drawable.genre_sport, 0.65f) to listOf("sport", "voetbal", "football", "soccer", "eredivisie", "espn", "formule", "formula", "f1", "ufc", "tennis", "golf", "bundesliga", "nba", "nfl"),
        Genre(R.drawable.genre_news, 0.35f) to listOf("nieuws", "news", "nachrichten", "info", "actualiteit", "business"),
        Genre(R.drawable.genre_kids, 0.4f) to listOf("kids", "kinder", "kind", "jeugd", "children", "enfant", "familie", "family", "animatie", "animation", "cartoon", "anime", "tekenfilm"),
        Genre(R.drawable.genre_documentary, 0.4f) to listOf("docu", "documentaire", "documentary", "doku", "geschiedenis", "history", "educatie", "discovery"),
        Genre(R.drawable.genre_horror, 0.27f) to listOf("horror", "grusel", "mysterie", "mystery", "bovennatuurlijk"),
        Genre(R.drawable.genre_crime, 0.2f) to listOf("crime", "misdaad", "krimi", "thriller", "detective", "noir", "politie"),
        Genre(R.drawable.genre_scifi, 0.42f) to listOf("scifi", "science", "fantasy", "space", "avontuur", "adventure"),
        Genre(R.drawable.genre_comedy, 0.3f) to listOf("comedy", "komedie", "komödie", "humor", "cabaret", "standup", "theater", "entertainment", "amusement", "show"),
        Genre(R.drawable.genre_music, 0.45f) to listOf("muziek", "music", "musik", "concert", "radio", "hits", "mtv"),
        Genre(R.drawable.genre_action, 0.5f) to listOf("actie", "action", "oorlog", "war", "western", "auto", "motor"),
        Genre(R.drawable.genre_nature, 0.3f) to listOf("natuur", "nature", "natur", "reizen", "travel", "outdoor", "wildlife", "dieren", "animal"),
        Genre(R.drawable.genre_drama, 0.7f) to listOf("drama", "romantiek", "romance", "romantisch", "romantic", "kerst", "christmas"),
    )

    fun of(category: String?): Genre? {
        if (category == null || AdultContent.isAdultCategory(category)) return null
        val words = category.lowercase().replace("sci-fi", "scifi").split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        return rules.firstOrNull { (_, keys) ->
            words.any { word -> keys.any { key -> word == key || (key.length >= 5 && word.startsWith(key)) } }
        }?.first
    }
}
