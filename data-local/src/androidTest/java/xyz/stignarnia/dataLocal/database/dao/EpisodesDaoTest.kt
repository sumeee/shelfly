
package xyz.stignarnia.dataLocal.database.dao

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import xyz.stignarnia.dataLocal.database.dao.helpers.TestData
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(AndroidJUnit4::class)
class EpisodesDaoTest : BaseDaoTest() {
  private val UTC = ZoneId.of("UTC")

  @Test
  fun shouldStoreEpisodesForSeason() {
    runBlocking {
      val season = TestData.createSeason()
      val episode1 = TestData.createEpisode().copy(idTmdb = 1)
      val episode2 = TestData.createEpisode().copy(idTmdb = 2)

      database.seasonsDao().upsert(listOf(season))
      database.episodesDao().upsert(listOf(episode1, episode2))

      val result = database.episodesDao().getAllForSeason(1)
      assertThat(result).containsExactlyElementsIn(listOf(episode1, episode2))
    }
  }

  @Test
  fun shouldUpdateEpisodeIfAlreadyExists() {
    runBlocking {
      val season = TestData.createSeason()
      val episode1 = TestData.createEpisode().copy(idTmdb = 1)
      val episode2 = TestData.createEpisode().copy(idTmdb = 2)

      database.seasonsDao().upsert(listOf(season))
      database.episodesDao().upsert(listOf(episode1, episode2))

      val result = database.episodesDao().getAllForSeason(1)
      assertThat(result).containsExactlyElementsIn(listOf(episode1, episode2))

      val updated = episode2.copy(title = "Updated")
      database.episodesDao().upsert(listOf(episode1, updated))

      val result2 = database.episodesDao().getAllForSeason(1)
      assertThat(result2).containsExactlyElementsIn(listOf(episode1, updated))
    }
  }

  @Test
  fun shouldStoreEpisodesForShows() {
    runBlocking {
      val show1 = TestData.createShow().copy(idTmdb = 1)
      val show2 = TestData.createShow().copy(idTmdb = 2)

      val season1 = TestData.createSeason().copy(idShowTmdb = show1.idTmdb)
      val season2 = TestData.createSeason().copy(idShowTmdb = show2.idTmdb)

      val episode1 =
        TestData.createEpisode().copy(
          idTmdb = 1,
          idShowTmdb = show1.idTmdb,
          idSeason = season1.idTmdb,
        )
      val episode2 =
        TestData.createEpisode().copy(
          idTmdb = 2,
          idShowTmdb = show2.idTmdb,
          idSeason = season2.idTmdb,
        )

      database.showsDao().upsert(listOf(show1, show2))
      database.seasonsDao().upsert(listOf(season1, season2))
      database.episodesDao().upsert(listOf(episode1, episode2))

      val result2 = database.episodesDao().getAllByShowId(2)
      assertThat(result2).containsExactlyElementsIn(listOf(episode2))
    }
  }

  @Test
  fun shouldReturnWatchedIdsForShow() {
    runBlocking {
      val show = TestData.createShow().copy(idTmdb = 1)

      val season1 = TestData.createSeason().copy(idShowTmdb = show.idTmdb)
      val season2 = TestData.createSeason().copy(idShowTmdb = show.idTmdb)

      val episode1 =
        TestData.createEpisode().copy(
          idTmdb = 1,
          idShowTmdb = show.idTmdb,
          idSeason = season1.idTmdb,
          isWatched = true,
        )
      val episode2 =
        TestData.createEpisode().copy(
          idTmdb = 2,
          idShowTmdb = show.idTmdb,
          idSeason = season2.idTmdb,
          isWatched = false,
        )

      database.showsDao().upsert(listOf(show))
      database.seasonsDao().upsert(listOf(season1, season2))
      database.episodesDao().upsert(listOf(episode1, episode2))

      val result = database.episodesDao().getAllWatchedIdsForShows(listOf(show.idTmdb))
      assertThat(result).containsExactlyElementsIn(listOf(episode1.idTmdb))
    }
  }

