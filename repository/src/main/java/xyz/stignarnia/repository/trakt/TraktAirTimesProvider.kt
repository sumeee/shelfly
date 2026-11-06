package xyz.stignarnia.repository.trakt

import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import xyz.stignarnia.common.extensions.nowUtcMillis
import xyz.stignarnia.dataRemote.RemoteDataSource
import xyz.stignarnia.dataRemote.apikey.ApiKeyProvider
import xyz.stignarnia.dataRemote.trakt.TraktRateLimitedException
import xyz.stignarnia.dataRemote.trakt.model.TraktSeason
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit.HOURS
import java.util.concurrent.TimeUnit.SECONDS
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException

/**
 * Looks up the air times of a show on demand, for screens showing a show the app does not follow.
 *
 * A followed show has its air times stored by the background sync, so only shows without stored times come here.
 * Nothing is written to the database.
 * Answers are kept in memory for a while, so opening a show repeatedly costs one lookup.
 * Any failure yields no times rather than an error, because the screen is perfectly usable with the date TMDB provides.
 */
@Singleton
class TraktAirTimesProvider
  @Inject
  constructor(
    private val remoteSource: RemoteDataSource,
    private val apiKeyProvider: ApiKeyProvider,
  ) {
    private class Entry(
      val loadedAt: Long,
      val airTimes: TraktAirTimes,
    )

    private val cache = ConcurrentHashMap<Long, Entry>()

    @Volatile
    private var pausedUntil = 0L

    suspend fun load(showTmdbId: Long): TraktAirTimes? {
      if (!apiKeyProvider.hasTraktApiKey() || nowUtcMillis() < pausedUntil) {
        return null
      }
      cache[showTmdbId]?.takeIf { nowUtcMillis() - it.loadedAt < CACHE_DURATION }?.let { return it.airTimes }

      return try {
        val seasons: List<TraktSeason>? =
          withTimeoutOrNull(TIMEOUT) {
            val traktId =
              remoteSource.trakt
                .findShowByTmdbId(showTmdbId)
                ?.ids
                ?.trakt
            traktId?.let { remoteSource.trakt.fetchSeasons(it) }.orEmpty()
          }
        seasons?.let { TraktAirTimes(it) }?.also { cache[showTmdbId] = Entry(nowUtcMillis(), it) }
      } catch (e: CancellationException) {
        throw e
      } catch (e: TraktRateLimitedException) {
        pausedUntil = nowUtcMillis() + SECONDS.toMillis(e.retryAfterSeconds ?: DEFAULT_PAUSE_SECONDS)
        Timber.w("Trakt rate limit reached. Pausing on demand lookups. $e")
        null
      } catch (t: Throwable) {
        Timber.e("Trakt lookup for show $showTmdbId failed. $t")
        null
      }
    }

    companion object {
      private val CACHE_DURATION = HOURS.toMillis(1)
      private val TIMEOUT = SECONDS.toMillis(8)
      private const val DEFAULT_PAUSE_SECONDS = 60L
    }
  }
