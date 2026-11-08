package xyz.stignarnia.dataLocal.database.model

import androidx.room.ColumnInfo
import androidx.room.DatabaseView

/**
 * The season and episode number each episode is read under, given its show's grouping.
 *
 * A show using the alternative numbering reports the alternative numbers, and an episode the chosen group does not list reports null for both.
 * A comparison with null is never true, so such an episode drops out of every filter on these columns, progress counts included.
 * Every other show reports the standard numbers.
 *
 * Season 0 is the specials season in either numbering.
 *
 * Only keys and numbers are projected, so a query joins this to `episodes` and still gets whole [Episode] rows.
 */
@DatabaseView(
  viewName = "episodes_effective",
  value =
    "SELECT e.id_tmdb AS id_tmdb, e.id_show_tmdb AS id_show_tmdb, " +
      "CASE WHEN g.status = '${ShowGrouping.STATUS_ALT}' THEN e.alt_season_number ELSE e.season_number END AS eff_season, " +
      "CASE WHEN g.status = '${ShowGrouping.STATUS_ALT}' THEN e.alt_episode_number ELSE e.episode_number END AS eff_episode " +
      "FROM episodes e LEFT JOIN show_groupings g ON g.id_show_tmdb = e.id_show_tmdb",
)
data class EpisodeEffective(
  @ColumnInfo(name = "id_tmdb") val idTmdb: Long,
  @ColumnInfo(name = "id_show_tmdb") val idShowTmdb: Long,
  @ColumnInfo(name = "eff_season") val season: Int?,
  @ColumnInfo(name = "eff_episode") val episode: Int?,
)
