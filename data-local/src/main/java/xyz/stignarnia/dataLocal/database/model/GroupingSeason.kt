package xyz.stignarnia.dataLocal.database.model

import androidx.room.ColumnInfo
import androidx.room.Entity

/**
 * A season of the alternative numbering.
 *
 * It has no TMDB season id and is not a row of `seasons`: TMDB episode groups are identified by string ids, and whether such a season is watched is worked out from its episodes.
 * This only keeps what the episodes cannot, its name.
 */
@Entity(
  tableName = "grouping_seasons",
  primaryKeys = ["id_show_tmdb", "alt_season_number"],
)
data class GroupingSeason(
  @ColumnInfo(name = "id_show_tmdb") val idShowTmdb: Long,
  @ColumnInfo(name = "alt_season_number") val altSeasonNumber: Int,
  @ColumnInfo(name = "title", defaultValue = "") val title: String,
)