  @Test
  fun shouldDeleteAllUnwatchedForShow() {
    runBlocking {
      val show = TestData.createShow().copy(idTmdb = 1)

      val season1 = TestData.createSeason().copy(idShowTmdb = show.idTmdb)
      val season2 = TestData.createSeason().copy(idShowTmdb = show.idTmdb)

      val episode1 =
        TestData.createEpisode().copy(
          idTmdb = 1,
          idShowTmdb = show.idTmdb,
          idSeason = season1.idTmdb,
          isWatched = true,
        )
      val episode2 =
        TestData.createEpisode().copy(
          idTmdb = 2,
          idShowTmdb = show.idTmdb,
          idSeason = season2.idTmdb,
          isWatched = false,
        )

      database.showsDao().upsert(listOf(show))
      database.seasonsDao().upsert(listOf(season1, season2))
      database.episodesDao().upsert(listOf(episode1, episode2))

      val result = database.episodesDao().getAllByShowId(show.idTmdb)
      assertThat(result).containsExactlyElementsIn(listOf(episode1, episode2))

      database.episodesDao().deleteAllUnwatchedForShow(show.idTmdb)

      val result2 = database.episodesDao().getAllByShowId(show.idTmdb)
      assertThat(result2).containsExactlyElementsIn(listOf(episode1))
    }
  }

  @Test
  fun shouldFlagEpisodesWatchedWithoutTouchingAnyOtherColumn() {
    runBlocking {
      val aired = ZonedDateTime.of(2024, 5, 1, 21, 30, 0, 0, UTC)
      val episode1 = TestData.createEpisode().copy(idTmdb = 1, title = "One", firstAired = aired, hasAirTime = true, lastExportedAt = aired)
      val episode2 = TestData.createEpisode().copy(idTmdb = 2, title = "Two")

      database.seasonsDao().upsert(listOf(TestData.createSeason()))
      database.episodesDao().upsert(listOf(episode1, episode2))

      database.episodesDao().setWatched(listOf(1, 99), watchedAt = 1_000)

      val result = database.episodesDao().getAllForSeason(1).associateBy { it.idTmdb }
      assertThat(result.getValue(1)).isEqualTo(
        episode1.copy(isWatched = true, lastWatchedAt = ZonedDateTime.ofInstant(Instant.ofEpochMilli(1_000), UTC), lastExportedAt = null),
      )
      assertThat(result.getValue(2)).isEqualTo(episode2)
    }
  }

  @Test
  fun shouldClearWatchStateWithoutTouchingAnyOtherColumn() {
    runBlocking {
      val aired = ZonedDateTime.of(2024, 5, 1, 21, 30, 0, 0, UTC)
      val watched = TestData.createEpisode().copy(idTmdb = 1, title = "One", firstAired = aired, hasAirTime = true, isWatched = true, lastWatchedAt = aired, lastExportedAt = aired)

      database.seasonsDao().upsert(listOf(TestData.createSeason()))
      database.episodesDao().upsert(listOf(watched))

      database.episodesDao().setUnwatched(listOf(1))

      val result = database.episodesDao().getAllForSeason(1)
      assertThat(result).containsExactly(watched.copy(isWatched = false, lastWatchedAt = null, lastExportedAt = null))
    }
  }

  @Test
  fun shouldFlagMoreEpisodesThanOneQueryCanBind() {
    runBlocking {
      val episodes = (1L..1200L).map { TestData.createEpisode().copy(idTmdb = it) }

      database.seasonsDao().upsert(listOf(TestData.createSeason()))
      database.episodesDao().upsertChunked(episodes)

      database.episodesDao().setWatched(episodes.map { it.idTmdb }, watchedAt = 1_000)

      assertThat(database.episodesDao().getAllWatched()).hasSize(1200)

      database.episodesDao().setUnwatched(episodes.map { it.idTmdb })

      assertThat(database.episodesDao().getAllWatched()).isEmpty()
    }
  }
}
