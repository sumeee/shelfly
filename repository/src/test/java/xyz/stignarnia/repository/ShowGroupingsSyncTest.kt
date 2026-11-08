package xyz.stignarnia.repository

import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.impl.annotations.RelaxedMockK
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import xyz.stignarnia.common.ConfigVariant.SHOW_SYNC_COOLDOWN
import xyz.stignarnia.dataLocal.sources.EpisodesLocalDataSource
import xyz.stignarnia.dataLocal.sources.ShowGroupingsLocalDataSource
import xyz.stignarnia.dataRemote.catalog.model.EpisodeGroup
import xyz.stignarnia.dataRemote.catalog.model.EpisodeGroupEpisode
import xyz.stignarnia.dataRemote.catalog.model.EpisodeGroupSeason
import xyz.stignarnia.dataRemote.catalog.model.EpisodeGroupSummary
import xyz.stignarnia.dataRemote.tmdb.TmdbRemoteDataSource
import xyz.stignarnia.repository.common.BaseMockTest
import xyz.stignarnia.repository.shows.EpisodeGroupSelection
import xyz.stignarnia.repository.shows.ShowGroupingsRepository
import xyz.stignarnia.repository.shows.ShowGroupingsSync
import xyz.stignarnia.repository.shows.ShowGroupingsSync.Result
import xyz.stignarnia.repository.shows.toGrouping
import xyz.stignarnia.uiModel.EpisodeGrouping
import xyz.stignarnia.uiModel.IdTmdb
import xyz.stignarnia.uiModel.ShowGroupingState

class ShowGroupingsSyncTest : BaseMockTest() {
  @RelaxedMockK lateinit var tmdb: TmdbRemoteDataSource

  @RelaxedMockK lateinit var groupingsSource: ShowGroupingsLocalDataSource

  @RelaxedMockK lateinit var episodes: EpisodesLocalDataSource

  @RelaxedMockK lateinit var repository: ShowGroupingsRepository

  private lateinit var sync: ShowGroupingsSync

  private val show = IdTmdb(100)
  private val now = 10 * SHOW_SYNC_COOLDOWN

  @Before
  override fun setUp() {
    super.setUp()
    every { cloud.tmdb } returns tmdb
    every { database.episodes } returns episodes
    every { database.showGroupings } returns groupingsSource
    coEvery { episodes.getTotalCount(100) } returns 85
    coEvery { repository.load(show) } returns null
    coEvery { repository.hasEpisodesToRegroup(show) } returns false
    sync = ShowGroupingsSync(cloud, database, repository)
  }

  private fun summary(
    name: String,
    count: Int,
    id: String = name.lowercase(),
  ) = EpisodeGroupSummary(id = id, name = name, type = 6, episodeCount = count)

  private fun group(vararg seasons: EpisodeGroupSeason) = EpisodeGroup(id = "seasons", name = "Seasons", seasons = seasons.toList())

  private fun season(
    order: Int,
    name: String,
    vararg ids: Long,
  ) = EpisodeGroupSeason(order, name, ids.mapIndexed { index, id -> EpisodeGroupEpisode(id, index) })

  // Selection

  @Test
  fun `Should pick the group named Seasons whatever its case`() {
    val groups = listOf(summary("Story Arc", 66), summary(" seasons ", 170))

    assertThat(EpisodeGroupSelection.select(groups)?.name).isEqualTo(" seasons ")
  }

  @Test
  fun `Should ignore a group named Seasons that has no episodes`() {
    assertThat(EpisodeGroupSelection.select(listOf(summary("Seasons", 0)))).isNull()
  }

  @Test
  fun `Should ignore groups that are not named Seasons even when they sound alike`() {
    val groups = listOf(summary("Director's Cut Seasons", 20), summary("Seperate seasons", 20), summary("Season", 20))

    assertThat(EpisodeGroupSelection.select(groups)).isNull()
  }

  @Test
  fun `Should break a tie between several Seasons groups the same way on every device`() {
    val groups = listOf(summary("Seasons", 50, id = "c"), summary("Seasons", 90, id = "z"), summary("Seasons", 90, id = "b"))

    assertThat(EpisodeGroupSelection.select(groups)?.id).isEqualTo("b")
    assertThat(EpisodeGroupSelection.select(groups.reversed())?.id).isEqualTo("b")
  }

  // Mapping

  @Test
  fun `Should read the order of a group as the season number and number episodes from one`() {
    val grouping =
      group(
        season(order = 1, name = "Season 1", 11, 12),
        season(order = 0, name = "Specials", 99),
      ).toGrouping()!!

    assertThat(grouping.groupId).isEqualTo("seasons")
    assertThat(grouping.seasons.map { it.number to it.title }).containsExactly(0 to "Specials", 1 to "Season 1").inOrder()
    assertThat(grouping.seasons[0].episodes).containsExactly(EpisodeGrouping.Episode(99, 1))
    assertThat(grouping.seasons[1].episodes).containsExactly(EpisodeGrouping.Episode(11, 1), EpisodeGrouping.Episode(12, 2)).inOrder()
  }

