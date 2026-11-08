
package xyz.stignarnia.dataLocal.sources

import xyz.stignarnia.dataLocal.database.model.Episode
import xyz.stignarnia.dataLocal.database.model.EpisodeAltNumbers
import xyz.stignarnia.dataLocal.database.model.EpisodeEffective

interface EpisodesLocalDataSource {
  suspend fun upsert(episodes: List<Episode>)

  suspend fun upsertChunked(items: List<Episode>)

  suspend fun updateIsExported(
    episodesIds: List<Long>,
    exportedAt: Long,
  )

  /**
   * Marks episodes watched without rewriting the rest of their rows, so no other column can be changed by a watch action.
   * An id with no row is ignored.
   */
  suspend fun setWatched(
    episodesIds: List<Long>,
    watchedAt: Long,
  )

  /**
   * The reverse of [setWatched]: clears the watched flag, the watch time and the export time.
   */
  suspend fun setUnwatched(episodesIds: List<Long>)

  /**
   * Stores alternative numbers on existing episodes and nothing else.
   * An id with no row is ignored.
   */
  suspend fun updateAltNumbers(items: List<EpisodeAltNumbers>)

  /**
   * Forgets every alternative number of a show, for when it goes back to the standard numbering.
   */
  suspend fun clearAltNumbers(showTmdbId: Long)

  /**
   * How many episodes of the show are stored, specials included.
   */
  suspend fun countForShow(showTmdbId: Long): Int

  suspend fun getEffectiveNumbers(showTmdbId: Long): List<EpisodeEffective>

  suspend fun isEpisodeWatched(
    showTmdbId: Long,
    episodeTmdbId: Long,
  ): Boolean

  suspend fun getById(
    showTmdbId: Long,
    episodeTmdbId: Long,
  ): Episode?

  suspend fun getAll(episodesIds: List<Long>): List<Episode>

  suspend fun getAllForSeason(seasonTmdbId: Long): List<Episode>

  suspend fun getAllByShowId(showTmdbId: Long): List<Episode>

  suspend fun getAllByShowId(
    showTmdbId: Long,
    seasonNumber: Int,
  ): List<Episode>

  suspend fun getAllByShowsIds(showTmdbIds: List<Long>): List<Episode>

  suspend fun getAllByShowsIdsChunk(showTmdbIds: List<Long>): List<Episode>

  suspend fun getFirstUnwatched(
    showTmdbId: Long,
    toTime: Long,
  ): Episode?

  suspend fun getFirstUnwatched(
    showTmdbId: Long,
    fromTime: Long,
    toTime: Long,
  ): Episode?

  /**
   * The first unwatched episode that comes after [afterEpisodeTmdbId] in the numbering the show is read in.
   * Null when there is none, or when the reference episode is not part of that numbering.
   */
  suspend fun getFirstUnwatchedAfterEpisode(
    showTmdbId: Long,
    afterEpisodeTmdbId: Long,
    toTime: Long,
  ): Episode?

  suspend fun getLastWatched(showTmdbId: Long): Episode?

  suspend fun getTotalCount(
    showTmdbId: Long,
    toTime: Long,
  ): Int

  suspend fun getTotalCount(showTmdbId: Long): Int

  suspend fun getWatchedCount(
    showTmdbId: Long,
    toTime: Long,
  ): Int

  suspend fun getWatchedCount(showTmdbId: Long): Int

  suspend fun getAllWatched(): List<Episode>

  suspend fun getAllWatchedForShows(showsIds: List<Long>): List<Episode>

  suspend fun getAllWatchedForShows(
    showsIds: List<Long>,
    fromTime: Long,
    toTime: Long,
  ): List<Episode>

  suspend fun getAllWatchedIdsForShows(showsIds: List<Long>): List<Long>

  suspend fun deleteAllUnwatchedForShow(showTmdbId: Long)

  suspend fun deleteAllForShow(showTmdbId: Long)

  suspend fun delete(items: List<Episode>)
}
