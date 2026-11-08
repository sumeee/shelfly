package xyz.stignarnia.repository

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import timber.log.Timber
import xyz.stignarnia.common.extensions.nowUtc
import xyz.stignarnia.common.extensions.nowUtcMillis
import xyz.stignarnia.common.extensions.toMillis
import xyz.stignarnia.common.extensions.toUtcZone
import xyz.stignarnia.dataLocal.database.model.EpisodesSyncLog
import xyz.stignarnia.dataLocal.sources.EpisodesLocalDataSource
import xyz.stignarnia.dataLocal.sources.EpisodesSyncLogLocalDataSource
import xyz.stignarnia.dataLocal.sources.SeasonsLocalDataSource
import xyz.stignarnia.dataLocal.utilities.TransactionsProvider
import xyz.stignarnia.repository.mappers.Mappers
import xyz.stignarnia.repository.shows.ShowsRepository
import xyz.stignarnia.repository.trakt.TraktAirTimesProvider
import xyz.stignarnia.uiModel.Episode
import xyz.stignarnia.uiModel.EpisodeBundle
import xyz.stignarnia.uiModel.IdTmdb
import xyz.stignarnia.uiModel.Season
import xyz.stignarnia.uiModel.SeasonBundle
import xyz.stignarnia.uiModel.Show
import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Singleton
import xyz.stignarnia.dataLocal.database.model.Episode as EpisodeDb
import xyz.stignarnia.dataLocal.database.model.Season as SeasonDb

