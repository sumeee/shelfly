package xyz.stignarnia.uiLists.lists

import androidx.lifecycle.viewModelScope
import com.google.common.truth.Truth.assertThat
import io.mockk.MockKAnnotations
import io.mockk.coEvery
import io.mockk.every
import io.mockk.impl.annotations.MockK
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import xyz.stignarnia.commonTest.MainDispatcherRule
import xyz.stignarnia.repository.images.MovieImagesProvider
import xyz.stignarnia.repository.images.ShowImagesProvider
import xyz.stignarnia.uiBase.events.EventsManager
import xyz.stignarnia.uiLists.lists.cases.MainListsCase
import xyz.stignarnia.uiLists.lists.cases.SortOrderListsCase
import xyz.stignarnia.uiLists.lists.helpers.ListsItemImage
import xyz.stignarnia.uiLists.lists.recycler.ListsItem
import xyz.stignarnia.uiModel.CustomList
import xyz.stignarnia.uiModel.IdTmdb
import xyz.stignarnia.uiModel.Ids
import xyz.stignarnia.uiModel.Image
import xyz.stignarnia.uiModel.ImageFamily
import xyz.stignarnia.uiModel.ImageSource
import xyz.stignarnia.uiModel.ImageType.POSTER
import xyz.stignarnia.uiModel.Movie
import xyz.stignarnia.uiModel.Show
import xyz.stignarnia.uiModel.SortOrder
import xyz.stignarnia.uiModel.SortType

@OptIn(ExperimentalCoroutinesApi::class)
class ListsViewModelTest {
  @get:Rule
  val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

  @MockK lateinit var mainCase: MainListsCase

  @MockK lateinit var sortCase: SortOrderListsCase

  @MockK lateinit var showImagesProvider: ShowImagesProvider

  @MockK lateinit var movieImagesProvider: MovieImagesProvider

  @MockK lateinit var eventsManager: EventsManager

  private lateinit var SUT: ListsViewModel

  // The show and the first movie share an id, because TMDB numbers the two separately.
  private val show = Show.EMPTY.copy(ids = Ids.EMPTY.copy(tmdb = IdTmdb(1)))
  private val movies = listOf(1L, 2L).map { Movie.EMPTY.copy(ids = Ids.EMPTY.copy(tmdb = IdTmdb(it))) }

  @Before
  fun setUp() {
    MockKAnnotations.init(this)

    val unknown = Image.createUnknown(POSTER)
    val item =
      ListsItem(
        list = CustomList.create(),
        images = listOf(ListsItemImage(unknown, show = show)) + movies.map { ListsItemImage(unknown, movie = it) },
        sortOrder = Pair(SortOrder.NAME, SortType.ASCENDING),
      )
    coEvery { mainCase.loadLists(any()) } returns listOf(item)
    every { sortCase.loadSortOrder() } returns item.sortOrder
    every { eventsManager.events } returns MutableSharedFlow()

    SUT = ListsViewModel(mainCase, sortCase, showImagesProvider, movieImagesProvider, eventsManager)
  }

  @After
  fun tearDown() {
    SUT.viewModelScope.cancel()
  }

  @Test
  fun `Should keep every image of a list when they finish loading together`() =
    runTest {
      val pendingShow = CompletableDeferred<Image>()
      val pendingMovies = movies.associateWith { CompletableDeferred<Image>() }
      coEvery { showImagesProvider.loadRemoteImage(show, any(), any()) } coAnswers { pendingShow.await() }
      pendingMovies.forEach { (movie, pending) ->
        coEvery { movieImagesProvider.loadRemoteImage(movie, any(), any()) } coAnswers { pending.await() }
      }

      backgroundScope.launch { SUT.uiState.collect {} }
      SUT.loadItems(resetScroll = false)
      advanceUntilIdle()

      val item =
        SUT.uiState.value.items!!
          .single()
      item.images.forEach { SUT.loadMissingImage(item, it, force = true) }
      advanceUntilIdle()

      pendingShow.complete(Image.createAvailable(show.ids, POSTER, ImageFamily.SHOW, "/show.jpg", ImageSource.TMDB))
      pendingMovies.forEach { (movie, pending) ->
        pending.complete(Image.createAvailable(movie.ids, POSTER, ImageFamily.MOVIE, "/movie${movie.ids.tmdb.id}.jpg", ImageSource.TMDB))
      }
      advanceUntilIdle()

      val images =
        SUT.uiState.value.items!!
          .single()
          .images
      assertThat(images.map { it.image.fileUrl }).containsExactly("/show.jpg", "/movie1.jpg", "/movie2.jpg").inOrder()
    }
}
