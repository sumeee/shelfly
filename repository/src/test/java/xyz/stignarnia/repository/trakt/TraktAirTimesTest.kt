package xyz.stignarnia.repository.trakt

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import xyz.stignarnia.dataLocal.database.model.Episode
import xyz.stignarnia.dataRemote.trakt.model.TraktEpisode
import xyz.stignarnia.dataRemote.trakt.model.TraktIds
import xyz.stignarnia.dataRemote.trakt.model.TraktSeason
import java.time.Instant
import java.time.ZoneOffset
import java.time.ZonedDateTime

class TraktAirTimesTest {
  @Test
  fun `Should replace the date with the Trakt instant and flag the time`() {
    val local = episode(tmdbId = 62085, season = 1, number = 1, firstAired = "2008-01-20T00:00:00Z")
    val seasons = listOf(season(1, trakt(1, 1, "2008-01-21T02:00:00.000Z", tmdbId = 62085)))

    val result = TraktAirTimes.merge(listOf(local), seasons).single()

    assertThat(result.firstAired?.toInstant()).isEqualTo(Instant.parse("2008-01-21T02:00:00Z"))
    assertThat(result.hasAirTime).isTrue()
    assertThat(result.firstAired?.zone).isEqualTo(ZoneOffset.UTC)
  }

  @Test
  fun `Should match by TMDB id even when the numbers disagree`() {
    val local = episode(tmdbId = 7, season = 1, number = 5)
    val seasons = listOf(season(1, trakt(1, 2, "2020-03-01T20:00:00.000Z", tmdbId = 7)))

    val result = TraktAirTimes.merge(listOf(local), seasons).single()

    assertThat(result.firstAired?.toInstant()).isEqualTo(Instant.parse("2020-03-01T20:00:00Z"))
  }

  @Test
  fun `Should match by number when Trakt has no TMDB id`() {
    val local = episode(tmdbId = 7, season = 2, number = 3)
    val seasons = listOf(season(2, trakt(2, 3, "2020-03-01T20:00:00.000Z", tmdbId = null)))

    assertThat(TraktAirTimes.merge(listOf(local), seasons)).hasSize(1)
  }

  @Test
  fun `Should not match by number when Trakt knows that episode under another TMDB id`() {
    val local = episode(tmdbId = 7, season = 2, number = 3)
    val seasons = listOf(season(2, trakt(2, 3, "2020-03-01T20:00:00.000Z", tmdbId = 8)))

    assertThat(TraktAirTimes.merge(listOf(local), seasons)).isEmpty()
  }

  @Test
  fun `Should ignore a missing or midnight time`() {
    val locals = listOf(episode(1, 1, 1), episode(2, 1, 2), episode(3, 1, 3))
    val seasons =
      listOf(
        season(
          1,
          trakt(1, 1, null, tmdbId = 1),
          trakt(1, 2, "2020-03-01T00:00:00.000Z", tmdbId = 2),
          trakt(1, 3, "garbage", tmdbId = 3),
        ),
      )

    assertThat(TraktAirTimes.merge(locals, seasons)).isEmpty()
  }

  @Test
  fun `Should leave out an episode whose time is already up to date`() {
    val local =
      episode(1, 1, 1, firstAired = "2020-03-01T20:00:00Z").copy(hasAirTime = true)
    val seasons = listOf(season(1, trakt(1, 1, "2020-03-01T20:00:00.000Z", tmdbId = 1)))

    assertThat(TraktAirTimes.merge(listOf(local), seasons)).isEmpty()
  }

  @Test
  fun `Should update an episode whose time Trakt has since changed`() {
    val local =
      episode(1, 1, 1, firstAired = "2020-03-01T20:00:00Z").copy(hasAirTime = true)
    val seasons = listOf(season(1, trakt(1, 1, "2020-03-01T21:30:00.000Z", tmdbId = 1)))

    val result = TraktAirTimes.merge(listOf(local), seasons).single()

    assertThat(result.firstAired?.toInstant()).isEqualTo(Instant.parse("2020-03-01T21:30:00Z"))
  }

  @Test
  fun `Should not touch anything but the air time`() {
    val local = episode(1, 1, 1).copy(isWatched = true, title = "Pilot")
    val seasons = listOf(season(1, trakt(1, 1, "2020-03-01T20:00:00.000Z", tmdbId = 1)))

    val result = TraktAirTimes.merge(listOf(local), seasons).single()

    assertThat(result.copy(firstAired = local.firstAired, hasAirTime = false)).isEqualTo(local)
  }

  @Test
  fun `Should give a displayed episode the Trakt air time`() {
    val shown =
      xyz.stignarnia.uiModel.Episode.EMPTY.copy(
        season = 1,
        number = 1,
        ids =
          xyz.stignarnia.uiModel.Ids.EMPTY
            .copy(tmdb = xyz.stignarnia.uiModel.IdTmdb(62085)),
        firstAired = ZonedDateTime.parse("2008-01-21T00:00:00Z"),
      )
    val trakt = TraktAirTimes(listOf(season(1, trakt(1, 1, "2008-01-21T02:00:00.000Z", tmdbId = 62085))))

    val result = trakt.apply(shown)

    assertThat(result.firstAired?.toInstant()).isEqualTo(Instant.parse("2008-01-21T02:00:00Z"))
    assertThat(result.hasAirTime).isTrue()
    assertThat(trakt.apply(shown.copy(ids = shown.ids.copy(tmdb = xyz.stignarnia.uiModel.IdTmdb(1)), number = 9))).isEqualTo(shown.copy(ids = shown.ids.copy(tmdb = xyz.stignarnia.uiModel.IdTmdb(1)), number = 9))
  }

  private fun season(
    number: Int,
    vararg episodes: TraktEpisode,
  ) = TraktSeason(number, episodes.toList())

  private fun trakt(
    season: Int,
    number: Int,
    firstAired: String?,
    tmdbId: Long?,
  ) = TraktEpisode(season, number, firstAired, TraktIds(trakt = number.toLong(), tmdb = tmdbId))

  private fun episode(
    tmdbId: Long,
    season: Int,
    number: Int,
    firstAired: String = "2020-02-29T00:00:00Z",
  ) = Episode(
    idTmdb = tmdbId,
    idSeason = 500,
    idShowTmdb = 100,
    idShowTvdb = 0,
    idShowImdb = "",
    seasonNumber = season,
    episodeNumber = number,
    episodeNumberAbs = null,
    episodeOverview = "",
    title = "",
    firstAired = ZonedDateTime.parse(firstAired),
    commentsCount = 0,
    rating = 0F,
    runtime = 0,
    votesCount = 0,
    isWatched = false,
    lastExportedAt = null,
    lastWatchedAt = null,
  )
}
