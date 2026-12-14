package xyz.stignarnia.repository

import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.impl.annotations.RelaxedMockK
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import xyz.stignarnia.dataLocal.sources.EpisodesLocalDataSource
import xyz.stignarnia.dataLocal.sources.EpisodesSyncLogLocalDataSource
import xyz.stignarnia.dataLocal.sources.SeasonsLocalDataSource
import xyz.stignarnia.repository.common.BaseMockTest
import xyz.stignarnia.repository.shows.MyShowsRepository
import xyz.stignarnia.repository.shows.ShowsRepository
import xyz.stignarnia.repository.trakt.TraktAirTimesProvider
import xyz.stignarnia.uiModel.Episode
import xyz.stignarnia.uiModel.EpisodeBundle
import xyz.stignarnia.uiModel.IdTmdb
import xyz.stignarnia.uiModel.Ids
import xyz.stignarnia.uiModel.Season
import xyz.stignarnia.uiModel.SeasonBundle
import xyz.stignarnia.uiModel.Show
import xyz.stignarnia.dataLocal.database.model.Episode as EpisodeDb
import xyz.stignarnia.dataLocal.database.model.Season as SeasonDb

class EpisodesManagerTest : BaseMockTest() {
  @RelaxedMockK lateinit var showsRepository: ShowsRepository

  @RelaxedMockK lateinit var myShows: MyShowsRepository

  @RelaxedMockK lateinit var episodesSource: EpisodesLocalDataSource

  @RelaxedMockK lateinit var seasonsSource: SeasonsLocalDataSource

  @RelaxedMockK lateinit var syncLogSource: EpisodesSyncLogLocalDataSource

  @RelaxedMockK lateinit var traktAirTimes: TraktAirTimesProvider

  private lateinit var manager: EpisodesManager

  private val show = Show.EMPTY.copy(ids = Ids.EMPTY.copy(tmdb = IdTmdb(100)))

  @Before
  override fun setUp() {
    super.setUp()
    every { showsRepository.myShows } returns myShows
    coEvery { traktAirTimes.load(any()) } returns null
    manager = EpisodesManager(showsRepository, episodesSource, seasonsSource, syncLogSource, transactions, mappers, traktAirTimes)
  }

  private fun episodeDb(
    id: Long,
    isWatched: Boolean = false,
  ) = EpisodeDb(
    idTmdb = id,
    idSeason = 500,
    idShowTmdb = 100,
    idShowTvdb = -1,
    idShowImdb = "",
    seasonNumber = 1,
    episodeNumber = id.toInt(),
    episodeNumberAbs = null,
    episodeOverview = "",
    title = "",
    firstAired = null,
    commentsCount = 0,
    rating = 0F,
    runtime = 0,
    votesCount = 0,
    isWatched = isWatched,
    lastExportedAt = null,
    lastWatchedAt = null,
  )

  private fun seasonDb(episodesCount: Int) =
    SeasonDb(
      idTmdb = 500,
      idShowTmdb = 100,
      seasonNumber = 1,
      seasonTitle = "",
      seasonOverview = "",
      seasonFirstAired = null,
      episodesCount = episodesCount,
      episodesAiredCount = episodesCount,
      rating = null,
      isWatched = false,
    )

  // An episode of standard season 500, shown inside season 2 of an alternative grouping.
  private val altEpisode =
    Episode.EMPTY.copy(
      ids = Ids.EMPTY.copy(tmdb = IdTmdb(2)),
      season = 1,
      number = 2,
      seasonId = IdTmdb(500),
      altSeason = 2,
      altNumber = 1,
    )

  private val altSeason = Season.EMPTY.copy(ids = Ids.EMPTY, number = 2, episodeCount = 5, episodes = listOf(altEpisode))

  @Test
  fun `Should flag the standard season of an episode watched from an alternative season`() {
    runBlocking {
      coEvery { episodesSource.getById(100, 2) } returns episodeDb(2)
      coEvery { episodesSource.getAllForSeason(500) } returns listOf(episodeDb(1, isWatched = true), episodeDb(2, isWatched = true))
      coEvery { seasonsSource.getById(500) } returns seasonDb(episodesCount = 2)

      manager.setEpisodeWatched(EpisodeBundle(altEpisode, altSeason, show), customDate = null)

      coVerify { episodesSource.setWatched(listOf(2), any()) }
      coVerify(exactly = 1) { seasonsSource.update(listOf(seasonDb(2).copy(isWatched = true))) }
      // The alternative season is not a row, so nothing may be written under its number.
      coVerify(exactly = 0) { seasonsSource.upsert(any()) }
    }
  }

