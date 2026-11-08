package xyz.stignarnia.dataLocal.database.dao

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import xyz.stignarnia.dataLocal.database.dao.helpers.TestData
import xyz.stignarnia.dataLocal.database.model.EpisodeAltNumbers
import xyz.stignarnia.dataLocal.database.model.EpisodeEffective
import xyz.stignarnia.dataLocal.database.model.GroupingSeason
import xyz.stignarnia.dataLocal.database.model.ShowGrouping

@RunWith(AndroidJUnit4::class)
class ShowGroupingsDaoTest : BaseDaoTest() {
  private val dao get() = database.showGroupingsDao()

  @Test
  fun shouldReportNothingForAShowThatWasNeverLookedAt() {
    runBlocking {
      assertThat(dao.getByShow(1)).isNull()
      assertThat(dao.getAll()).isEmpty()
    }
  }

  @Test
  fun shouldReplaceTheRowOfAShowWhenItIsWrittenAgain() {
    runBlocking {
      dao.upsert(ShowGrouping(1, ShowGrouping.STATUS_FAILED, "", 10))
      dao.upsert(ShowGrouping(1, ShowGrouping.STATUS_ALT, "abc", 20))
      dao.upsert(ShowGrouping(2, ShowGrouping.STATUS_STANDARD, "", 30))

      assertThat(dao.getByShow(1)).isEqualTo(ShowGrouping(1, ShowGrouping.STATUS_ALT, "abc", 20))
      assertThat(dao.getAll()).hasSize(2)
    }
  }

  @Test
  fun shouldSwapTheSeasonNamesOfOneShowWithoutTouchingAnotherShow() {
    runBlocking {
      dao.replaceSeasons(1, listOf(GroupingSeason(1, 1, "Season 1"), GroupingSeason(1, 2, "Season 2")))
      dao.replaceSeasons(2, listOf(GroupingSeason(2, 1, "Other")))

      dao.replaceSeasons(1, listOf(GroupingSeason(1, 1, "Arc 1")))

      assertThat(dao.getSeasons(1)).containsExactly(GroupingSeason(1, 1, "Arc 1"))
      assertThat(dao.getSeasons(2)).containsExactly(GroupingSeason(2, 1, "Other"))
    }
  }

  @Test
  fun shouldForgetOnlyTheGivenShow() {
    runBlocking {
      dao.upsert(ShowGrouping(1, ShowGrouping.STATUS_ALT, "abc", 20))
      dao.upsert(ShowGrouping(2, ShowGrouping.STATUS_ALT, "def", 20))
      dao.replaceSeasons(1, listOf(GroupingSeason(1, 1, "Season 1")))
      dao.replaceSeasons(2, listOf(GroupingSeason(2, 1, "Season 1")))

      dao.deleteForShow(1)

      assertThat(dao.getByShow(1)).isNull()
      assertThat(dao.getSeasons(1)).isEmpty()
      assertThat(dao.getByShow(2)).isNotNull()
      assertThat(dao.getSeasons(2)).hasSize(1)
    }
  }

  @Test
  fun shouldStoreAlternativeNumbersWithoutTouchingAnyOtherColumn() {
    runBlocking {
      val watched = TestData.createEpisode().copy(idTmdb = 1, title = "One", isWatched = true)
      val other = TestData.createEpisode().copy(idTmdb = 2, title = "Two")
      database.seasonsDao().upsert(listOf(TestData.createSeason()))
      database.episodesDao().upsert(listOf(watched, other))

      database.episodesDao().updateAltNumbers(
        listOf(EpisodeAltNumbers(1, 2, 3), EpisodeAltNumbers(404, 9, 9)),
      )

      val result = database.episodesDao().getAllForSeason(1).associateBy { it.idTmdb }
      assertThat(result.getValue(1)).isEqualTo(watched.copy(altSeasonNumber = 2, altEpisodeNumber = 3))
      assertThat(result.getValue(2)).isEqualTo(other)
    }
  }

  @Test
  fun shouldCountAShowsEpisodesAndForgetAllItsAlternativeNumbersOnRequest() {
    runBlocking {
      database.seasonsDao().upsert(listOf(TestData.createSeason()))
      database.episodesDao().upsert(
        listOf(
          TestData.createEpisode().copy(idTmdb = 1),
          TestData.createEpisode().copy(idTmdb = 2),
          TestData.createEpisode().copy(idTmdb = 3, idShowTmdb = 2),
        ),
      )
      database.episodesDao().updateAltNumbers(listOf(EpisodeAltNumbers(1, 1, 1), EpisodeAltNumbers(3, 4, 4)))

      assertThat(database.episodesDao().countForShow(1)).isEqualTo(2)

      database.episodesDao().clearAltNumbers(1)

      val numbers = database.episodesDao().getAllByShowsIds(listOf(1, 2)).associate { it.idTmdb to it.altSeasonNumber }
      // Only the show asked about is cleared.
      assertThat(numbers).containsExactly(1L, null, 2L, null, 3L, 4)
    }
  }

  @Test
  fun shouldReadStandardNumbersUntilTheShowUsesItsAlternativeGrouping() {
    runBlocking {
      database.seasonsDao().upsert(listOf(TestData.createSeason()))
      database.episodesDao().upsert(
        listOf(
          TestData.createEpisode().copy(idTmdb = 1, seasonNumber = 1, episodeNumber = 26),
          TestData.createEpisode().copy(idTmdb = 2, seasonNumber = 1, episodeNumber = 27),
        ),
      )
      database.episodesDao().updateAltNumbers(listOf(EpisodeAltNumbers(1, 2, 1)))

      assertThat(database.episodesDao().getEffectiveNumbers(1)).containsExactly(
        EpisodeEffective(1, 1, 1, 26),
        EpisodeEffective(2, 1, 1, 27),
      )

      dao.upsert(ShowGrouping(1, ShowGrouping.STATUS_STANDARD, "", 1))
      assertThat(database.episodesDao().getEffectiveNumbers(1)).containsExactly(
        EpisodeEffective(1, 1, 1, 26),
        EpisodeEffective(2, 1, 1, 27),
      )

      // The episode the chosen group does not list reads as null, so it drops out of every numeric filter.
      dao.upsert(ShowGrouping(1, ShowGrouping.STATUS_ALT, "abc", 2))
      assertThat(database.episodesDao().getEffectiveNumbers(1)).containsExactly(
        EpisodeEffective(1, 1, 2, 1),
        EpisodeEffective(2, 1, null, null),
      )
    }
  }
}
