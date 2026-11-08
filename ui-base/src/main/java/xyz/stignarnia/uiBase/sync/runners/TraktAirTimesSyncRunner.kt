package xyz.stignarnia.uiBase.sync.runners

import kotlinx.coroutines.delay
import timber.log.Timber
import xyz.stignarnia.common.ConfigVariant.TRAKT_SYNC_COOLDOWN
import xyz.stignarnia.common.extensions.nowUtcMillis
import xyz.stignarnia.dataLocal.LocalDataSource
import xyz.stignarnia.dataLocal.database.model.TraktSyncLog
import xyz.stignarnia.dataLocal.utilities.TransactionsProvider
import xyz.stignarnia.dataRemote.RemoteDataSource
import xyz.stignarnia.dataRemote.apikey.ApiKeyProvider
import xyz.stignarnia.dataRemote.trakt.TraktRateLimitedException
import xyz.stignarnia.repository.shows.ShowsRepository
import xyz.stignarnia.repository.trakt.TraktAirTimes
import xyz.stignarnia.uiBase.notifications.AnnouncementManager
import xyz.stignarnia.uiModel.Show
import xyz.stignarnia.uiModel.ShowStatus.CANCELED
import xyz.stignarnia.uiModel.ShowStatus.ENDED
import xyz.stignarnia.uiModel.ShowStatus.UNKNOWN
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException

/**
 * Adds the time of day to the episodes of followed shows, which TMDB only dates.
 *
 * Does nothing without a Trakt key, so the app then works exactly as it did before.
 * A show still airing is looked up again once the cooldown has passed, because air times get revised.
 * Any other show is looked up once: nothing is going to change for it, and a miss would only repeat.
 */
@Singleton
class TraktAirTimesSyncRunner
  @Inject
  constructor(
    private val apiKeyProvider: ApiKeyProvider,
    private val remoteSource: RemoteDataSource,
    private val localSource: LocalDataSource,
    private val showsRepository: ShowsRepository,
    private val transactions: TransactionsProvider,
    private val announcementManager: AnnouncementManager,
  ) {
    companion object {
      private const val DELAY_MS = 100L
    }

    suspend fun run(): Int {
      if (!apiKeyProvider.hasTraktApiKey()) {
        return 0
      }
      Timber.i("Trakt air times sync initialized.")

      val syncLog = localSource.traktSyncLog.getAll().associateBy { it.idTmdb }
      val shows = showsRepository.myShows.loadAll().filter { isDue(it, syncLog[it.tmdbId]) }
      Timber.i("Shows to look up on Trakt: ${shows.size}.")

      var syncCount = 0
      var updatedCount = 0
      for (show in shows) {
        try {
          sync(show, syncLog[show.tmdbId])?.let {
            syncCount++
            updatedCount += it
          }
        } catch (e: CancellationException) {
          throw e
        } catch (e: TraktRateLimitedException) {
          // Stopping beats hammering a service that has just asked for a pause.
          // Nothing was logged for this show or the ones after it, so the next run picks them up.
          Timber.w("Trakt rate limit reached. Stopping. $e")
          break
        } catch (t: Throwable) {
          // Not logged either, so a network failure is retried on the next run rather than treated as an answer.
          Timber.e("${show.title}(${show.tmdbId}) Trakt sync error. Skipping... \n$t")
        }
        delay(DELAY_MS)
      }

      if (updatedCount > 0) {
        // Scheduled notifications keep the time they were created with, which until now was TMDB's bare date.
        announcementManager.refreshShowsAnnouncements()
      }

      return syncCount
    }

    private fun isDue(
      show: Show,
      log: TraktSyncLog?,
    ): Boolean =
      when {
        log == null -> true
        show.status in arrayOf(ENDED, CANCELED, UNKNOWN) -> false
        else -> nowUtcMillis() - log.syncedAt >= TRAKT_SYNC_COOLDOWN
      }

    /**
     * Returns how many episodes got a new air time, or null when the show was not looked up at all.
     */
    private suspend fun sync(
      show: Show,
      log: TraktSyncLog?,
    ): Int? {
      if (localSource.episodes.getAllByShowId(show.tmdbId).isEmpty()) {
        // Episodes are only stored for shows that were synced or opened.
        // Looking up now would use up the one attempt without anything to apply it to.
        return null
      }

      val traktId =
        log?.idTrakt ?: remoteSource.trakt
          .findShowByTmdbId(show.tmdbId)
          ?.ids
          ?.trakt
      val seasons = traktId?.let { remoteSource.trakt.fetchSeasons(it) }.orEmpty()

      var updatedCount = 0
      transactions.withTransaction {
        // Read after the network call: an episode marked as watched in the meantime must not be overwritten with its old row.
        val updated = TraktAirTimes.merge(localSource.episodes.getAllByShowId(show.tmdbId), seasons)
        localSource.episodes.upsertChunked(updated)
        localSource.traktSyncLog.upsert(TraktSyncLog(show.tmdbId, traktId, nowUtcMillis()))
        updatedCount = updated.size
      }
      Timber.i("${show.title}(${show.tmdbId}) Trakt synced. Air times: $updatedCount.")
      return updatedCount
    }
  }