  @Test
  fun `Should leave the standard season unfinished while an episode of it is unwatched`() {
    runBlocking {
      coEvery { episodesSource.getById(100, 2) } returns episodeDb(2)
      coEvery { episodesSource.getAllForSeason(500) } returns listOf(episodeDb(1), episodeDb(2, isWatched = true))
      coEvery { seasonsSource.getById(500) } returns seasonDb(episodesCount = 2)

      manager.setEpisodeWatched(EpisodeBundle(altEpisode, altSeason, show), customDate = null)

      coVerify { seasonsSource.update(listOf(seasonDb(2).copy(isWatched = false))) }
    }
  }

  @Test
  fun `Should keep rewriting the season it is shown in when that is the standard one`() {
    runBlocking {
      val standardSeason = Season.EMPTY.copy(ids = Ids.EMPTY.copy(tmdb = IdTmdb(500)), number = 1, episodeCount = 2, title = "Fresh")
      val episode = altEpisode.copy(altSeason = null, altNumber = null)
      coEvery { episodesSource.getById(100, 2) } returns episodeDb(2)
      coEvery { episodesSource.getAllForSeason(500) } returns listOf(episodeDb(1, isWatched = true), episodeDb(2, isWatched = true))
      coEvery { seasonsSource.getById(500) } returns seasonDb(episodesCount = 2)

      manager.setEpisodeWatched(EpisodeBundle(episode, standardSeason, show), customDate = null)

      coVerify { seasonsSource.update(match { it.single().seasonTitle == "Fresh" && it.single().isWatched }) }
    }
  }

  private fun groupingSeason(vararg ids: Long) =
    Season.EMPTY.copy(
      ids = Ids.EMPTY,
      number = 2,
      episodeCount = ids.size,
      episodes = ids.map { Episode.EMPTY.copy(ids = Ids.EMPTY.copy(tmdb = IdTmdb(it)), seasonId = IdTmdb(500)) },
    )

  @Test
  fun `Should mark the episodes of an alternative season watched by their own ids`() {
    runBlocking {
      coEvery { episodesSource.getAll(listOf(1, 2)) } returns listOf(episodeDb(1), episodeDb(2))
      coEvery { episodesSource.getAllForSeason(500) } returns listOf(episodeDb(1, isWatched = true), episodeDb(2, isWatched = true))
      coEvery { seasonsSource.getById(500) } returns seasonDb(episodesCount = 2)

      val added = manager.setSeasonWatched(SeasonBundle(groupingSeason(1, 2), show), customDate = null)

      assertThat(added.map { it.ids.tmdb.id }).containsExactly(1L, 2L)
      coVerify { episodesSource.setWatched(listOf(1, 2), any()) }
      // The standard season is finished because its stored episodes are, not because the screen said so.
      coVerify(exactly = 1) { seasonsSource.update(listOf(seasonDb(2).copy(isWatched = true))) }
      // The alternative season has no id of its own to look anything up by or to store.
      coVerify(exactly = 0) { episodesSource.getAllForSeason(-1) }
      coVerify(exactly = 0) { seasonsSource.upsert(any()) }
    }
  }

  @Test
  fun `Should leave the standard season unfinished when an alternative season covers only part of it`() {
    runBlocking {
      coEvery { episodesSource.getAll(listOf(1)) } returns listOf(episodeDb(1))
      coEvery { episodesSource.getAllForSeason(500) } returns listOf(episodeDb(1, isWatched = true), episodeDb(2))
      coEvery { seasonsSource.getById(500) } returns seasonDb(episodesCount = 2)

      manager.setSeasonWatched(SeasonBundle(groupingSeason(1), show), customDate = null)

      // It was not finished before either, so there is nothing to write.
      coVerify(exactly = 0) { seasonsSource.update(any()) }
    }
  }

  @Test
  fun `Should not build an episode for an alternative season when its standard season is not stored`() {
    runBlocking {
      coEvery { episodesSource.getAll(listOf(1)) } returns emptyList()
      coEvery { seasonsSource.getById(500) } returns null

      val added = manager.setSeasonWatched(SeasonBundle(groupingSeason(1), show), customDate = null)

      assertThat(added).isEmpty()
      coVerify { episodesSource.upsert(emptyList()) }
    }
  }

  @Test
  fun `Should clear the watched episodes of an alternative season and reopen the standard season`() {
    runBlocking {
      coEvery { episodesSource.getAll(listOf(1, 2)) } returns listOf(episodeDb(1, isWatched = true), episodeDb(2))
      coEvery { episodesSource.getAllForSeason(500) } returns listOf(episodeDb(1), episodeDb(2))
      coEvery { seasonsSource.getById(500) } returns seasonDb(episodesCount = 2).copy(isWatched = true)

      manager.setSeasonUnwatched(SeasonBundle(groupingSeason(1, 2), show))

      coVerify { episodesSource.setUnwatched(listOf(1)) }
      coVerify { seasonsSource.update(listOf(seasonDb(2).copy(isWatched = false))) }
      coVerify(exactly = 0) { seasonsSource.delete(any()) }
    }
  }

