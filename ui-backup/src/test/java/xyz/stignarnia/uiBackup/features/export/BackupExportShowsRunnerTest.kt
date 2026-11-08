package xyz.stignarnia.uiBackup.features.export

import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import xyz.stignarnia.commonTest.UnconfinedCoroutineDispatchers
import xyz.stignarnia.dataLocal.LocalDataSource
import xyz.stignarnia.dataLocal.database.model.ShowGrouping
import xyz.stignarnia.dataLocal.sources.ArchiveShowsLocalDataSource
import xyz.stignarnia.dataLocal.sources.EpisodesLocalDataSource
import xyz.stignarnia.dataLocal.sources.MyShowsLocalDataSource
import xyz.stignarnia.dataLocal.sources.SeasonsLocalDataSource
import xyz.stignarnia.dataLocal.sources.ShowGroupingsLocalDataSource
import xyz.stignarnia.dataLocal.sources.ShowsLocalDataSource
import xyz.stignarnia.dataLocal.sources.WatchlistShowsLocalDataSource
import xyz.stignarnia.repository.OnHoldItemsRepository
import xyz.stignarnia.repository.PinnedItemsRepository
import xyz.stignarnia.repository.shows.ratings.ShowsRatingsRepository
import xyz.stignarnia.uiBackup.features.export.runners.BackupExportShowsRunner
import java.time.ZoneId
import java.time.ZonedDateTime
import xyz.stignarnia.dataLocal.database.model.Episode as EpisodeDb
import xyz.stignarnia.dataLocal.database.model.Show as ShowDb

class BackupExportShowsRunnerTest {
  private val myShows = mockk<MyShowsLocalDataSource>()
  private val watchlist = mockk<WatchlistShowsLocalDataSource>()
  private val hidden = mockk<ArchiveShowsLocalDataSource>()
  private val episodes = mockk<EpisodesLocalDataSource>()
  private val seasons = mockk<SeasonsLocalDataSource>()
  private val shows = mockk<ShowsLocalDataSource>()
  private val groupings = mockk<ShowGroupingsLocalDataSource>()
  private val localSource = mockk<LocalDataSource>()

  private lateinit var runner: BackupExportShowsRunner

  @Before
  fun setUp() {
    every { localSource.myShows } returns myShows
    every { localSource.watchlistShows } returns watchlist
    every { localSource.archiveShows } returns hidden
    every { localSource.episodes } returns episodes
    every { localSource.seasons } returns seasons
    every { localSource.shows } returns shows
    every { localSource.showGroupings } returns groupings

    coEvery { watchlist.getAll() } returns emptyList()
    coEvery { hidden.getAll() } returns emptyList()
    coEvery { seasons.getAllWatched() } returns emptyList()
    coEvery { shows.getAllTmdbIds(any()) } returns emptyMap()
    coEvery { groupings.getAll() } returns emptyList()

    val pinned = mockk<PinnedItemsRepository>().also { every { it.getAllShows() } returns emptyList() }
    val onHold = mockk<OnHoldItemsRepository>().also { every { it.getAll() } returns emptyList() }
    val ratings =
      mockk<ShowsRatingsRepository>().also {
        coEvery { it.loadShowsRatings() } returns emptyList()
        coEvery { it.loadSeasonsRatings() } returns emptyList()
        coEvery { it.loadEpisodesRatings() } returns emptyList()
      }

    runner = BackupExportShowsRunner(UnconfinedCoroutineDispatchers(), localSource, pinned, onHold, ratings)
  }

  private fun show(id: Long) =
    mockk<ShowDb>().also {
      every { it.idTmdb } returns id
      every { it.title } returns "Show $id"
      every { it.createdAt } returns 1_000
      every { it.updatedAt } returns 2_000
    }

  private fun watched(
    id: Long,
    show: Long,
    season: Int,
    number: Int,
  ) = mockk<EpisodeDb>().also {
    every { it.idTmdb } returns id
    every { it.idShowTmdb } returns show
    every { it.seasonNumber } returns season
    every { it.episodeNumber } returns number
    every { it.lastWatchedAt } returns ZonedDateTime.of(2026, 1, 1, 0, 0, 0, 0, ZoneId.of("UTC"))
  }

  @Test
  fun `Should write the episode id next to the standard numbers`() =
    runTest {
      coEvery { myShows.getAll() } returns emptyList()
      coEvery { episodes.getAllWatched() } returns listOf(watched(id = 900, show = 7, season = 1, number = 26))

      val episode = runner.run().progressEpisodes.single()

      assertThat(episode.episodeTmdbId).isEqualTo(900L)
      assertThat(episode.seasonNumber).isEqualTo(1)
      assertThat(episode.episodeNumber).isEqualTo(26)
    }

  @Test
  fun `Should pass on the group only of a show verified to use one`() =
    runTest {
      coEvery { myShows.getAll() } returns listOf(show(1), show(2), show(3), show(4))
      coEvery { episodes.getAllWatched() } returns emptyList()
      coEvery { groupings.getAll() } returns
        listOf(
          ShowGrouping(1, ShowGrouping.STATUS_ALT, "abc", 5),
          ShowGrouping(2, ShowGrouping.STATUS_STANDARD, "", 5),
          // Somebody else's claim, not yet checked here.
          ShowGrouping(3, ShowGrouping.STATUS_NOT_CHECKED, "def", 0),
        )

      val groups = runner.run().collectionHistory.associate { it.tmdbId to it.groupId }

      assertThat(groups).containsExactly(1L, "abc", 2L, null, 3L, null, 4L, null)
    }
}
