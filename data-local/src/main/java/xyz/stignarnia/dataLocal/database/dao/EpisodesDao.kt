
package xyz.stignarnia.dataLocal.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy.Companion.REPLACE
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import xyz.stignarnia.dataLocal.database.model.Episode
import xyz.stignarnia.dataLocal.database.model.EpisodeAltNumbers
import xyz.stignarnia.dataLocal.database.model.EpisodeEffective
import xyz.stignarnia.dataLocal.sources.EpisodesLocalDataSource

// Every episode next to the numbers its show is read under.
private const val EFFECTIVE = "episodes e JOIN episodes_effective v ON v.id_tmdb = e.id_tmdb"

@Dao
interface EpisodesDao : EpisodesLocalDataSource {
  @Insert(onConflict = REPLACE)
  override suspend fun upsert(episodes: List<Episode>)

  @Transaction
  override suspend fun upsertChunked(items: List<Episode>) {
    val chunks = items.chunked(500)
    chunks.forEach { chunk -> upsert(chunk) }
  }

  @Transaction
  override suspend fun setWatched(
    episodesIds: List<Long>,
    watchedAt: Long,
  ) {
    episodesIds.chunked(500).forEach { chunk -> setWatchedChunk(chunk, watchedAt) }
  }

  @Query("UPDATE episodes SET is_watched = 1, last_watched_at = :watchedAt, last_exported_at = NULL WHERE id_tmdb IN (:episodesIds)")
  suspend fun setWatchedChunk(
    episodesIds: List<Long>,
    watchedAt: Long,
  )

  @Transaction
  override suspend fun setUnwatched(episodesIds: List<Long>) {
    episodesIds.chunked(500).forEach { chunk -> setUnwatchedChunk(chunk) }
  }

  @Query("UPDATE episodes SET is_watched = 0, last_watched_at = NULL, last_exported_at = NULL WHERE id_tmdb IN (:episodesIds)")
  suspend fun setUnwatchedChunk(episodesIds: List<Long>)

  @Update(entity = Episode::class)
  override suspend fun updateAltNumbers(items: List<EpisodeAltNumbers>)

  @Query("UPDATE episodes SET alt_season_number = NULL, alt_episode_number = NULL WHERE id_show_tmdb = :showTmdbId")
  override suspend fun clearAltNumbers(showTmdbId: Long)

  @Query("SELECT COUNT(*) FROM episodes WHERE id_show_tmdb = :showTmdbId")
  override suspend fun countForShow(showTmdbId: Long): Int

  @Query("SELECT * FROM episodes_effective WHERE id_show_tmdb = :showTmdbId")
  override suspend fun getEffectiveNumbers(showTmdbId: Long): List<EpisodeEffective>

  @Query("SELECT * FROM episodes WHERE id_show_tmdb = :showTmdbId AND id_tmdb = :episodeTmdbId")
  override suspend fun getById(
    showTmdbId: Long,
    episodeTmdbId: Long,
  ): Episode?

  @Query(
    "SELECT EXISTS(SELECT 1 FROM episodes WHERE id_show_tmdb = :showTmdbId AND id_tmdb = :episodeTmdbId AND is_watched = 1)",
  )
  override suspend fun isEpisodeWatched(
    showTmdbId: Long,
    episodeTmdbId: Long,
  ): Boolean

  @Query("SELECT * FROM episodes WHERE id_tmdb IN(:episodesIds)")
  override suspend fun getAll(episodesIds: List<Long>): List<Episode>

  @Query("SELECT * FROM episodes WHERE id_season = :seasonTmdbId")
  override suspend fun getAllForSeason(seasonTmdbId: Long): List<Episode>

  @Query("SELECT * FROM episodes WHERE id_show_tmdb = :showTmdbId")
  override suspend fun getAllByShowId(showTmdbId: Long): List<Episode>

  @Query("SELECT * FROM episodes WHERE id_show_tmdb = :showTmdbId AND season_number = :seasonNumber")
  override suspend fun getAllByShowId(
    showTmdbId: Long,
    seasonNumber: Int,
  ): List<Episode>

  @Transaction
  override suspend fun getAllByShowsIds(showTmdbIds: List<Long>): List<Episode> {
    val result = mutableListOf<Episode>()
    val chunks = showTmdbIds.chunked(50)
    chunks.forEach { chunk ->
      result += getAllByShowsIdsChunk(chunk)
    }
    return result
  }

  @Transaction
  @Query("SELECT * FROM episodes WHERE id_show_tmdb IN (:showTmdbIds)")
  override suspend fun getAllByShowsIdsChunk(showTmdbIds: List<Long>): List<Episode>

  // Progress reads the numbers through episodes_effective, so a show using its alternative grouping is ordered and counted by that grouping.
  // "eff_season != 0" keeps meaning "not a special", and also drops an episode the chosen group does not list, whose effective numbers are null.
  @Query(
    "SELECT e.* FROM $EFFECTIVE WHERE e.id_show_tmdb = :showTmdbId AND e.is_watched = 0 AND v.eff_season != 0 " +
      "AND e.first_aired <= :toTime ORDER BY v.eff_season ASC, v.eff_episode ASC LIMIT 1",
  )
  override suspend fun getFirstUnwatched(
    showTmdbId: Long,
    toTime: Long,
  ): Episode?

