package xyz.stignarnia.dataLocal.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import xyz.stignarnia.dataLocal.database.model.GroupingSeason
import xyz.stignarnia.dataLocal.database.model.ShowGrouping
import xyz.stignarnia.dataLocal.sources.ShowGroupingsLocalDataSource

@Dao
interface ShowGroupingsDao : ShowGroupingsLocalDataSource {
  @Query("SELECT * FROM show_groupings")
  override suspend fun getAll(): List<ShowGrouping>

  @Query("SELECT * FROM show_groupings WHERE id_show_tmdb = :showTmdbId")
  override suspend fun getByShow(showTmdbId: Long): ShowGrouping?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  override suspend fun upsert(grouping: ShowGrouping)

  @Query("SELECT * FROM grouping_seasons WHERE id_show_tmdb = :showTmdbId ORDER BY alt_season_number")
  override suspend fun getSeasons(showTmdbId: Long): List<GroupingSeason>

  @Transaction
  override suspend fun replaceSeasons(
    showTmdbId: Long,
    seasons: List<GroupingSeason>,
  ) {
    deleteSeasons(showTmdbId)
    insertSeasons(seasons)
  }

  @Transaction
  override suspend fun deleteForShow(showTmdbId: Long) {
    deleteGrouping(showTmdbId)
    deleteSeasons(showTmdbId)
  }

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertSeasons(seasons: List<GroupingSeason>)

  @Query("DELETE FROM grouping_seasons WHERE id_show_tmdb = :showTmdbId")
  suspend fun deleteSeasons(showTmdbId: Long)

  @Query("DELETE FROM show_groupings WHERE id_show_tmdb = :showTmdbId")
  suspend fun deleteGrouping(showTmdbId: Long)
}
