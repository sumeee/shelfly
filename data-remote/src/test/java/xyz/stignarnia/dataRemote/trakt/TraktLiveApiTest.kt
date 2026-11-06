package xyz.stignarnia.dataRemote.trakt

import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Moshi
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import xyz.stignarnia.dataRemote.BuildConfig
import xyz.stignarnia.dataRemote.Config
import xyz.stignarnia.dataRemote.apikey.ApiKeyProvider
import xyz.stignarnia.dataRemote.trakt.api.TraktApi
import xyz.stignarnia.dataRemote.trakt.api.TraktService

/**
 * Hits the real Trakt API to prove the mapping against live payloads rather than recorded ones.
 *
 * Skipped unless a Trakt key is compiled in, which is true for local debug builds (prefilled from local.properties) and false on CI, so CI never makes network calls.
 */
class TraktLiveApiTest {
  private lateinit var api: TraktApi

  @Before
  fun setUp() {
    assumeTrue("No Trakt key available - skipping live API test", BuildConfig.TRAKT_API_KEY.isNotBlank())

    val apiKeyProvider =
      object : ApiKeyProvider {
        override fun getTmdbApiKey() = ""

        override fun getOmdbApiKey() = ""

        override fun getTraktApiKey() = BuildConfig.TRAKT_API_KEY

        override fun setTmdbApiKey(key: String) = Unit

        override fun setOmdbApiKey(key: String) = Unit

        override fun setTraktApiKey(key: String) = Unit

        override fun hasTmdbApiKey() = false

        override fun hasOmdbApiKey() = false

        override fun hasTraktApiKey() = true
      }

    val service =
      Retrofit
        .Builder()
        .client(OkHttpClient.Builder().addInterceptor(TraktInterceptor(apiKeyProvider)).build())
        .baseUrl(Config.TRAKT_BASE_URL)
        .addConverterFactory(MoshiConverterFactory.create(Moshi.Builder().build()))
        .build()
        .create(TraktService::class.java)

    api = TraktApi(service)
  }

  @Test
  fun `resolves a real show by its tmdb id`() =
    runTest {
      val show = api.findShowByTmdbId(BREAKING_BAD_TMDB_ID)

      assertThat(show?.ids?.trakt).isEqualTo(BREAKING_BAD_TRAKT_ID)
      assertThat(show?.airs?.timezone).isNotEmpty()
    }

  @Test
  fun `resolves a real episode by its tmdb id`() =
    runTest {
      val episode = api.findEpisodeByTmdbId(BREAKING_BAD_PILOT_TMDB_ID)

      assertThat(episode?.season).isEqualTo(1)
      assertThat(episode?.number).isEqualTo(1)
      // Aired on the evening of 2008-01-20 in New York, which is already the 21st in UTC.
      assertThat(episode?.first_aired).isEqualTo("2008-01-21T02:00:00.000Z")
    }

  @Test
  fun `fetches real seasons whose episodes carry air times and tmdb ids`() =
    runTest {
      val seasons = api.fetchSeasons(BREAKING_BAD_TRAKT_ID)

      val episodes = seasons.flatMap { it.episodes.orEmpty() }
      assertThat(episodes).isNotEmpty()
      assertThat(episodes.count { it.first_aired != null }).isGreaterThan(50)
      assertThat(episodes.first { it.season == 1 && it.number == 1 }.ids?.tmdb).isEqualTo(BREAKING_BAD_PILOT_TMDB_ID)
    }

  @Test
  fun `fetches a real episode by position`() =
    runTest {
      val episode = api.fetchEpisode(BREAKING_BAD_TRAKT_ID, 1, 1)

      assertThat(episode?.first_aired).isEqualTo("2008-01-21T02:00:00.000Z")
    }

  @Test
  fun `returns null for an episode that does not exist`() =
    runTest {
      assertThat(api.fetchEpisode(BREAKING_BAD_TRAKT_ID, 99, 99)).isNull()
    }

  companion object {
    private const val BREAKING_BAD_TMDB_ID = 1396L
    private const val BREAKING_BAD_TRAKT_ID = 1388L
    private const val BREAKING_BAD_PILOT_TMDB_ID = 62085L
  }
}
