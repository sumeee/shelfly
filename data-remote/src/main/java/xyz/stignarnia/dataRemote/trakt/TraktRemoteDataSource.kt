package xyz.stignarnia.dataRemote.trakt

import xyz.stignarnia.dataRemote.trakt.model.TraktEpisode
import xyz.stignarnia.dataRemote.trakt.model.TraktSeason
import xyz.stignarnia.dataRemote.trakt.model.TraktShow

/**
 * Fetch remote resources via Trakt API.
 *
 * Every call needs a Trakt API key, so callers are expected to check for one first.
 * A rate limited call throws [TraktRateLimitedException].
 */
interface TraktRemoteDataSource {
  /**
   * Resolves a TMDB show to its Trakt counterpart, or null when Trakt does not have it.
   */
  suspend fun findShowByTmdbId(tmdbShowId: Long): TraktShow?

  /**
   * Resolves a TMDB episode to its Trakt counterpart, or null when Trakt does not have it.
   * The Trakt episode ID mapping is less complete than the show one, so a null here does not mean the show is unknown.
   */
  suspend fun findEpisodeByTmdbId(tmdbEpisodeId: Long): TraktEpisode?

  /**
   * Fetches every season with all of its episodes in one request.
   */
  suspend fun fetchSeasons(traktShowId: Long): List<TraktSeason>

  /**
   * Fetches a single episode by its position, or null when Trakt does not have it.
   */
  suspend fun fetchEpisode(
    traktShowId: Long,
    season: Int,
    episode: Int,
  ): TraktEpisode?
}

/**
 * Trakt answered 429.
 * [retryAfterSeconds] is the server's `Retry-After` value, when it sent one.
 */
class TraktRateLimitedException(
  val retryAfterSeconds: Long?,
) : RuntimeException("Trakt rate limit reached. Retry after: $retryAfterSeconds s.")
