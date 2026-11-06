package xyz.stignarnia.dataRemote.trakt

import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Moshi
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import xyz.stignarnia.dataRemote.trakt.api.TraktApi
import xyz.stignarnia.dataRemote.trakt.api.TraktService

/**
 * Verifies that Trakt payloads parse and that the lookups pick the right result.
 * These run against recorded responses - see TraktLiveApiTest for the checks against the real API.
 */
class TraktApiTest {
  private lateinit var server: MockWebServer
  private lateinit var api: TraktApi

  @Before
  fun setUp() {
    server = MockWebServer()
    server.start()

    val service =
      Retrofit
        .Builder()
        .baseUrl(server.url("/"))
        .addConverterFactory(MoshiConverterFactory.create(Moshi.Builder().build()))
        .build()
        .create(TraktService::class.java)

    api = TraktApi(service)
  }

  @After
  fun tearDown() {
    server.shutdown()
  }

  @Test
  fun `finds an episode by its tmdb id`() =
    runTest {
      server.enqueue(MockResponse().setBody(EPISODE_LOOKUP_JSON))

      val episode = api.findEpisodeByTmdbId(62085)

      assertThat(episode?.season).isEqualTo(1)
      assertThat(episode?.number).isEqualTo(1)
      assertThat(episode?.first_aired).isEqualTo("2008-01-21T02:00:00.000Z")
      assertThat(episode?.ids?.trakt).isEqualTo(73482)

      val request = server.takeRequest()
      assertThat(request.path).isEqualTo("/search/tmdb/62085?type=episode&extended=full")
    }

  @Test
  fun `ignores a lookup result whose tmdb id does not match`() =
    runTest {
      server.enqueue(MockResponse().setBody(EPISODE_LOOKUP_JSON))

      assertThat(api.findEpisodeByTmdbId(1)).isNull()
    }

  @Test
  fun `returns null when the lookup finds nothing`() =
    runTest {
      server.enqueue(MockResponse().setBody("[]"))

      assertThat(api.findShowByTmdbId(1396)).isNull()
    }

  @Test
  fun `finds a show with its air time by tmdb id`() =
    runTest {
      server.enqueue(MockResponse().setBody(SHOW_LOOKUP_JSON))

      val show = api.findShowByTmdbId(1396)

      assertThat(show?.ids?.trakt).isEqualTo(1388)
      assertThat(show?.airs?.time).isEqualTo("21:00")
      assertThat(show?.airs?.timezone).isEqualTo("America/New_York")
    }

  @Test
  fun `fetches every episode of every season`() =
    runTest {
      server.enqueue(MockResponse().setBody(SEASONS_JSON))

      val seasons = api.fetchSeasons(1388)

      assertThat(seasons.map { it.number }).containsExactly(0, 1).inOrder()
      val pilot = seasons[1].episodes!!.first()
      assertThat(pilot.first_aired).isEqualTo("2008-01-21T02:00:00.000Z")
      assertThat(pilot.ids?.tmdb).isEqualTo(62085)
      assertThat(seasons[0].episodes!!.first().first_aired).isNull()

      assertThat(server.takeRequest().path).isEqualTo("/shows/1388/seasons?extended=episodes%2Cfull")
    }

  @Test
  fun `returns null for an episode trakt does not have`() =
    runTest {
      server.enqueue(MockResponse().setResponseCode(404))

      assertThat(api.fetchEpisode(1388, 9, 9)).isNull()
    }

  @Test
  fun `reports a rate limit with the retry delay`() =
    runTest {
      server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "30"))

      val error = runCatching { api.fetchSeasons(1388) }.exceptionOrNull()

      assertThat(error).isInstanceOf(TraktRateLimitedException::class.java)
      assertThat((error as TraktRateLimitedException).retryAfterSeconds).isEqualTo(30)
    }

  @Test
  fun `reports a rate limit without a retry delay`() =
    runTest {
      server.enqueue(MockResponse().setResponseCode(429))

      val error = runCatching { api.fetchSeasons(1388) }.exceptionOrNull()

      assertThat((error as TraktRateLimitedException).retryAfterSeconds).isNull()
    }

  @Test
  fun `does not mistake other http errors for a rate limit`() =
    runTest {
      server.enqueue(MockResponse().setResponseCode(500))

      val error = runCatching { api.fetchSeasons(1388) }.exceptionOrNull()

      assertThat((error as HttpException).code()).isEqualTo(500)
    }

  companion object {
    private const val EPISODE_LOOKUP_JSON = """
      [{"type":"episode","score":100,
        "episode":{"season":1,"number":1,"title":"Pilot","first_aired":"2008-01-21T02:00:00.000Z",
          "ids":{"trakt":73482,"tvdb":349232,"imdb":"tt0959621","tmdb":62085}},
        "show":{"title":"Breaking Bad","ids":{"trakt":1388,"tmdb":1396}}}]
    """

    private const val SHOW_LOOKUP_JSON = """
      [{"type":"show","score":100,
        "show":{"title":"Breaking Bad","airs":{"day":"Sunday","time":"21:00","timezone":"America/New_York"},
          "ids":{"trakt":1388,"tmdb":1396,"slug":"breaking-bad"}}}]
    """

    private const val SEASONS_JSON = """
      [{"number":0,"ids":{"trakt":1},"episodes":[
         {"season":0,"number":1,"first_aired":null,"ids":{"trakt":10,"tmdb":null}}]},
       {"number":1,"ids":{"trakt":2},"episodes":[
         {"season":1,"number":1,"first_aired":"2008-01-21T02:00:00.000Z","ids":{"trakt":73482,"tmdb":62085}}]}]
    """
  }
}