  @Test
  fun `Should keep an episode listed twice only in the first season and drop a season it empties`() {
    val grouping = group(season(1, "One", 11), season(2, "Two", 11), season(3, "Three", 31)).toGrouping()!!

    assertThat(grouping.seasons.map { it.number }).containsExactly(1, 3).inOrder()
  }

  @Test
  fun `Should map a group with no episodes to nothing`() {
    assertThat(group(season(1, "One")).toGrouping()).isNull()
    assertThat(group().toGrouping()).isNull()
  }

  // Refresh

  @Test
  fun `Should store the alternative grouping of a show that has one`() {
    runBlocking {
      coEvery { tmdb.fetchEpisodeGroups(100) } returns listOf(summary("Story Arc", 66), summary("Seasons", 170, id = "seasons"))
      coEvery { tmdb.fetchEpisodeGroup("seasons") } returns group(season(1, "One", 11, 12))

      val result = sync.refresh(show, now)

      assertThat(result).isEqualTo(Result.ALTERNATIVE)
      coVerify {
        repository.saveAlternative(
          show,
          match {
            it.groupId == "seasons" && it.seasons
              .single()
              .episodes.size == 2
          },
        )
      }
    }
  }

  @Test
  fun `Should record the standard numbering for a show without a Seasons group`() {
    runBlocking {
      coEvery { tmdb.fetchEpisodeGroups(100) } returns listOf(summary("Story Arc", 66))

      val result = sync.refresh(show, now)

      assertThat(result).isEqualTo(Result.STANDARD)
      coVerify { repository.saveStandard(show) }
      coVerify(exactly = 0) { tmdb.fetchEpisodeGroup(any()) }
    }
  }

  @Test
  fun `Should record a failure instead of throwing when TMDB cannot be read`() {
    runBlocking {
      coEvery { tmdb.fetchEpisodeGroups(100) } throws java.io.IOException("offline")

      val result = sync.refresh(show, now)

      assertThat(result).isEqualTo(Result.FAILED)
      coVerify { repository.saveFailed(show) }
      coVerify(exactly = 0) { repository.saveStandard(any()) }
    }
  }

  @Test
  fun `Should not call a listed group with nothing usable an answer about the show`() {
    runBlocking {
      coEvery { tmdb.fetchEpisodeGroups(100) } returns listOf(summary("Seasons", 10, id = "seasons"))
      coEvery { tmdb.fetchEpisodeGroup("seasons") } returns group()

      assertThat(sync.refresh(show, now)).isEqualTo(Result.FAILED)
      coVerify { repository.saveFailed(show) }
      coVerify(exactly = 0) { repository.saveStandard(any()) }
    }
  }

  @Test
  fun `Should leave a show alone that has no episodes to attach a grouping to`() {
    runBlocking {
      coEvery { episodes.getTotalCount(100) } returns 0

      assertThat(sync.refresh(show, now)).isEqualTo(Result.SKIPPED)
      coVerify(exactly = 0) { tmdb.fetchEpisodeGroups(any()) }
    }
  }

  // When it is due

  private fun stateOf(
    status: ShowGroupingState.Status,
    checkedAt: Long,
  ) = ShowGroupingState(show, status, "seasons", checkedAt)

  @Test
  fun `Should not ask TMDB again inside the cooldown`() {
    runBlocking {
      coEvery { repository.load(show) } returns stateOf(ShowGroupingState.Status.ALT, now - SHOW_SYNC_COOLDOWN + 1)

      assertThat(sync.refresh(show, now)).isEqualTo(Result.SKIPPED)
      coVerify(exactly = 0) { tmdb.fetchEpisodeGroups(any()) }
    }
  }

  @Test
  fun `Should ask again once the cooldown has passed`() {
    runBlocking {
      coEvery { repository.load(show) } returns stateOf(ShowGroupingState.Status.STANDARD, now - SHOW_SYNC_COOLDOWN)
      coEvery { tmdb.fetchEpisodeGroups(100) } returns emptyList()

      assertThat(sync.refresh(show, now)).isEqualTo(Result.STANDARD)
    }
  }

  @Test
  fun `Should ask again inside the cooldown when episodes were added since the grouping was read`() {
    runBlocking {
      coEvery { repository.load(show) } returns stateOf(ShowGroupingState.Status.ALT, now)
      coEvery { repository.hasEpisodesToRegroup(show) } returns true
      coEvery { tmdb.fetchEpisodeGroups(100) } returns emptyList()

      assertThat(sync.refresh(show, now)).isEqualTo(Result.STANDARD)
    }
  }

  @Test
  fun `Should check a show at once when only a hint from a backup exists`() {
    runBlocking {
      coEvery { repository.load(show) } returns stateOf(ShowGroupingState.Status.NOT_CHECKED, now)
      coEvery { tmdb.fetchEpisodeGroups(100) } returns emptyList()

      assertThat(sync.refresh(show, now)).isEqualTo(Result.STANDARD)
    }
  }

  @Test
  fun `Should not retry a failed attempt inside the cooldown`() {
    runBlocking {
      coEvery { repository.load(show) } returns stateOf(ShowGroupingState.Status.FAILED, now - 1)

      assertThat(sync.refresh(show, now)).isEqualTo(Result.SKIPPED)
    }
  }
}
