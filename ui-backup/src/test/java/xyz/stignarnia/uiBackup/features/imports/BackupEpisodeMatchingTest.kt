package xyz.stignarnia.uiBackup.features.imports

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import xyz.stignarnia.uiBackup.model.BackupEpisode

class BackupEpisodeMatchingTest {
  private fun entry(
    season: Int,
    number: Int,
    id: Long? = null,
  ) = BackupEpisode(showTmdbId = 1, episodeNumber = number, seasonNumber = season, addedAt = null, episodeTmdbId = id)

  @Test
  fun `Should match by episode id even when TMDB moved the numbers`() {
    val watched = entry(season = 1, number = 26, id = 900)
    val index = BackupEpisodeIndex(listOf(watched), remoteIds = setOf(900))

    assertThat(index.find(tmdbId = 900, season = 2, number = 1)).isEqualTo(watched)
  }

  @Test
  fun `Should not give an episode the mark of another one that held its numbers`() {
    // Episode 901 now sits where 900 used to be, and 900 has moved on.
    val watched = entry(season = 1, number = 26, id = 900)
    val index = BackupEpisodeIndex(listOf(watched), remoteIds = setOf(900, 901))

    assertThat(index.find(tmdbId = 901, season = 1, number = 26)).isNull()
    assertThat(index.find(tmdbId = 900, season = 1, number = 27)).isEqualTo(watched)
  }

  @Test
  fun `Should fall back to the numbers for an episode TMDB replaced under a new id`() {
    val watched = entry(season = 1, number = 26, id = 900)
    val index = BackupEpisodeIndex(listOf(watched), remoteIds = setOf(950))

    assertThat(index.find(tmdbId = 950, season = 1, number = 26)).isEqualTo(watched)
  }

  @Test
  fun `Should match a file written before episode ids by the numbers`() {
    val watched = entry(season = 1, number = 26)
    val index = BackupEpisodeIndex(listOf(watched), remoteIds = setOf(900))

    assertThat(index.find(tmdbId = 900, season = 1, number = 26)).isEqualTo(watched)
    assertThat(index.find(tmdbId = 901, season = 1, number = 27)).isNull()
  }

  @Test
  fun `Should find a stored episode by id first and by the numbers otherwise`() {
    data class Stored(
      val id: Long,
      val season: Int,
      val number: Int,
    )

    val moved = Stored(id = 900, season = 2, number = 1)
    val other = Stored(id = 901, season = 1, number = 26)
    val stored = listOf(other, moved)

    val byId = entry(season = 1, number = 26, id = 900).findIn(stored, { it.id }, { it.season }, { it.number })
    val byNumbers = entry(season = 1, number = 26).findIn(stored, { it.id }, { it.season }, { it.number })
    val unknownId = entry(season = 1, number = 26, id = 777).findIn(stored, { it.id }, { it.season }, { it.number })

    assertThat(byId).isEqualTo(moved)
    assertThat(byNumbers).isEqualTo(other)
    assertThat(unknownId).isEqualTo(other)
  }
}
