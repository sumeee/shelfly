package xyz.stignarnia.dataLocal.database.model

import androidx.room.ColumnInfo

/**
 * The only columns a grouping refresh writes to an episode.
 *
 * Used as a partial entity, so storing alternative numbers cannot touch the standard numbers or the watch state.
 */
data class EpisodeAltNumbers(
  @ColumnInfo(name = "id_tmdb") val idTmdb: Long,
  @ColumnInfo(name = "alt_season_number") val altSeasonNumber: Int?,
  @ColumnInfo(name = "alt_episode_number") val altEpisodeNumber: Int?,
)
