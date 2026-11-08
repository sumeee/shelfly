package xyz.stignarnia.dataLocal.database.dao

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import xyz.stignarnia.dataLocal.database.dao.helpers.TestData
import xyz.stignarnia.dataLocal.database.model.Episode
import xyz.stignarnia.dataLocal.database.model.ShowGrouping
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * The progress queries read their numbers through the view, so one show can be read in either numbering without a second set of queries.
 *
 * The show here has, in its standard numbering: three episodes of season 1, a fourth the chosen group does not list, a special, and one episode of season 2.
 * In the alternative numbering the third episode starts season 2, and the standard season 2 episode has become a special.
 */
@RunWith(AndroidJUnit4::class)
class EpisodesEffectiveQueriesTest : BaseDaoTest() {
  private val dao get() = database.episodesDao()
  private val aired = ZonedDateTime.of(2020, 1, 1, 0, 0, 0, 0, ZoneId.of("UTC"))
  private val farFuture = Long.MAX_VALUE / 2

  private fun episode(
    id: Long,
    season: Int,
    number: Int,
    altSeason: Int?,
    altNumber: Int?,
    isWatched: Boolean = false,
    watchedAt: Long? = null,
  ): Episode =
    TestData.createEpisode().copy(
      idTmdb = id,
      seasonNumber = season,
      episodeNumber = number,
      altSeasonNumber = altSeason,
      altEpisodeNumber = altNumber,
      firstAired = aired,
      isWatched = isWatched,
      lastWatchedAt = watchedAt?.let { ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(it), ZoneId.of("UTC")) },
    )

  private val a = episode(1, 1, 1, 1, 1)
  private val b = episode(2, 1, 2, 1, 2)
  private val c = episode(3, 1, 3, 2, 1)
  private val orphan = episode(4, 1, 4, null, null)
  private val special = episode(5, 0, 1, 0, 1)
  private val movedToSpecials = episode(6, 2, 1, 0, 2)

  @Before
  fun createSeason() {
    runBlocking {
      database.seasonsDao().upsert(listOf(TestData.createSeason()))
    }
  }

  private suspend fun store(vararg episodes: Episode) = dao.upsert(episodes.toList())

  private suspend fun useAlternative() = database.showGroupingsDao().upsert(ShowGrouping(1, ShowGrouping.STATUS_ALT, "abc", 1))

  @Test
  fun shouldReadTheStandardNumbersForAShowThatNeverHadAGrouping() {
    runBlocking {
      store(a, b, c, orphan, special, movedToSpecials)

      // Everything but the special counts, and the one with no alternative number is not left out.
      assertThat(dao.getTotalCount(1)).isEqualTo(5)
      assertThat(dao.getFirstUnwatched(1, farFuture)?.idTmdb).isEqualTo(1)
      assertThat(dao.getFirstUnwatchedAfterEpisode(1, afterEpisodeTmdbId = 4, toTime = farFuture)?.idTmdb).isEqualTo(6)
    }
  }

  @Test
  fun shouldReadTheStandardNumbersForAShowThatChoseTheStandardGrouping() {
    runBlocking {
      store(a, b, c, orphan, special, movedToSpecials)
      database.showGroupingsDao().upsert(ShowGrouping(1, ShowGrouping.STATUS_STANDARD, "", 1))

      assertThat(dao.getTotalCount(1)).isEqualTo(5)
    }
  }

  @Test
  fun shouldCountOnlyTheEpisodesTheAlternativeGroupingCoversAndDoesNotCallSpecial() {
    runBlocking {
      store(a, b, c, orphan, special, movedToSpecials)
      useAlternative()

      // The unlisted episode drops out, the special stays out, and the standard season 2 episode is now a special.
      assertThat(dao.getTotalCount(1)).isEqualTo(3)
      assertThat(dao.getTotalCount(1, farFuture)).isEqualTo(3)
    }
  }

  @Test
  fun shouldContinueInTheAlternativeOrder() {
    runBlocking {
      store(a, b, c, orphan, special, movedToSpecials)
      useAlternative()

      assertThat(dao.getFirstUnwatched(1, farFuture)?.idTmdb).isEqualTo(1)
      assertThat(dao.getFirstUnwatchedAfterEpisode(1, afterEpisodeTmdbId = 1, toTime = farFuture)?.idTmdb).isEqualTo(2)
      // The third episode opens season 2 of the grouping, so it comes after the second whatever its standard number.
      assertThat(dao.getFirstUnwatchedAfterEpisode(1, afterEpisodeTmdbId = 2, toTime = farFuture)?.idTmdb).isEqualTo(3)
      // Nothing regular is left after it: the next ones are unlisted or special.
      assertThat(dao.getFirstUnwatchedAfterEpisode(1, afterEpisodeTmdbId = 3, toTime = farFuture)).isNull()
    }
  }

  @Test
  fun shouldNotContinueFromAnEpisodeTheGroupingDoesNotCover() {
    runBlocking {
      store(a, b, c, orphan)
      useAlternative()

      assertThat(dao.getFirstUnwatchedAfterEpisode(1, afterEpisodeTmdbId = 4, toTime = farFuture)).isNull()
    }
  }

  @Test
  fun shouldCountWatchedEpisodesTheSameWayAsTheTotal() {
    runBlocking {
      store(
        a.copy(isWatched = true),
        b.copy(isWatched = true),
        c,
        orphan.copy(isWatched = true),
        special.copy(isWatched = true),
        movedToSpecials.copy(isWatched = true),
      )

      assertThat(dao.getWatchedCount(1)).isEqualTo(4)

      useAlternative()

      assertThat(dao.getWatchedCount(1)).isEqualTo(2)
      assertThat(dao.getWatchedCount(1, farFuture)).isEqualTo(2)
    }
  }

  @Test
  fun shouldIgnoreWatchedSpecialsAndUnlistedEpisodesWhenLookingForTheLastWatched() {
    runBlocking {
      store(
        a.copy(isWatched = true, lastWatchedAt = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(1_000), ZoneId.of("UTC"))),
        orphan.copy(isWatched = true, lastWatchedAt = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(5_000), ZoneId.of("UTC"))),
        movedToSpecials.copy(isWatched = true, lastWatchedAt = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(9_000), ZoneId.of("UTC"))),
      )

      // Under the standard numbering the later two are regular episodes.
      assertThat(dao.getLastWatched(1)?.idTmdb).isEqualTo(6)

      useAlternative()

      assertThat(dao.getLastWatched(1)?.idTmdb).isEqualTo(1)
    }
  }

  @Test
  fun shouldKeepOneShowsGroupingFromChangingAnother() {
    runBlocking {
      store(a, b, c, orphan, special, movedToSpecials)
      store(episode(50, 1, 1, null, null).copy(idShowTmdb = 2))
      useAlternative()

      assertThat(dao.getTotalCount(2)).isEqualTo(1)
    }
  }
}
