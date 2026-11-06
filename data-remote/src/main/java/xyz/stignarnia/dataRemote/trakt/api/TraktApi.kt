package xyz.stignarnia.dataRemote.trakt.api

import retrofit2.HttpException
import xyz.stignarnia.dataRemote.trakt.TraktRateLimitedException
import xyz.stignarnia.dataRemote.trakt.TraktRemoteDataSource
import xyz.stignarnia.dataRemote.trakt.model.TraktEpisode
import xyz.stignarnia.dataRemote.trakt.model.TraktSeason
import xyz.stignarnia.dataRemote.trakt.model.TraktShow

internal class TraktApi(
  private val service: TraktService,
) : TraktRemoteDataSource {
  override suspend fun findShowByTmdbId(tmdbShowId: Long): TraktShow? =
    call { service.lookupByTmdbId(tmdbShowId, type = "show", extended = "full") }
      .firstOrNull { it.show?.ids?.tmdb == tmdbShowId }
      ?.show

  override suspend fun findEpisodeByTmdbId(tmdbEpisodeId: Long): TraktEpisode? =
    call { service.lookupByTmdbId(tmdbEpisodeId, type = "episode", extended = "full") }
      .firstOrNull { it.episode?.ids?.tmdb == tmdbEpisodeId }
      ?.episode

  override suspend fun fetchSeasons(traktShowId: Long): List<TraktSeason> = call { service.fetchSeasons(traktShowId) }

  override suspend fun fetchEpisode(
    traktShowId: Long,
    season: Int,
    episode: Int,
  ): TraktEpisode? =
    try {
      call { service.fetchEpisode(traktShowId, season, episode) }
    } catch (e: HttpException) {
      if (e.code() == 404) null else throw e
    }

  private suspend fun <T> call(block: suspend () -> T): T =
    try {
      block()
    } catch (e: HttpException) {
      if (e.code() == 429) {
        throw TraktRateLimitedException(
          e
            .response()
            ?.headers()
            ?.get("Retry-After")
            ?.toLongOrNull(),
        )
      }
      throw e
    }
}
