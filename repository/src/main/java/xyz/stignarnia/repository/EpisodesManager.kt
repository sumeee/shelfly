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
      if (seasonBundle.season.isGroupingSeason()) {
        return setGroupingSeasonWatched(seasonBundle, date)
      }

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

    /**
     * A season of the alternative grouping is not a row of the seasons table, so its episodes are found by their own ids.
     * Each one is flagged where it is stored, and the standard seasons they belong to are brought up to date afterwards, because backups and sync still read those.
     *
     * An episode with no row is only built when its standard season is stored, since the row needs one to belong to.
     */
    private suspend fun setGroupingSeasonWatched(
      seasonBundle: SeasonBundle,
      date: ZonedDateTime,
    ): List<Episode> {
      val added = mutableListOf<EpisodeDb>()
      transactions.withTransaction {
        val (season, show) = seasonBundle

        val localById = episodesLocalSource.getAll(season.episodes.map { it.ids.tmdb.id }).associateBy { it.idTmdb }
        val toFlag = mutableListOf<Long>()
        val toInsert = mutableListOf<EpisodeDb>()
        season.episodes
          .filterNot { localById[it.ids.tmdb.id]?.isWatched == true }
          .forEach { ep ->
            val local = localById[ep.ids.tmdb.id]
            when {
              local != null -> {
                toFlag.add(local.idTmdb)
                added.add(local.copy(isWatched = true, lastExportedAt = null, lastWatchedAt = date))
              }

              seasonsLocalSource.getById(ep.seasonId.id) != null -> {
                val dbEpisode = mappers.episode.toDatabase(ep, season, show.ids.tmdb, true, null, date)
                toInsert.add(dbEpisode)
                added.add(dbEpisode)
              }
            }
          }

        episodesLocalSource.upsert(toInsert)
        episodesLocalSource.setWatched(toFlag, date.toMillis())
        refreshStandardSeasons(season.episodes.map { it.seasonId.id }.toSet())
        showsRepository.myShows.updateWatchedAt(show.tmdbId, date.toMillis())
      }
      return added.map { mappers.episode.fromDatabase(it) }
    }

    private suspend fun setGroupingSeasonUnwatched(seasonBundle: SeasonBundle) {
      transactions.withTransaction {
        val (season, show) = seasonBundle

        val watched = episodesLocalSource.getAll(season.episodes.map { it.ids.tmdb.id }).filter { it.isWatched }
        if (showsRepository.myShows.load(show.ids.tmdb) != null) {
          episodesLocalSource.setUnwatched(watched.map { it.idTmdb })
        } else {
          episodesLocalSource.delete(watched)
        }
        refreshStandardSeasons(watched.map { it.idSeason }.toSet())
      }
    }

    /**
     * A standard season is watched when all of its stored episodes are, whichever grouping the screen showed them in.
     */
    private suspend fun refreshStandardSeasons(seasonIds: Set<Long>) {
      seasonIds.forEach { seasonId ->
        val stored = seasonsLocalSource.getById(seasonId) ?: return@forEach
        val watchedCount = episodesLocalSource.getAllForSeason(seasonId).count { it.isWatched }
        val isWatched = watchedCount == stored.episodesCount
        if (stored.isWatched != isWatched) {
          seasonsLocalSource.update(listOf(stored.copy(isWatched = isWatched)))
        }
      }
    }

    /**
     * A season has a TMDB id and holds the episodes that name it as theirs; one of the alternative grouping has neither.
     */
    private fun Season.isGroupingSeason() = ids.tmdb.id < 0 || episodes.any { it.seasonId.id >= 0 && it.seasonId.id != ids.tmdb.id }

    suspend fun setSeasonUnwatched(seasonBundle: SeasonBundle) {
      if (seasonBundle.season.isGroupingSeason()) {
        setGroupingSeasonUnwatched(seasonBundle)
        return
      }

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

    /**
     * Marks every episode of [episodeBundles] that is not watched yet, in one transaction.
     * An episode that is already watched keeps the date it was watched on rather than taking [customDate].
     */
    suspend fun setEpisodesWatched(
      episodeBundles: List<EpisodeBundle>,
      customDate: ZonedDateTime?,
    ) {
      if (episodeBundles.isEmpty()) return
      transactions.withTransaction {
        episodeBundles
          .filterNot { episodesLocalSource.getById(it.show.tmdbId, it.episode.ids.tmdb.id)?.isWatched == true }
          .forEach { setEpisodeWatched(it, customDate) }
      }
    }

    suspend fun setEpisodeWatched(
      episodeBundle: EpisodeBundle,
      customDate: ZonedDateTime?,
    ) {
      transactions.withTransaction {
        val (episode, season, show) = episodeBundle
        val date = customDate?.toUtcZone() ?: nowUtc()

        val dbSeason = mappers.season.toDatabase(season, show.ids.tmdb, false)

        // A season of the alternative grouping has no row to create, and the standard one it maps onto is already stored.
        val standardSeasonId = standardSeasonIdOf(episode, season)
        if (season.ids.tmdb.id == standardSeasonId && seasonsLocalSource.getById(standardSeasonId) == null) {
          seasonsLocalSource.upsert(listOf(dbSeason))
        }

        val localEpisode = episodesLocalSource.getById(show.tmdbId, episode.ids.tmdb.id)
        if (localEpisode != null) {
          episodesLocalSource.setWatched(listOf(localEpisode.idTmdb), date.toMillis())
        } else {
          episodesLocalSource.upsert(listOf(mappers.episode.toDatabase(episode, season, show.ids.tmdb, true, null, date)))
        }
        showsRepository.myShows.updateWatchedAt(show.tmdbId, date.toMillis())
        onEpisodeSet(episode, season, show)
      }
    }

    suspend fun setEpisodeUnwatched(
      episodeId: Long,
      seasonId: Long,
      showId: IdTmdb,
    ) {
      val episodeDb = episodesLocalSource.getAllForSeason(seasonId).find { it.idTmdb == episodeId }!!
      val seasonDb = seasonsLocalSource.getById(seasonId)!!
      val show = showsRepository.myShows.load(showId)!!
      setEpisodeUnwatched(
        EpisodeBundle(
          episode = mappers.episode.fromDatabase(episodeDb),
          season = mappers.season.fromDatabase(seasonDb),
          show = show,
        ),
      )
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

        onEpisodeSet(episode, season, show)
      }
    }

    suspend fun setAllUnwatched(
      showId: IdTmdb,
      skipSpecials: Boolean = false,
    ) {
      transactions.withTransaction {
        val watchedEpisodes = episodesLocalSource.getAllByShowId(showId.id)
        val watchedSeasons = seasonsLocalSource.getAllByShowId(showId.id)

        // Specials are those of the numbering the show is read in.
        val (toUnwatch, kept) = watchedEpisodes.partition { !skipSpecials || (it.altSeasonNumber ?: it.seasonNumber) > 0 }
        val updateSeasons =
          watchedSeasons
            .filter { if (skipSpecials) it.seasonNumber > 0 else true }
            .map { it.copy(isWatched = false) }

        episodesLocalSource.setUnwatched(toUnwatch.map { it.idTmdb })
        seasonsLocalSource.update(updateSeasons)
        // A standard season can hold episodes that stay watched, so its flag follows them.
        refreshStandardSeasons(kept.map { it.idSeason }.toSet())
      }
    }

    /**
     * Seasons and episodes fetched from TMDB only know the air date and the standard numbers.
     * This puts back what the database holds on top of that, so a screen showing fresh TMDB data agrees with one showing stored data.
     *
     * The air times Trakt supplied replace the bare dates.
     * A show without stored times, such as one the user does not follow, is looked up on Trakt instead.
     *
     * The alternative grouping numbers are laid over by TMDB episode id.
     * Which numbering a show is read in is its grouping's status, not whether these are set.
     */
    suspend fun withStoredData(
      showTmdbId: Long,
      seasons: List<Season>,
    ): List<Season> {
      val stored = storedEpisodes(showTmdbId)
      val timed = withAirTimes(showTmdbId, stored, seasons)
      return timed.map { season ->
        season.copy(episodes = season.episodes.map { it.withGroupingOf(stored[it.ids.tmdb.id]) })
      }
    }

    suspend fun withStoredData(
      showTmdbId: Long,
      episode: Episode,
    ): Episode {
      val stored = storedEpisodes(showTmdbId)
      val timed =
        when {
          stored.values.none { it.hasAirTime } -> traktAirTimesProvider.load(showTmdbId)?.apply(episode) ?: episode
          else -> episode.withAirTimeOf(stored[episode.ids.tmdb.id])
        }
      return timed.withGroupingOf(stored[episode.ids.tmdb.id])
    }

    private suspend fun withAirTimes(
      showTmdbId: Long,
      stored: Map<Long, EpisodeDb>,
      seasons: List<Season>,
    ): List<Season> {
      if (stored.values.none { it.hasAirTime }) {
        return traktAirTimesProvider.load(showTmdbId)?.apply(seasons) ?: seasons
      }
      return seasons.map { season ->
        season.copy(episodes = season.episodes.map { it.withAirTimeOf(stored[it.ids.tmdb.id]) })
      }
    }

    private suspend fun storedEpisodes(showTmdbId: Long) = episodesLocalSource.getAllByShowId(showTmdbId).associateBy { it.idTmdb }

    private fun Episode.withAirTimeOf(stored: EpisodeDb?) =
      when {
        stored == null || !stored.hasAirTime -> this
        else -> copy(firstAired = stored.firstAired, hasAirTime = true)
      }

    private fun Episode.withGroupingOf(stored: EpisodeDb?) =
      when (stored) {
        null -> this
        else -> copy(seasonId = IdTmdb(stored.idSeason), altSeason = stored.altSeasonNumber, altNumber = stored.altEpisodeNumber)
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

    /**
     * The standard season's watched flag follows its episodes, whichever numbering the screen groups them by.
     * Backups and sync read this flag by standard season number, so it cannot be left to whatever season object the screen holds.
     */
    private suspend fun onEpisodeSet(
      episode: Episode,
      season: Season,
      show: Show,
    ) {
      val standardSeasonId = standardSeasonIdOf(episode, season)
      val watchedCount = episodesLocalSource.getAllForSeason(standardSeasonId).count { it.isWatched }

      if (season.ids.tmdb.id == standardSeasonId) {
        val dbSeason = mappers.season.toDatabase(season, show.ids.tmdb, watchedCount == season.episodeCount)
        seasonsLocalSource.update(listOf(dbSeason))
        return
      }

      val stored = seasonsLocalSource.getById(standardSeasonId) ?: return
      seasonsLocalSource.update(listOf(stored.copy(isWatched = watchedCount == stored.episodesCount)))
    }

    private fun standardSeasonIdOf(
      episode: Episode,
      season: Season,
    ) = episode.seasonId.id.takeIf { it >= 0 } ?: season.ids.tmdb.id
  }
