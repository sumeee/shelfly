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
import xyz.stignarnia.uiModel.Movie

class MovieImagesProviderTest : BaseMockTest() {
  @MockK lateinit var translationsRepository: TranslationsRepository

  private val movie = Movie.EMPTY.copy(ids = Ids.EMPTY.copy(tmdb = IdTmdb(1)))

  @Test
  fun `Should not treat a poster as unavailable because the fanart is`() =
    runTest {
      every { translationsRepository.getLanguage() } returns "en"
      coEvery { database.movieImages.getByMovieId(any(), any()) } returns null
      coEvery { database.movieImages.deleteByMovieId(any(), any()) } returns Unit
      coEvery { cloud.tmdb.fetchMovieImages(any()) } returns TmdbImages.EMPTY
      val SUT = MovieImagesProvider(testDispatchers, cloud, database, mappers, translationsRepository)

      val fanart = SUT.loadRemoteImage(movie, FANART)

      assertThat(fanart.status).isEqualTo(UNAVAILABLE)
      assertThat(SUT.findCachedImage(movie, FANART).status).isEqualTo(UNAVAILABLE)
      assertThat(SUT.findCachedImage(movie, POSTER).status).isEqualTo(UNKNOWN)
    }
}
