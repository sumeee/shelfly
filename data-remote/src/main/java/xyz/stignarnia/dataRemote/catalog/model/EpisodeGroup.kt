package xyz.stignarnia.dataRemote.catalog.model

/**
 * A show's episode group as listed, without its episodes.
 */
data class EpisodeGroupSummary(
  val id: String,
  val name: String,
  val type: Int?,
  val episodeCount: Int,
)

/**
 * An episode group, which arranges a show's episodes into seasons other than the standard ones.
 */
data class EpisodeGroup(
  val id: String,
  val name: String,
  val seasons: List<EpisodeGroupSeason>,
)

/**
 * [order] is the season's position in the group, starting at 0, and is the number the season is read under.
 */
data class EpisodeGroupSeason(
  val order: Int,
  val name: String,
  val episodes: List<EpisodeGroupEpisode>,
)

/**
 * [order] is the episode's position in its season, starting at 0.
 */
data class EpisodeGroupEpisode(
  val tmdbId: Long,
  val order: Int,
)
