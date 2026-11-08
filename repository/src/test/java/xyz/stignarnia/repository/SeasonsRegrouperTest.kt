package xyz.stignarnia.repository

import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Test
import xyz.stignarnia.repository.shows.SeasonsRegrouper
import xyz.stignarnia.repository.shows.ShowGroupingsRepository
import xyz.stignarnia.uiModel.Episode
import xyz.stignarnia.uiModel.IdTmdb
import xyz.stignarnia.uiModel.Ids
import xyz.stignarnia.uiModel.Season
import xyz.stignarnia.uiModel.ShowGroupingState
import java.time.ZonedDateTime

class SeasonsRegrouperTest {
  private val showId = IdTmdb(100)

  private fun episode(
    id: Long,
    altSeason: Int?,
    altNumber: Int?,
    firstAired: ZonedDateTime? = null,
  ) = Episode.EMPTY.copy(
    ids = Ids.EMPTY.copy(tmdb = IdTmdb(id)),
    season = 1,
    number = id.toInt(),
    seasonId = IdTmdb(500),
    altSeason = altSeason,
    altNumber = altNumber,
    firstAired = firstAired,
  )

  private val standard =
    Season.EMPTY.copy(
      ids = Ids.EMPTY.copy(tmdb = IdTmdb(500)),
      number = 1,
      episodes =
        listOf(
          episode(1, 2, 2),
          episode(2, 1, 1),
          episode(3, 2, 1),
          episode(4, null, null),
        ),
    )

  @Test
  fun `Should group episodes by alternative season ordered by alternative number`() {
    val seasons = SeasonsRegrouper.regroup(listOf(standard), mapOf(1 to "First", 2 to "Second"))

    assertThat(seasons.map { it.number }).containsExactly(1, 2).inOrder()
    assertThat(seasons.map { it.title }).containsExactly("First", "Second").inOrder()
    assertThat(seasons[1].episodes.map { it.ids.tmdb.id }).containsExactly(3L, 1L).inOrder()
    assertThat(seasons.map { it.episodeCount }).containsExactly(1, 2).inOrder()
  }

  @Test
  fun `Should leave out episodes the group does not list`() {
    val seasons = SeasonsRegrouper.regroup(listOf(standard), emptyMap())

    assertThat(seasons.flatMap { it.episodes }.map { it.ids.tmdb.id }).doesNotContain(4L)
  }

  @Test
  fun `Should give every grouped season a distinct negative id`() {
    val seasons = SeasonsRegrouper.regroup(listOf(standard), emptyMap())

    assertThat(seasons.map { it.ids.tmdb.id }.distinct()).hasSize(2)
    assertThat(seasons.all { it.ids.tmdb.id < 0 }).isTrue()
  }

  @Test
  fun `Should count aired episodes and find the first air date`() {
    val past = ZonedDateTime.now().minusDays(10)
    val future = ZonedDateTime.now().plusDays(10)
    val season = standard.copy(episodes = listOf(episode(1, 1, 1, past), episode(2, 1, 2, future)))

    val grouped = SeasonsRegrouper.regroup(listOf(season), emptyMap()).single()

    assertThat(grouped.airedEpisodes).isEqualTo(1)
    assertThat(grouped.firstAired).isEqualTo(past)
  }

  @Test
  fun `Should return the standard seasons of a show that does not use a grouping`() {
    val repository = mockk<ShowGroupingsRepository>()
    coEvery { repository.load(showId) } returns ShowGroupingState(showId, ShowGroupingState.Status.STANDARD, "", 0)

    val seasons = runBlocking { SeasonsRegrouper(repository).regroup(showId, listOf(standard)) }

    assertThat(seasons).containsExactly(standard)
  }

  @Test
  fun `Should return the standard seasons of a show that was never looked at`() {
    val repository = mockk<ShowGroupingsRepository>()
    coEvery { repository.load(showId) } returns null

    val seasons = runBlocking { SeasonsRegrouper(repository).regroup(showId, listOf(standard)) }

    assertThat(seasons).containsExactly(standard)
  }

  @Test
  fun `Should regroup a show that uses its alternative grouping`() {
    val repository = mockk<ShowGroupingsRepository>()
    coEvery { repository.load(showId) } returns ShowGroupingState(showId, ShowGroupingState.Status.ALT, "g", 0)
    coEvery { repository.loadSeasonTitles(showId) } returns mapOf(1 to "One")

    val seasons = runBlocking { SeasonsRegrouper(repository).regroup(showId, listOf(standard)) }

    assertThat(seasons.map { it.number }).containsExactly(1, 2).inOrder()
    assertThat(seasons.first().title).isEqualTo("One")
  }

  @Test
  fun `Should read an episode under its alternative numbers when it has them`() {
    val alt = episode(1, 3, 7)
    val plain = episode(2, null, null)

    assertThat(alt.displaySeason).isEqualTo(3)
    assertThat(alt.displayNumber).isEqualTo(7)
    assertThat(plain.displaySeason).isEqualTo(1)
    assertThat(plain.displayNumber).isEqualTo(2)
  }
}
