package xyz.stignarnia.uiMyMovies.mymovies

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
import xyz.stignarnia.repository.settings.SettingsRepository
import xyz.stignarnia.uiBase.events.EventsManager
import xyz.stignarnia.uiModel.IdTmdb
import xyz.stignarnia.uiModel.Ids
import xyz.stignarnia.uiModel.Image
import xyz.stignarnia.uiModel.ImageFamily
import xyz.stignarnia.uiModel.ImageSource
import xyz.stignarnia.uiModel.ImageStatus.AVAILABLE
import xyz.stignarnia.uiModel.ImageStatus.UNKNOWN
import xyz.stignarnia.uiModel.ImageType.FANART
import xyz.stignarnia.uiModel.ImageType.POSTER
import xyz.stignarnia.uiModel.Movie
import xyz.stignarnia.uiModel.Settings
import xyz.stignarnia.uiModel.SortOrder
import xyz.stignarnia.uiModel.SortType
import xyz.stignarnia.uiModel.SpoilersSettings
import xyz.stignarnia.uiMyMovies.mymovies.cases.MyMoviesLoadCase
import xyz.stignarnia.uiMyMovies.mymovies.cases.MyMoviesRatingsCase
import xyz.stignarnia.uiMyMovies.mymovies.cases.MyMoviesSortingCase
import xyz.stignarnia.uiMyMovies.mymovies.recycler.MyMoviesItem.Type.ALL_MOVIES_ITEM
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalCoroutinesApi::class)
class MyMoviesViewModelTest {
  @get:Rule
  val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

  @MockK lateinit var loadCase: MyMoviesLoadCase

  @MockK lateinit var ratingsCase: MyMoviesRatingsCase

  @MockK lateinit var sortingCase: MyMoviesSortingCase

  @MockK lateinit var settingsRepository: SettingsRepository

  @MockK lateinit var eventsManager: EventsManager

  private lateinit var SUT: MyMoviesViewModel

  private val movies = (1L..4L).map { Movie.EMPTY.copy(ids = Ids.EMPTY.copy(tmdb = IdTmdb(it))) }

  @Before
  fun setUp() {
    MockKAnnotations.init(this)

    coEvery { loadCase.loadSettings() } returns Settings.createInitial()
    every { loadCase.loadDateFormat() } returns DateTimeFormatter.ISO_DATE
    coEvery { loadCase.loadAll() } returns movies
    coEvery { loadCase.loadRecentMovies() } returns movies
    coEvery { loadCase.loadTranslation(any(), any()) } returns null
    coEvery { loadCase.findCachedImage(any(), any()) } answers { Image.createUnknown(secondArg()) }
    every { loadCase.filterSectionMovies(any(), any(), any(), any()) } answers { firstArg() }
    every { sortingCase.loadSortOrder() } returns Pair(SortOrder.NAME, SortType.ASCENDING)
    every { settingsRepository.filters.myMoviesGenres } returns emptyList()
    coEvery { ratingsCase.loadRatings() } returns emptyMap()
    coEvery { settingsRepository.spoilers.getAll() } returns SpoilersSettings.INITIAL
    every { eventsManager.events } returns MutableSharedFlow()

    SUT = MyMoviesViewModel(loadCase, ratingsCase, sortingCase, settingsRepository, eventsManager)
  }

  @After
  fun tearDown() {
    SUT.viewModelScope.cancel()
  }

  @Test
  fun `Should load every missing image of the recently added section`() =
    runTest {
      val pendingImages = movies.associateWith { CompletableDeferred<Image>() }
      pendingImages.forEach { (movie, pending) ->
        coEvery { loadCase.loadMissingImage(movie, FANART, any()) } coAnswers { pending.await() }
      }

      backgroundScope.launch { SUT.uiState.collect {} }
      SUT.loadMovies()
      advanceUntilIdle()

      pendingImages.forEach { (movie, pending) ->
        pending.complete(Image.createAvailable(movie.ids, FANART, ImageFamily.MOVIE, "/${movie.ids.tmdb.id}.jpg", ImageSource.TMDB))
      }
      advanceUntilIdle()

      val items = SUT.uiState.value.items!!
      val recents = items.firstNotNullOf { it.recentsSection }.items
      assertThat(recents.map { it.image.status }.distinct()).containsExactly(AVAILABLE)
      assertThat(recents.map { it.image.fileUrl }).containsExactly("/1.jpg", "/2.jpg", "/3.jpg", "/4.jpg").inOrder()

      // The same titles are in the full list below with a poster of their own, which the wide images must not replace.
      val all = items.filter { it.type == ALL_MOVIES_ITEM }
      assertThat(all.map { it.image.type }.distinct()).containsExactly(POSTER)
      assertThat(all.map { it.image.status }.distinct()).containsExactly(UNKNOWN)
    }

  @Test
  fun `Should keep loading the other recently added images when one fails`() =
    runTest {
      movies.forEach { movie ->
        coEvery { loadCase.loadMissingImage(movie, FANART, any()) } returns
          Image.createAvailable(movie.ids, FANART, ImageFamily.MOVIE, "/${movie.ids.tmdb.id}.jpg", ImageSource.TMDB)
      }
      coEvery { loadCase.loadMissingImage(movies[1], FANART, any()) } throws IllegalStateException()

      backgroundScope.launch { SUT.uiState.collect {} }
      SUT.loadMovies()
      advanceUntilIdle()

      val recents =
        SUT.uiState.value.items!!
          .firstNotNullOf { it.recentsSection }
          .items
      assertThat(recents.map { it.image.status }).containsExactly(AVAILABLE, UNKNOWN, AVAILABLE, AVAILABLE).inOrder()
    }
}
