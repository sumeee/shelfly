package xyz.stignarnia.repository.mappers

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import xyz.stignarnia.uiModel.Episode
import xyz.stignarnia.uiModel.IdTmdb
import xyz.stignarnia.uiModel.Ids
import xyz.stignarnia.uiModel.Season

class EpisodeMapperTest {
  private val mapper = EpisodeMapper(IdsMapper())

  @Test
  fun `Should keep the episode's own id through a database round trip`() {
    // Taking the show's id instead made every episode of a show write to one row, so checking a second episode overwrote the first.
    val episode = Episode.EMPTY.copy(ids = Ids.EMPTY.copy(tmdb = IdTmdb(2915567)), season = 1, number = 2)
    val season = Season.EMPTY.copy(ids = Ids.EMPTY.copy(tmdb = IdTmdb(191014)), number = 1)

    val stored = mapper.toDatabase(episode, season, IdTmdb(123542), isWatched = true, lastExportedAt = null, lastWatchedAt = null)

    assertThat(mapper.fromDatabase(stored).ids.tmdb).isEqualTo(IdTmdb(2915567))
  }

  @Test
  fun `Should store an episode under its own standard season when shown inside a season of the alternative grouping`() {
    // The season on screen was season 2 of the grouping, which is no row of the seasons table.
    // Taking its id and number wrote them over the episode's standard ones.
    val episode =
      Episode.EMPTY.copy(
        ids = Ids.EMPTY.copy(tmdb = IdTmdb(2915567)),
        season = 1,
        number = 26,
        seasonId = IdTmdb(191014),
        altSeason = 2,
        altNumber = 1,
      )
    val groupSeason = Season.EMPTY.copy(ids = Ids.EMPTY, number = 2)

    val stored = mapper.toDatabase(episode, groupSeason, IdTmdb(123542), isWatched = true, lastExportedAt = null, lastWatchedAt = null)

    assertThat(stored.idSeason).isEqualTo(191014)
    assertThat(stored.seasonNumber).isEqualTo(1)
    assertThat(stored.episodeNumber).isEqualTo(26)
    assertThat(stored.altSeasonNumber).isEqualTo(2)
    assertThat(stored.altEpisodeNumber).isEqualTo(1)
  }

  @Test
  fun `Should fall back to the given season for an episode that does not know its own`() {
    val episode = Episode.EMPTY.copy(ids = Ids.EMPTY.copy(tmdb = IdTmdb(1)), season = -1, number = 3)
    val season = Season.EMPTY.copy(ids = Ids.EMPTY.copy(tmdb = IdTmdb(191014)), number = 4)

    val stored = mapper.toDatabase(episode, season, IdTmdb(123542), isWatched = false, lastExportedAt = null, lastWatchedAt = null)

    assertThat(stored.idSeason).isEqualTo(191014)
    assertThat(stored.seasonNumber).isEqualTo(4)
  }

  @Test
  fun `Should carry the standard season and alternative numbers through a database round trip`() {
    val episode =
      Episode.EMPTY.copy(
        ids = Ids.EMPTY.copy(tmdb = IdTmdb(2915567)),
        season = 1,
        number = 26,
        seasonId = IdTmdb(191014),
        altSeason = 2,
        altNumber = 1,
      )
    val season = Season.EMPTY.copy(ids = Ids.EMPTY.copy(tmdb = IdTmdb(191014)), number = 1)

    val restored = mapper.fromDatabase(mapper.toDatabase(episode, season, IdTmdb(1), false, null, null))

    assertThat(restored.seasonId).isEqualTo(IdTmdb(191014))
    assertThat(restored.altSeason).isEqualTo(2)
    assertThat(restored.altNumber).isEqualTo(1)
    assertThat(restored.season).isEqualTo(1)
    assertThat(restored.number).isEqualTo(26)
  }
}
