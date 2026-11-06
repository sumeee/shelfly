package xyz.stignarnia.dataRemote.trakt.api

import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import xyz.stignarnia.dataRemote.trakt.model.TraktEpisode
import xyz.stignarnia.dataRemote.trakt.model.TraktSearchResult
import xyz.stignarnia.dataRemote.trakt.model.TraktSeason

interface TraktService {
  @GET("search/tmdb/{id}")
  suspend fun lookupByTmdbId(
    @Path("id") id: Long,
    @Query("type") type: String,
    @Query("extended") extended: String? = null,
  ): List<TraktSearchResult>

  // Only "full" includes first_aired - "episodes" alone returns the episodes without it.
  @GET("shows/{id}/seasons")
  suspend fun fetchSeasons(
    @Path("id") traktShowId: Long,
    @Query("extended") extended: String = "episodes,full",
  ): List<TraktSeason>

  @GET("shows/{id}/seasons/{season}/episodes/{episode}")
  suspend fun fetchEpisode(
    @Path("id") traktShowId: Long,
    @Path("season") season: Int,
    @Path("episode") episode: Int,
    @Query("extended") extended: String = "full",
  ): TraktEpisode
}
