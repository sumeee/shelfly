package xyz.stignarnia.dataRemote.tmdb.model

import com.squareup.moshi.JsonClass

/**
 * The episode groups of a show, as returned by /tv/{id}/episode_groups.
 */
@JsonClass(generateAdapter = true)
data class TmdbEpisodeGroupList(
  val results: List<TmdbEpisodeGroupSummary>?,
)

@JsonClass(generateAdapter = true)
data class TmdbEpisodeGroupSummary(
  val id: String?,
  val name: String?,
  val type: Int?,
  val episode_count: Int?,
  val group_count: Int?,
)

/**
 * One episode group with its groups and their episodes, as returned by /tv/episode_group/{id}.
 * A group is what the show's alternative seasons are made of, and its order is the season number.
 */
@JsonClass(generateAdapter = true)
data class TmdbEpisodeGroup(
  val id: String?,
  val name: String?,
  val type: Int?,
  val groups: List<TmdbEpisodeGroupSeason>?,
)

@JsonClass(generateAdapter = true)
data class TmdbEpisodeGroupSeason(
  val id: String?,
  val name: String?,
  val order: Int?,
  val episodes: List<TmdbEpisodeGroupEpisode>?,
)

/**
 * The season and episode number it also carries are the standard ones, which are not read: an episode is identified by its id, and the standard numbers come from the standard seasons.
 */
@JsonClass(generateAdapter = true)
data class TmdbEpisodeGroupEpisode(
  val id: Long?,
  val order: Int?,
)
