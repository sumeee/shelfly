package xyz.stignarnia.uiShow.sections.related

import androidx.lifecycle.viewModelScope
import com.google.common.truth.Truth.assertThat
import io.mockk.MockKAnnotations
import io.mockk.coEvery
import io.mockk.impl.annotations.MockK
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import xyz.stignarnia.commonTest.MainDispatcherRule
import xyz.stignarnia.repository.images.ShowImagesProvider
import xyz.stignarnia.uiModel.IdTmdb
import xyz.stignarnia.uiModel.Ids
import xyz.stignarnia.uiModel.Image
import xyz.stignarnia.uiModel.ImageFamily
import xyz.stignarnia.uiModel.ImageSource
import xyz.stignarnia.uiModel.ImageStatus
import xyz.stignarnia.uiModel.ImageType
import xyz.stignarnia.uiModel.Show
import xyz.stignarnia.uiShow.cases.ShowDetailsMyShowsCase
import xyz.stignarnia.uiShow.sections.related.cases.ShowDetailsRelatedCase

@OptIn(ExperimentalCoroutinesApi::class)
class ShowDetailsRelatedViewModelTest {
  // A queueing dispatcher is what makes the race observable.
  // On the unconfined one every state change reaches uiState before the next line runs, which hides it.
  @get:Rule
  val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

  @MockK lateinit var relatedCase: ShowDetailsRelatedCase

  @MockK lateinit var myShowsCase: ShowDetailsMyShowsCase

  @MockK lateinit var imagesProvider: ShowImagesProvider

  private lateinit var SUT: ShowDetailsRelatedViewModel

  private val relatedShows = (1L..5L).map { Show.EMPTY.copy(ids = Ids.EMPTY.copy(tmdb = IdTmdb(it))) }

  @Before
  fun setUp() {
    MockKAnnotations.init(this)

    coEvery { myShowsCase.getAllIds() } returns Pair(emptyList(), emptyList())
    coEvery { relatedCase.loadRelatedShows(any()) } returns relatedShows
    coEvery { imagesProvider.findCachedImage(any(), any()) } returns Image.createUnknown(ImageType.POSTER)

    SUT = ShowDetailsRelatedViewModel(relatedCase, myShowsCase, imagesProvider)
  }

  @After
  fun tearDown() {
    SUT.viewModelScope.cancel()
  }

  @Test
  fun `Should keep every image when missing images finish loading together`() =
    runTest {
      val pendingImages = relatedShows.associateWith { CompletableDeferred<Image>() }
      pendingImages.forEach { (show, pending) ->
        coEvery { imagesProvider.loadRemoteImage(show, any(), any()) } coAnswers { pending.await() }
      }

      backgroundScope.launch { SUT.uiState.collect {} }
      SUT.initRelatedShows(Show.EMPTY)
      advanceUntilIdle()

      SUT.uiState.value.relatedShows!!
        .forEach { SUT.loadMissingImage(it, force = true) }
      advanceUntilIdle()

      pendingImages.forEach { (show, pending) ->
        pending.complete(Image.createAvailable(show.ids, ImageType.POSTER, ImageFamily.SHOW, "/${show.tmdbId}.jpg", ImageSource.TMDB))
      }
      advanceUntilIdle()

      val items = SUT.uiState.value.relatedShows!!
      assertThat(items.map { it.isLoading }).containsExactly(false, false, false, false, false)
      assertThat(items.map { it.image.status }).containsExactly(
        ImageStatus.AVAILABLE,
        ImageStatus.AVAILABLE,
        ImageStatus.AVAILABLE,
        ImageStatus.AVAILABLE,
        ImageStatus.AVAILABLE,
      )
      assertThat(items.map { it.image.fileUrl }).containsExactlyElementsIn(relatedShows.map { "/${it.tmdbId}.jpg" })
    }
}
