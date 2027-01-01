package nl.vanvrouwerff.iptv.data.xtream

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonTransformingSerializer

/**
 * PHP-based panels send `[]` instead of `{}` or `null` when an object is empty. Treat anything
 * that isn't an object as an empty one, so a single episode without info can't fail the series.
 */
internal abstract class EmptyArrayAsObject<T : Any>(serializer: KSerializer<T>) :
    JsonTransformingSerializer<T>(serializer) {
    override fun transformDeserialize(element: JsonElement): JsonElement =
        element as? JsonObject ?: JsonObject(emptyMap())
}

internal object LenientEpisodeInfo : EmptyArrayAsObject<XtreamEpisodeInfo>(XtreamEpisodeInfo.serializer())
internal object LenientVodInfo : EmptyArrayAsObject<XtreamVodInfoMeta>(XtreamVodInfoMeta.serializer())
internal object LenientVodMovieData : EmptyArrayAsObject<XtreamVodMovieData>(XtreamVodMovieData.serializer())
internal object LenientSeriesInfo : EmptyArrayAsObject<XtreamSeriesInfoMeta>(XtreamSeriesInfoMeta.serializer())

@Serializable
data class XtreamCategory(
    @SerialName("category_id") val categoryId: JsonElement? = null,
    @SerialName("category_name") val categoryName: String = "",
)

@Serializable
data class XtreamLiveStream(
    @SerialName("stream_id") val streamId: JsonElement? = null,
    val name: String = "",
    @SerialName("stream_icon") val streamIcon: String? = null,
    @SerialName("epg_channel_id") val epgChannelId: String? = null,
    @SerialName("category_id") val categoryId: JsonElement? = null,
    @SerialName("tv_archive") val tvArchive: JsonElement? = null,
    @SerialName("tv_archive_duration") val tvArchiveDuration: JsonElement? = null,
)

@Serializable
data class XtreamVodStream(
    @SerialName("stream_id") val streamId: JsonElement? = null,
    val name: String = "",
    @SerialName("stream_icon") val streamIcon: String? = null,
    @SerialName("category_id") val categoryId: JsonElement? = null,
    @SerialName("container_extension") val containerExtension: String? = null,
    val rating: JsonElement? = null,
    @SerialName("rating_5based") val rating5: JsonElement? = null,
    val added: JsonElement? = null,
)

@Serializable
data class XtreamSeries(
    @SerialName("series_id") val seriesId: JsonElement? = null,
    val name: String = "",
    val cover: String? = null,
    @SerialName("category_id") val categoryId: JsonElement? = null,
    val rating: JsonElement? = null,
    @SerialName("rating_5based") val rating5: JsonElement? = null,
    @SerialName("last_modified") val lastModified: JsonElement? = null,
)

@Serializable
data class XtreamSeriesInfoResponse(
    @Serializable(with = LenientSeriesInfo::class) val info: XtreamSeriesInfoMeta? = null,
    val seasons: List<XtreamSeason> = emptyList(),
    // Providers return this either as `{"1": [...], "2": [...]}` (JsonObject) or as
    // `[]` when empty. Keep as JsonElement and decode per-season in the repo layer.
    val episodes: JsonElement? = null,
)

@Serializable
data class XtreamSeriesInfoMeta(
    val name: String? = null,
    val cover: String? = null,
    val plot: String? = null,
    val cast: String? = null,
    val director: String? = null,
    val genre: String? = null,
    @SerialName("releaseDate") val releaseDate: String? = null,
    @SerialName("backdrop_path") val backdropPath: JsonElement? = null,
    val rating: String? = null,
)

@Serializable
data class XtreamSeason(
    @SerialName("season_number") val seasonNumber: JsonElement? = null,
    val name: String? = null,
    val cover: String? = null,
    @SerialName("episode_count") val episodeCount: JsonElement? = null,
    @SerialName("air_date") val airDate: String? = null,
)

@Serializable
data class XtreamEpisode(
    val id: JsonElement? = null,
    @SerialName("episode_num") val episodeNum: JsonElement? = null,
    val title: String? = null,
    @SerialName("container_extension") val containerExtension: String? = null,
    @Serializable(with = LenientEpisodeInfo::class) val info: XtreamEpisodeInfo? = null,
)

@Serializable
data class XtreamEpisodeInfo(
    @SerialName("duration_secs") val durationSecs: Long? = null,
    val duration: String? = null,
    val plot: String? = null,
    @SerialName("movie_image") val movieImage: String? = null,
    @SerialName("air_date") val airDate: String? = null,
    // Alternate spelling used by some Xtream providers.
    @SerialName("releasedate") val releaseDate: String? = null,
)

@Serializable
data class XtreamVodInfoResponse(
    @Serializable(with = LenientVodInfo::class) val info: XtreamVodInfoMeta? = null,
    @SerialName("movie_data") @Serializable(with = LenientVodMovieData::class)
    val movieData: XtreamVodMovieData? = null,
)

@Serializable
data class XtreamVodInfoMeta(
    val name: String? = null,
    val plot: String? = null,
    val cast: String? = null,
    val director: String? = null,
    val genre: String? = null,
    @SerialName("releasedate") val releaseDate: String? = null,
    val rating: String? = null,
    @SerialName("movie_image") val movieImage: String? = null,
    @SerialName("cover_big") val coverBig: String? = null,
    @SerialName("backdrop_path") val backdropPath: JsonElement? = null,
    @SerialName("duration_secs") val durationSecs: Long? = null,
    val duration: String? = null,
    @SerialName("youtube_trailer") val youtubeTrailer: String? = null,
    val country: String? = null,
)

@Serializable
data class XtreamVodMovieData(
    @SerialName("stream_id") val streamId: JsonElement? = null,
    val name: String? = null,
    @SerialName("container_extension") val containerExtension: String? = null,
)