  @Test
  fun `Should keep looking a standard season up by its id`() {
    runBlocking {
      val standard = Season.EMPTY.copy(ids = Ids.EMPTY.copy(tmdb = IdTmdb(500)), number = 1, episodeCount = 2, episodes = listOf(altEpisode))
      coEvery { episodesSource.getAllForSeason(500) } returns listOf(episodeDb(2))

      manager.setSeasonWatched(SeasonBundle(standard, show), customDate = null)

      coVerify { episodesSource.getAllForSeason(500) }
      coVerify(exactly = 0) { episodesSource.getAll(any()) }
    }
  }

  @Test
  fun `Should lay the stored alternative numbers and standard season over fetched episodes`() {
    runBlocking {
      val fetched = Episode.EMPTY.copy(ids = Ids.EMPTY.copy(tmdb = IdTmdb(2)), season = 1, number = 2)
      val untouched = Episode.EMPTY.copy(ids = Ids.EMPTY.copy(tmdb = IdTmdb(3)), season = 1, number = 3)
      val season = Season.EMPTY.copy(episodes = listOf(fetched, untouched))
      coEvery { episodesSource.getAllByShowId(100) } returns listOf(episodeDb(2).copy(altSeasonNumber = 2, altEpisodeNumber = 1))

      val result = manager.withStoredData(100, listOf(season)).single().episodes

      assertThat(result[0].altSeason).isEqualTo(2)
      assertThat(result[0].altNumber).isEqualTo(1)
      assertThat(result[0].seasonId).isEqualTo(IdTmdb(500))
      // The standard numbers are the fetched ones, whatever the overlay says.
      assertThat(result[0].season).isEqualTo(1)
      assertThat(result[0].number).isEqualTo(2)
      assertThat(result[1]).isEqualTo(untouched)
    }
  }

  @Test
  fun `Should still look up air times on Trakt when only alternative numbers are stored`() {
    runBlocking {
      val fetched = Episode.EMPTY.copy(ids = Ids.EMPTY.copy(tmdb = IdTmdb(2)), season = 1, number = 2)
      coEvery { episodesSource.getAllByShowId(100) } returns listOf(episodeDb(2).copy(altSeasonNumber = 2, altEpisodeNumber = 1))

      manager.withStoredData(100, listOf(Season.EMPTY.copy(episodes = listOf(fetched))))

      coVerify { traktAirTimes.load(100) }
    }
  }

  @Test
  fun `Should keep the specials of the alternative numbering watched when unwatching all but specials`() {
    runBlocking {
      val special = episodeDb(1, isWatched = true).copy(altSeasonNumber = 0, altEpisodeNumber = 1)
      val regular = episodeDb(2, isWatched = true).copy(altSeasonNumber = 1, altEpisodeNumber = 1)
      coEvery { episodesSource.getAllByShowId(100) } returns listOf(special, regular)
      coEvery { seasonsSource.getAllByShowId(100) } returns listOf(seasonDb(2).copy(isWatched = true))
      coEvery { seasonsSource.getById(500) } returns seasonDb(2).copy(isWatched = false)
      coEvery { episodesSource.getAllForSeason(500) } returns listOf(special, regular.copy(isWatched = false))

      manager.setAllUnwatched(IdTmdb(100), skipSpecials = true)

      coVerify { episodesSource.setUnwatched(listOf(2L)) }
    }
  }

  @Test
  fun `Should leave already watched episodes alone when marking several`() {
    runBlocking {
      val season = Season.EMPTY.copy(ids = Ids.EMPTY.copy(tmdb = IdTmdb(500)), number = 1, episodeCount = 2)
      val first = Episode.EMPTY.copy(ids = Ids.EMPTY.copy(tmdb = IdTmdb(1)), season = 1, number = 1, seasonId = IdTmdb(500))
      val second = first.copy(ids = Ids.EMPTY.copy(tmdb = IdTmdb(2)), number = 2)
      coEvery { episodesSource.getById(100, 1) } returns episodeDb(1, isWatched = true)
      coEvery { episodesSource.getById(100, 2) } returns episodeDb(2)
      coEvery { episodesSource.getAllForSeason(500) } returns listOf(episodeDb(1, isWatched = true), episodeDb(2, isWatched = true))
      coEvery { seasonsSource.getById(500) } returns seasonDb(episodesCount = 2)

      manager.setEpisodesWatched(listOf(EpisodeBundle(first, season, show), EpisodeBundle(second, season, show)), customDate = null)

      coVerify(exactly = 1) { episodesSource.setWatched(listOf(2), any()) }
      // Rewriting it would replace the date it was really watched on.
      coVerify(exactly = 0) { episodesSource.setWatched(listOf(1), any()) }
    }
  }
}