@Singleton
class EpisodesManager
  @Inject
  constructor(
    private val showsRepository: ShowsRepository,
    private val episodesLocalSource: EpisodesLocalDataSource,
    private val seasonsLocalSource: SeasonsLocalDataSource,
    private val syncLogLocalSource: EpisodesSyncLogLocalDataSource,
    private val transactions: TransactionsProvider,
    private val mappers: Mappers,
    private val traktAirTimesProvider: TraktAirTimesProvider,
  ) {
    suspend fun getWatchedSeasonsIds(show: Show) = seasonsLocalSource.getAllWatchedIdsForShows(listOf(show.tmdbId))

    suspend fun getWatchedEpisodesIds(show: Show) = episodesLocalSource.getAllWatchedIdsForShows(listOf(show.tmdbId))

    suspend fun setSeasonWatched(
      seasonBundle: SeasonBundle,
      customDate: ZonedDateTime?,
    ): List<Episode> {
      val date = customDate?.toUtcZone() ?: nowUtc()
      val added = mutableListOf<EpisodeDb>()
      transactions.withTransaction {
        val (season, show) = seasonBundle

        val dbSeason = mappers.season.toDatabase(season, show.ids.tmdb, true)
        val localSeason = seasonsLocalSource.getById(season.ids.tmdb.id)
        if (localSeason == null) {
          seasonsLocalSource.upsert(listOf(dbSeason))
        }

        // A stored episode is only flagged, so a watch action never rewrites a column it does not own.
        // Only an episode with no row yet is built from the screen's data.
        val localById = episodesLocalSource.getAllForSeason(season.ids.tmdb.id).associateBy { it.idTmdb }
        val toFlag = mutableListOf<Long>()
        val toInsert = mutableListOf<EpisodeDb>()
        season.episodes
          .filterNot { localById[it.ids.tmdb.id]?.isWatched == true }
          .forEach { ep ->
            val local = localById[ep.ids.tmdb.id]
            if (local != null) {
              toFlag.add(local.idTmdb)
              added.add(local.copy(isWatched = true, lastExportedAt = null, lastWatchedAt = date))
            } else {
              val dbEpisode = mappers.episode.toDatabase(ep, season, show.ids.tmdb, true, null, date)
              toInsert.add(dbEpisode)
              added.add(dbEpisode)
            }
          }

        episodesLocalSource.upsert(toInsert)
        episodesLocalSource.setWatched(toFlag, date.toMillis())
        seasonsLocalSource.update(listOf(dbSeason))
        showsRepository.myShows.updateWatchedAt(show.tmdbId, date.toMillis())
      }
      return added.map { mappers.episode.fromDatabase(it) }
    }

    suspend fun setSeasonUnwatched(seasonBundle: SeasonBundle) {
      transactions.withTransaction {
        val (season, show) = seasonBundle

        val dbSeason = mappers.season.toDatabase(season, show.ids.tmdb, false)
        val watchedEpisodes = episodesLocalSource.getAllForSeason(season.ids.tmdb.id).filter { it.isWatched }

        val isShowFollowed = showsRepository.myShows.load(show.ids.tmdb) != null

        when {
          isShowFollowed -> {
            episodesLocalSource.setUnwatched(watchedEpisodes.map { it.idTmdb })
            seasonsLocalSource.update(listOf(dbSeason))
          }

          else -> {
            episodesLocalSource.delete(watchedEpisodes)
            seasonsLocalSource.delete(listOf(dbSeason))
          }
        }
      }
    }

    suspend fun setEpisodeWatched(
      episodeId: Long,
      seasonId: Long,
      showId: IdTmdb,
      customDate: ZonedDateTime?,
    ) {
      val episodeDb = episodesLocalSource.getAllForSeason(seasonId).find { it.idTmdb == episodeId }!!
      val seasonDb = seasonsLocalSource.getById(seasonId)!!
      val show = showsRepository.myShows.load(showId)!!
      setEpisodeWatched(
        episodeBundle =
          EpisodeBundle(
            episode = mappers.episode.fromDatabase(episodeDb),
            season = mappers.season.fromDatabase(seasonDb),
            show = show,
          ),
        customDate = customDate,
      )
    }

    suspend fun setEpisodeWatched(
      episodeBundle: EpisodeBundle,
      customDate: ZonedDateTime?,
    ) {
      transactions.withTransaction {
        val (episode, season, show) = episodeBundle
        val date = customDate?.toUtcZone() ?: nowUtc()

        val dbSeason = mappers.season.toDatabase(season, show.ids.tmdb, false)

        val localSeason = seasonsLocalSource.getById(season.ids.tmdb.id)
        if (localSeason == null) {
          seasonsLocalSource.upsert(listOf(dbSeason))
        }

        val localEpisode = episodesLocalSource.getById(show.tmdbId, episode.ids.tmdb.id)
        if (localEpisode != null) {
          episodesLocalSource.setWatched(listOf(localEpisode.idTmdb), date.toMillis())
        } else {
          episodesLocalSource.upsert(listOf(mappers.episode.toDatabase(episode, season, show.ids.tmdb, true, null, date)))
        }
        showsRepository.myShows.updateWatchedAt(show.tmdbId, date.toMillis())
        onEpisodeSet(season, show)
      }
    }

    suspend fun setEpisodeUnwatched(episodeBundle: EpisodeBundle) {
      transactions.withTransaction {
        val (episode, season, show) = episodeBundle

        val isShowFollowed = showsRepository.myShows.load(show.ids.tmdb) != null
        val localEpisode = episodesLocalSource.getById(show.tmdbId, episode.ids.tmdb.id)

        when {
          !isShowFollowed -> {
            localEpisode?.let { episodesLocalSource.delete(listOf(it)) }
          }

          localEpisode != null -> {
            episodesLocalSource.setUnwatched(listOf(localEpisode.idTmdb))
          }

          else -> {
            episodesLocalSource.upsert(listOf(mappers.episode.toDatabase(episode, season, show.ids.tmdb, false, null, null)))
          }
        }

        onEpisodeSet(season, show)
      }
    }

    suspend fun setAllUnwatched(
      showId: IdTmdb,
      skipSpecials: Boolean = false,
    ) {
      transactions.withTransaction {
        val watchedEpisodes = episodesLocalSource.getAllByShowId(showId.id)
        val watchedSeasons = seasonsLocalSource.getAllByShowId(showId.id)

        val unwatchedIds =
          watchedEpisodes
            .filter { if (skipSpecials) it.seasonNumber > 0 else true }
            .map { it.idTmdb }
        val updateSeasons =
          watchedSeasons
            .filter { if (skipSpecials) it.seasonNumber > 0 else true }
            .map { it.copy(isWatched = false) }

        episodesLocalSource.setUnwatched(unwatchedIds)
        seasonsLocalSource.update(updateSeasons)
      }
    }

    /**
     * Seasons and episodes fetched from TMDB only know the air date.
     * This puts back the air times Trakt supplied, which live in the database, so a screen showing fresh TMDB data prints the same time as one showing stored data.
     * A show without stored times, such as one the user does not follow, is looked up on Trakt instead.
     */
    suspend fun withStoredAirTimes(
      showTmdbId: Long,
      seasons: List<Season>,
    ): List<Season> {
      val stored = storedAirTimes(showTmdbId)
      if (stored.isEmpty()) {
        return traktAirTimesProvider.load(showTmdbId)?.apply(seasons) ?: seasons
      }
      return seasons.map { season ->
        season.copy(episodes = season.episodes.map { it.withAirTime(stored[it.ids.tmdb.id]) })
      }
    }

    suspend fun withStoredAirTime(
      showTmdbId: Long,
      episode: Episode,
    ): Episode {
      val stored = storedAirTimes(showTmdbId)
      if (stored.isEmpty()) {
        return traktAirTimesProvider.load(showTmdbId)?.apply(episode) ?: episode
      }
      return episode.withAirTime(stored[episode.ids.tmdb.id])
    }

    private suspend fun storedAirTimes(showTmdbId: Long) =
      episodesLocalSource
        .getAllByShowId(showTmdbId)
        .filter { it.hasAirTime }
        .associateBy { it.idTmdb }

    private fun Episode.withAirTime(stored: EpisodeDb?) =
      when (stored) {
        null -> this
        else -> copy(firstAired = stored.firstAired, hasAirTime = true)
      }

    suspend fun invalidateSeasons(
      show: Show,
      remoteSeasons: List<Season>,
    ) {
      if (remoteSeasons.isEmpty()) {
        return
      }
      coroutineScope {
        // Awaited separately rather than through awaitAll, which erases two different element types to List<Any> and needs an unchecked cast to get them back.
        val localSeasonsAsync = async { seasonsLocalSource.getAllByShowId(show.tmdbId) }
        val localEpisodesAsync = async { episodesLocalSource.getAllByShowId(show.tmdbId) }
        val localSeasons = localSeasonsAsync.await()
        val localEpisodes = localEpisodesAsync.await()

        val seasonsToAdd = mutableListOf<SeasonDb>()
        val episodesToAdd = mutableListOf<EpisodeDb>()

        val remoteIds = remoteSeasons.flatMap { season -> season.episodes.map { it.ids.tmdb.id } }.toSet()
        val matcher = LocalEpisodeMatcher(localEpisodes, remoteIds)

        remoteSeasons.forEach { remoteSeason ->
          var isAnyEpisodeUnwatched = false

          remoteSeason.episodes.forEach { remoteEpisode ->
            val episodeDb =
              mappers.episode
                .toDatabase(
                  episode = remoteEpisode,
                  season = remoteSeason,
                  showId = show.ids.tmdb,
                  isWatched = false,
                  lastExportedAt = null,
                  lastWatchedAt = null,
                ).carryingOverLocalState(matcher.find(remoteEpisode))

            if (!episodeDb.isWatched) {
              isAnyEpisodeUnwatched = true
            }
            episodesToAdd.add(episodeDb)
          }

          val seasonDb =
            mappers.season.toDatabase(
              season = remoteSeason,
              showId = show.ids.tmdb,
              isWatched = !isAnyEpisodeUnwatched,
            )
          seasonsToAdd.add(seasonDb)
        }

        transactions.withTransaction {
          episodesLocalSource.deleteAllForShow(show.tmdbId)
          seasonsLocalSource.deleteAllForShow(show.tmdbId)

          seasonsLocalSource.upsert(seasonsToAdd)
          episodesLocalSource.upsertChunked(episodesToAdd)

          syncLogLocalSource.upsert(EpisodesSyncLog(show.tmdbId, nowUtcMillis()))
        }

        Timber.d("Episodes updated: ${episodesToAdd.size} Seasons updated: ${seasonsToAdd.size}")
      }
    }

    private suspend fun onEpisodeSet(
      season: Season,
      show: Show,
    ) {
      val localEpisodes = episodesLocalSource.getAllForSeason(season.ids.tmdb.id)
      val isWatched = localEpisodes.count { it.isWatched } == season.episodeCount
      val dbSeason = mappers.season.toDatabase(season, show.ids.tmdb, isWatched)
      seasonsLocalSource.update(listOf(dbSeason))
    }
  }
