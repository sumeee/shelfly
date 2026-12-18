package xyz.stignarnia.repository.images

import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.every
import io.mockk.impl.annotations.MockK
import kotlinx.coroutines.test.runTest
import org.junit.Test
import xyz.stignarnia.dataRemote.tmdb.model.TmdbImages
import xyz.stignarnia.repository.TranslationsRepository
import xyz.stignarnia.repository.common.BaseMockTest
import xyz.stignarnia.uiModel.IdTmdb
import xyz.stignarnia.uiModel.Ids
import xyz.stignarnia.uiModel.ImageStatus.UNAVAILABLE
import xyz.stignarnia.uiModel.ImageStatus.UNKNOWN
import xyz.stignarnia.uiModel.ImageType.FANART
import xyz.stignarnia.uiModel.ImageType.POSTER
import xyz.stignarnia.uiModel.Show

class ShowImagesProviderTest : BaseMockTest() {
  @MockK lateinit var translationsRepository: TranslationsRepository

  private val show = Show.EMPTY.copy(ids = Ids.EMPTY.copy(tmdb = IdTmdb(1)))

  @Test
  fun `Should not treat a poster as unavailable because the fanart is`() =
    runTest {
      every { translationsRepository.getLanguage() } returns "en"
      coEvery { database.showImages.getByShowId(any(), any()) } returns null
      coEvery { database.showImages.deleteByShowId(any(), any()) } returns Unit
      coEvery { cloud.tmdb.fetchShowImages(any()) } returns TmdbImages.EMPTY
      coEvery { cloud.tmdb.fetchSeasons(any()) } returns emptyList()
      val SUT = ShowImagesProvider(testDispatchers, cloud, database, mappers, translationsRepository)

      val fanart = SUT.loadRemoteImage(show, FANART)

      assertThat(fanart.status).isEqualTo(UNAVAILABLE)
      assertThat(SUT.findCachedImage(show, FANART).status).isEqualTo(UNAVAILABLE)
      assertThat(SUT.findCachedImage(show, POSTER).status).isEqualTo(UNKNOWN)
    }
}
