package xyz.stignarnia.dataLocal.sources

import xyz.stignarnia.dataLocal.database.model.GroupingSeason
import xyz.stignarnia.dataLocal.database.model.ShowGrouping

interface ShowGroupingsLocalDataSource {
  suspend fun getAll(): List<ShowGrouping>

  suspend fun getByShow(showTmdbId: Long): ShowGrouping?

  suspend fun upsert(grouping: ShowGrouping)

  suspend fun getSeasons(showTmdbId: Long): List<GroupingSeason>

  /**
   * Swaps every season name of a show for [seasons] in one step, so a reader never sees a mix of the old and the new.
   */
  suspend fun replaceSeasons(
    showTmdbId: Long,
    seasons: List<GroupingSeason>,
  )

  /**
   * Forgets a show's grouping and its season names.
   * For a show whose local data is gone entirely: while any of its episodes remain, they still carry alternative numbers that only make sense with this state.
   */
  suspend fun deleteForShow(showTmdbId: Long)
}
