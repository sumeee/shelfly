package xyz.stignarnia.dataRemote.trakt.model

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class TraktIds(
  val trakt: Long?,
  val tmdb: Long?,
)

@JsonClass(generateAdapter = true)
data class TraktAirs(
  val day: String?,
  val time: String?,
  val timezone: String?,
)

@JsonClass(generateAdapter = true)
data class TraktShow(
  val ids: TraktIds?,
  val airs: TraktAirs?,
)

/**
 * [first_aired] is an ISO 8601 UTC timestamp, or null when Trakt does not know when the episode aired.
 */
@JsonClass(generateAdapter = true)
data class TraktEpisode(
  val season: Int?,
  val number: Int?,
  val first_aired: String?,
  val ids: TraktIds?,
)

@JsonClass(generateAdapter = true)
data class TraktSeason(
  val number: Int?,
  val episodes: List<TraktEpisode>?,
)

/**
 * An ID lookup result.
 * Which of the fields is set depends on the requested type, and an episode result carries its [show] as well.
 */
@JsonClass(generateAdapter = true)
data class TraktSearchResult(
  val type: String?,
  val show: TraktShow?,
  val episode: TraktEpisode?,
)
