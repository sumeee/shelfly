package xyz.stignarnia.repository

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import xyz.stignarnia.uiModel.Episode
import xyz.stignarnia.uiModel.IdTmdb
import xyz.stignarnia.uiModel.Ids
import java.time.ZoneOffset
import java.time.ZonedDateTime
import xyz.stignarnia.dataLocal.database.model.Episode as EpisodeDb

class LocalEpisodeStateTest {
  private val date = ZonedDateTime.of(2024, 5, 1, 0, 0, 0, 0, ZoneOffset.UTC)
  private val airTime = ZonedDateTime.of(2024, 5, 1, 21, 30, 0, 0, ZoneOffset.UTC)

  private fun db(
    id: Long,
    season: Int = 1,
    number: Int = 1,
    isWatched: Boolean = false,
  ) = EpisodeDb(
    idTmdb = id,
    idSeason = 10,
    idShowTmdb = 1,
    idShowTvdb = -1,
    idShowImdb = "",
    seasonNumber = season,
    episodeNumber = number,
    episodeNumberAbs = null,
    episodeOverview = "",
    title = "",
    firstAired = date,
    commentsCount = 0,
    rating = 0F,
    runtime = 0,
    votesCount = 0,
    isWatched = isWatched,
    lastExportedAt = null,
    lastWatchedAt = null,
  )

  private fun remote(
    id: Long,
    season: Int = 1,
    number: Int = 1,
  ) = Episode.EMPTY.copy(ids = Ids.EMPTY.copy(tmdb = IdTmdb(id)), season = season, number = number)

  @Test
  fun `Should decide every column of the episode entity`() {
    // A column nobody has decided on is silently reset by every rebuild from TMDB.
    // Adding one to the entity fails here until it is listed, and a local one must also be copied by carryingOverLocalState.
    val columns =
      EpisodeDb::class.java.declaredFields
        .filterNot { it.isSynthetic }
        .map { it.name }
        .toSet()

    assertThat(columns).containsExactlyElementsIn(REMOTE_OWNED + LOCAL_OWNED)
  }

  @Test
  fun `Should keep every locally owned column and take every other one from TMDB`() {
    val local =
      db(1, isWatched = true).copy(
        lastExportedAt = date,
        lastWatchedAt = date.plusDays(1),
        firstAired = airTime,
        hasAirTime = true,
        altSeasonNumber = 3,
        altEpisodeNumber = 4,
      )
    val rebuilt = db(1, season = 2, number = 5).copy(title = "New title", firstAired = date)

    val result = rebuilt.carryingOverLocalState(local)

    assertThat(result.isWatched).isTrue()
    assertThat(result.lastExportedAt).isEqualTo(date)
    assertThat(result.lastWatchedAt).isEqualTo(date.plusDays(1))
    assertThat(result.firstAired).isEqualTo(airTime)
    assertThat(result.hasAirTime).isTrue()
    assertThat(result.altSeasonNumber).isEqualTo(3)
    assertThat(result.altEpisodeNumber).isEqualTo(4)
    assertThat(
      result.copy(
        isWatched = false,
        lastExportedAt = null,
        lastWatchedAt = null,
        firstAired = date,
        hasAirTime = false,
        altSeasonNumber = null,
        altEpisodeNumber = null,
      ),
    ).isEqualTo(rebuilt)
  }

  @Test
  fun `Should not give a replacement episode the alternative numbers of the one it replaced`() {
    val old = db(1).copy(altSeasonNumber = 3, altEpisodeNumber = 4)
    val replacement = db(2)

    val result = replacement.carryingOverLocalState(old)

    assertThat(result.altSeasonNumber).isNull()
    assertThat(result.altEpisodeNumber).isNull()
  }

  @Test
  fun `Should prefer a time of day from TMDB over the stored one`() {
    val local = db(1).copy(firstAired = airTime, hasAirTime = true)
    val rebuilt = db(1).copy(firstAired = date.plusDays(2), hasAirTime = true)

    assertThat(rebuilt.carryingOverLocalState(local)).isEqualTo(rebuilt)
  }

  @Test
  fun `Should leave an episode with no stored counterpart as it is`() {
    val rebuilt = db(1)

    assertThat(rebuilt.carryingOverLocalState(null)).isEqualTo(rebuilt)
  }

  @Test
  fun `Should match by TMDB id even when the numbers moved`() {
    val local = db(1, season = 1, number = 1, isWatched = true)
    val matcher = LocalEpisodeMatcher(listOf(local), remoteIds = setOf(1))

    assertThat(matcher.find(remote(1, season = 2, number = 7))).isEqualTo(local)
  }

  @Test
  fun `Should not let a renumbered episode inherit the state of another one by number`() {
    // Episode 2 took the position episode 1 had.
    // Matching by number first handed episode 1's watched state to it.
    val watched = db(1, season = 1, number = 1, isWatched = true)
    val other = db(2, season = 1, number = 2)
    val matcher = LocalEpisodeMatcher(listOf(watched, other), remoteIds = setOf(1, 2))

    assertThat(matcher.find(remote(2, season = 1, number = 1))).isEqualTo(other)
  }

  @Test
  fun `Should fall back to the numbers for a row no remote episode claims`() {
    // TMDB replaced the episode under a new id.
    val old = db(1, season = 1, number = 3, isWatched = true)
    val matcher = LocalEpisodeMatcher(listOf(old), remoteIds = setOf(9))

    assertThat(matcher.find(remote(9, season = 1, number = 3))).isEqualTo(old)
  }

  @Test
  fun `Should find nothing for a new episode`() {
    val matcher = LocalEpisodeMatcher(listOf(db(1, season = 1, number = 1)), remoteIds = setOf(1, 2))

    assertThat(matcher.find(remote(2, season = 1, number = 2))).isNull()
  }

  private companion object {
    val REMOTE_OWNED =
      setOf(
        "idSeason",
        "idShowTmdb",
        "idShowTvdb",
        "idShowImdb",
        "seasonNumber",
        "episodeNumber",
        "episodeNumberAbs",
        "episodeOverview",
        "title",
        "commentsCount",
        "rating",
        "runtime",
        "votesCount",
      )

    // The primary key is not carried over: it is what the match is made on.
    val LOCAL_OWNED =
      setOf(
        "idTmdb",
        "firstAired",
        "hasAirTime",
        "isWatched",
        "lastExportedAt",
        "lastWatchedAt",
        "altSeasonNumber",
        "altEpisodeNumber",
      )
  }
}
