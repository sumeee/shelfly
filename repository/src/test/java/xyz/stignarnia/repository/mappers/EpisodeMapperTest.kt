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
}
