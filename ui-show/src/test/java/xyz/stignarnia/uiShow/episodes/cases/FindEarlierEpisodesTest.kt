package xyz.stignarnia.uiShow.episodes.cases

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import xyz.stignarnia.common.extensions.nowUtc
import xyz.stignarnia.uiModel.Episode
import xyz.stignarnia.uiModel.EpisodeBundle
import xyz.stignarnia.uiModel.IdTmdb
import xyz.stignarnia.uiModel.Ids
import xyz.stignarnia.uiModel.Season
import xyz.stignarnia.uiModel.Show
import java.time.ZonedDateTime

class FindEarlierEpisodesTest {
  private val show = Show.EMPTY.copy(ids = Ids.EMPTY.copy(tmdb = IdTmdb(100)))
  private val aired = nowUtc().minusDays(7)
  private val upcoming = nowUtc().plusDays(7)

  private fun episode(
    season: Int,
    number: Int,
    firstAired: ZonedDateTime? = aired,
  ) = Episode.EMPTY.copy(
    ids = Ids.EMPTY.copy(tmdb = IdTmdb(season * 100L + number)),
    season = season,
    number = number,
    firstAired = firstAired,
  )

  private fun season(
    number: Int,
    episodes: List<Episode>,
  ) = Season.EMPTY.copy(ids = Ids.EMPTY.copy(tmdb = IdTmdb(number + 1000L)), number = number, episodes = episodes)

  private val specials = season(0, listOf(episode(0, 1), episode(0, 2)))
  private val season1 = season(1, listOf(episode(1, 1), episode(1, 2), episode(1, 3)))
  private val season2 = season(2, listOf(episode(2, 1), episode(2, 2), episode(2, 3, firstAired = upcoming)))
  private val seasons = listOf(specials, season1, season2)

  private fun ids(bundles: List<EpisodeBundle>) = bundles.map { it.episode.ids.tmdb.id }

  @Test
  fun `Should return every earlier episode of the main seasons and none after it`() {
    val earlier = findEarlierEpisodes(EpisodeBundle(episode(2, 2), season2, show), seasons)

    assertThat(ids(earlier)).containsExactly(101L, 102L, 103L, 201L).inOrder()
  }

  @Test
  fun `Should leave specials out`() {
    val earlier = findEarlierEpisodes(EpisodeBundle(episode(1, 2), season1, show), seasons)

    assertThat(ids(earlier)).containsExactly(101L)
  }

  @Test
  fun `Should mark nothing earlier for a special`() {
    val earlier = findEarlierEpisodes(EpisodeBundle(episode(0, 2), specials, show), seasons)

    assertThat(earlier).isEmpty()
  }

  @Test
  fun `Should skip an earlier episode that has not aired`() {
    val reordered = season(2, listOf(episode(2, 1, firstAired = upcoming), episode(2, 2)))
    val earlier = findEarlierEpisodes(EpisodeBundle(episode(2, 2), reordered, show), listOf(season1, reordered))

    assertThat(ids(earlier)).containsExactly(101L, 102L, 103L).inOrder()
  }

  @Test
  fun `Should order by the alternative numbering when the show is displayed in it`() {
    // Standard episode 1x05 is shown as the first episode of alternative season 1, ahead of 1x01.
    val first = episode(1, 5).copy(altSeason = 1, altNumber = 1)
    val second = episode(1, 1).copy(altSeason = 1, altNumber = 2)
    val third = episode(1, 2).copy(altSeason = 1, altNumber = 3)
    val alternative = season(1, listOf(first, second, third))

    val earlier = findEarlierEpisodes(EpisodeBundle(third, alternative, show), listOf(alternative))

    assertThat(ids(earlier)).containsExactly(105L, 101L).inOrder()
  }
}