  @Query(
    "SELECT e.* FROM $EFFECTIVE WHERE e.id_show_tmdb = :showTmdbId AND e.is_watched = 0 AND v.eff_season != 0 " +
      "AND e.first_aired > :fromTime AND e.first_aired <= :toTime ORDER BY v.eff_season ASC, v.eff_episode ASC LIMIT 1",
  )
  override suspend fun getFirstUnwatched(
    showTmdbId: Long,
    fromTime: Long,
    toTime: Long,
  ): Episode?

  // The episode to continue from is named by id, because the caller cannot know which numbering the show is read in.
  @Query(
    "SELECT e.* FROM $EFFECTIVE JOIN episodes_effective r ON r.id_tmdb = :afterEpisodeTmdbId " +
      "WHERE e.id_show_tmdb = :showTmdbId AND e.is_watched = 0 AND v.eff_season != 0 " +
      "AND ((v.eff_season * 10000) + v.eff_episode) > ((r.eff_season * 10000) + r.eff_episode) " +
      "AND e.first_aired <= :toTime " +
      "ORDER BY v.eff_season ASC, v.eff_episode ASC LIMIT 1",
  )
  override suspend fun getFirstUnwatchedAfterEpisode(
    showTmdbId: Long,
    afterEpisodeTmdbId: Long,
    toTime: Long,
  ): Episode?

  @Query(
    "SELECT e.* FROM $EFFECTIVE WHERE e.id_show_tmdb = :showTmdbId AND e.is_watched = 1 AND v.eff_season != 0 " +
      "ORDER BY e.last_watched_at DESC LIMIT 1",
  )
  override suspend fun getLastWatched(showTmdbId: Long): Episode?

  @Query(
    "SELECT COUNT(e.id_tmdb) FROM $EFFECTIVE WHERE e.id_show_tmdb = :showTmdbId AND e.first_aired < :toTime AND v.eff_season != 0",
  )
  override suspend fun getTotalCount(
    showTmdbId: Long,
    toTime: Long,
  ): Int

  @Query("SELECT COUNT(e.id_tmdb) FROM $EFFECTIVE WHERE e.id_show_tmdb = :showTmdbId AND v.eff_season != 0")
  override suspend fun getTotalCount(showTmdbId: Long): Int

  @Query(
    "SELECT COUNT(e.id_tmdb) FROM $EFFECTIVE WHERE e.id_show_tmdb = :showTmdbId AND e.is_watched = 1 " +
      "AND e.first_aired < :toTime AND v.eff_season != 0",
  )
  override suspend fun getWatchedCount(
    showTmdbId: Long,
    toTime: Long,
  ): Int

  @Query("SELECT COUNT(e.id_tmdb) FROM $EFFECTIVE WHERE e.id_show_tmdb = :showTmdbId AND e.is_watched = 1 AND v.eff_season != 0")
  override suspend fun getWatchedCount(showTmdbId: Long): Int

  @Query("SELECT * FROM episodes WHERE is_watched = 1")
  override suspend fun getAllWatched(): List<Episode>

  @Query("SELECT * FROM episodes WHERE id_show_tmdb IN(:showsIds) AND is_watched = 1")
  override suspend fun getAllWatchedForShows(showsIds: List<Long>): List<Episode>

  @Query(
    "SELECT * FROM episodes WHERE id_show_tmdb IN(:showsIds) AND is_watched = 1 AND last_watched_at NOT NULL AND last_watched_at >= :fromTime AND last_watched_at <= :toTime",
  )
  override suspend fun getAllWatchedForShows(
    showsIds: List<Long>,
    fromTime: Long,
    toTime: Long,
  ): List<Episode>

  @Query("SELECT id_tmdb FROM episodes WHERE id_show_tmdb IN(:showsIds) AND is_watched = 1")
  override suspend fun getAllWatchedIdsForShows(showsIds: List<Long>): List<Long>

  @Transaction
  override suspend fun updateIsExported(
    episodesIds: List<Long>,
    exportedAt: Long,
  ) {
    episodesIds.forEach {
      updateIsExported(it, exportedAt)
    }
  }

  @Query("UPDATE episodes SET last_exported_at = :exportedAt WHERE id_tmdb = :episodeId")
  suspend fun updateIsExported(
    episodeId: Long,
    exportedAt: Long,
  )

  @Query("DELETE FROM episodes WHERE id_show_tmdb = :showTmdbId AND is_watched = 0")
  override suspend fun deleteAllUnwatchedForShow(showTmdbId: Long)

  @Query("DELETE FROM episodes WHERE id_show_tmdb = :showTmdbId")
  override suspend fun deleteAllForShow(showTmdbId: Long)

  @Delete
  override suspend fun delete(items: List<Episode>)
}
