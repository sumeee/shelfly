package xyz.stignarnia.repository

import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.impl.annotations.RelaxedMockK
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import xyz.stignarnia.dataLocal.database.model.EpisodeAltNumbers
import xyz.stignarnia.dataLocal.database.model.GroupingSeason
import xyz.stignarnia.dataLocal.database.model.ShowGrouping
import xyz.stignarnia.dataLocal.sources.EpisodesLocalDataSource
import xyz.stignarnia.dataLocal.sources.ShowGroupingsLocalDataSource
import xyz.stignarnia.repository.common.BaseMockTest
import xyz.stignarnia.repository.shows.ShowGroupingsRepository
import xyz.stignarnia.uiModel.EpisodeGrouping
import xyz.stignarnia.uiModel.IdTmdb
import xyz.stignarnia.uiModel.ShowGroupingState

class ShowGroupingsRepositoryTest : BaseMockTest() {
  @RelaxedMockK lateinit var groupings: ShowGroupingsLocalDataSource

  @RelaxedMockK lateinit var episodes: EpisodesLocalDataSource

  private lateinit var repository: ShowGroupingsRepository

  private val show = IdTmdb(100)

  @Before
  override fun setUp() {
    super.setUp()
    every { database.showGroupings } returns groupings
    every { database.episodes } returns episodes
    repository = ShowGroupingsRepository(database, transactions)
  }

  @Test
  fun `Should report nothing for a show that was never looked at`() {
    runBlocking {
      coEvery { groupings.getByShow(100) } returns null

      assertThat(repository.load(show)).isNull()
      assertThat(repository.hasEpisodesToRegroup(show)).isFalse()
    }
  }

  @Test
  fun `Should clear the old numbers before writing the new ones and the status last`() {
    runBlocking {
      val grouping =
        EpisodeGrouping(
          groupId = "abc",
          seasons =
            listOf(
              EpisodeGrouping.Season(1, "Arc 1", listOf(EpisodeGrouping.Episode(10, 1), EpisodeGrouping.Episode(11, 2))),
              EpisodeGrouping.Season(2, "Arc 2", listOf(EpisodeGrouping.Episode(12, 1))),
            ),
        )

      repository.saveAlternative(show, grouping)

      coVerifyOrder {
        episodes.clearAltNumbers(100)
        episodes.updateAltNumbers(listOf(EpisodeAltNumbers(10, 1, 1), EpisodeAltNumbers(11, 1, 2), EpisodeAltNumbers(12, 2, 1)))
        groupings.replaceSeasons(100, listOf(GroupingSeason(100, 1, "Arc 1"), GroupingSeason(100, 2, "Arc 2")))
        groupings.upsert(match { it.idTmdb == 100L && it.status == ShowGrouping.STATUS_ALT && it.selectedGroupId == "abc" })
      }
    }
  }

  @Test
  fun `Should drop every alternative number when the show goes back to the standard numbering`() {
    runBlocking {
      repository.saveStandard(show)

      coVerify { episodes.clearAltNumbers(100) }
      coVerify { groupings.replaceSeasons(100, emptyList()) }
      coVerify { groupings.upsert(match { it.status == ShowGrouping.STATUS_STANDARD && it.selectedGroupId.isEmpty() }) }
    }
  }

  @Test
  fun `Should not let one failed attempt undo a grouping already in use`() {
    runBlocking {
      coEvery { groupings.getByShow(100) } returns ShowGrouping(100, ShowGrouping.STATUS_ALT, "abc", 1)

      repository.saveFailed(show)

      coVerify(exactly = 0) { groupings.upsert(any()) }
    }
  }

  @Test
  fun `Should record a failure for a show with no answer yet`() {
    runBlocking {
      coEvery { groupings.getByShow(100) } returns null

      repository.saveFailed(show)

      coVerify { groupings.upsert(match { it.status == ShowGrouping.STATUS_FAILED }) }
    }
  }

  @Test
  fun `Should remember a hint for a show nothing is known about`() {
    runBlocking {
      coEvery { groupings.getByShow(100) } returns null

      repository.seedHint(show, "abc")

      coVerify { groupings.upsert(ShowGrouping(100, ShowGrouping.STATUS_NOT_CHECKED, "abc", 0)) }
    }
  }

  @Test
  fun `Should never let a hint replace what this device already knows`() {
    runBlocking {
      coEvery { groupings.getByShow(100) } returns ShowGrouping(100, ShowGrouping.STATUS_STANDARD, "", 5)

      repository.seedHint(show, "abc")

      coVerify(exactly = 0) { groupings.upsert(any()) }
    }
  }

  @Test
  fun `Should ignore a blank hint`() {
    runBlocking {
      repository.seedHint(show, " ")

      coVerify(exactly = 0) { groupings.upsert(any()) }
    }
  }

  @Test
  fun `Should read the stored state back`() {
    runBlocking {
      coEvery { groupings.getByShow(100) } returns ShowGrouping(100, ShowGrouping.STATUS_ALT, "abc", 5)

      assertThat(repository.load(show)).isEqualTo(ShowGroupingState(show, ShowGroupingState.Status.ALT, "abc", 5))
    }
  }

  @Test
  fun `Should ask for a regroup only when the number of episodes changed since it was read`() {
    runBlocking {
      coEvery { groupings.getByShow(100) } returns ShowGrouping(100, ShowGrouping.STATUS_ALT, "abc", 5, episodesCount = 175)
      coEvery { episodes.countForShow(100) } returnsMany listOf(176, 175)

      assertThat(repository.hasEpisodesToRegroup(show)).isTrue()
      assertThat(repository.hasEpisodesToRegroup(show)).isFalse()
    }
  }

  @Test
  fun `Should not ask for a regroup under the standard numbering whatever the counts`() {
    runBlocking {
      coEvery { groupings.getByShow(100) } returns ShowGrouping(100, ShowGrouping.STATUS_STANDARD, "", 5, episodesCount = 0)
      coEvery { episodes.countForShow(100) } returns 40

      assertThat(repository.hasEpisodesToRegroup(show)).isFalse()
    }
  }

  @Test
  fun `Should remember how many episodes the show had when the grouping was read`() {
    runBlocking {
      coEvery { episodes.countForShow(100) } returns 175

      repository.saveAlternative(show, EpisodeGrouping("abc", listOf(EpisodeGrouping.Season(1, "S", listOf(EpisodeGrouping.Episode(10, 1))))))

      coVerify { groupings.upsert(match { it.status == ShowGrouping.STATUS_ALT && it.episodesCount == 175 }) }
    }
  }
}
