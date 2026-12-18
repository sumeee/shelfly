package xyz.stignarnia.uiMyShows.myshows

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
import xyz.stignarnia.repository.images.ShowImagesProvider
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
import xyz.stignarnia.uiModel.MyShowsSection
import xyz.stignarnia.uiModel.Settings
import xyz.stignarnia.uiModel.Show
import xyz.stignarnia.uiModel.SortOrder
import xyz.stignarnia.uiModel.SortType
import xyz.stignarnia.uiModel.SpoilersSettings
import xyz.stignarnia.uiMyShows.myshows.cases.MyShowsLoadShowsCase
import xyz.stignarnia.uiMyShows.myshows.cases.MyShowsRatingsCase
import xyz.stignarnia.uiMyShows.myshows.cases.MyShowsSortingCase
import xyz.stignarnia.uiMyShows.myshows.cases.MyShowsTranslationsCase
import xyz.stignarnia.uiMyShows.myshows.recycler.MyShowsItem.Type.ALL_SHOWS_ITEM

@OptIn(ExperimentalCoroutinesApi::class)
class MyShowsViewModelTest {
  @get:Rule
  val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

  @MockK lateinit var loadCase: MyShowsLoadShowsCase

  @MockK lateinit var sortingCase: MyShowsSortingCase

  @MockK lateinit var ratingsCase: MyShowsRatingsCase

  @MockK lateinit var translationsCase: MyShowsTranslationsCase

  @MockK lateinit var settingsRepository: SettingsRepository

  @MockK lateinit var imagesProvider: ShowImagesProvider

  @MockK lateinit var eventsManager: EventsManager

  private lateinit var SUT: MyShowsViewModel

  private val shows = (1L..4L).map { Show.EMPTY.copy(ids = Ids.EMPTY.copy(tmdb = IdTmdb(it))) }

  @Before
  fun setUp() {
    MockKAnnotations.init(this)

    coEvery { settingsRepository.load() } returns Settings.createInitial()
    coEvery { loadCase.loadAllShows() } returns shows
    coEvery { loadCase.loadRecentShows() } returns shows
    coEvery { loadCase.loadSeasonsForShows(any(), any()) } returns emptyList()
    coEvery { translationsCase.loadTranslation(any(), any()) } returns null
    coEvery { imagesProvider.findCachedImage(any(), any()) } answers { Image.createUnknown(secondArg()) }
    every { loadCase.filterSectionShows(any(), any(), any(), any(), any()) } answers { firstArg() }
    every { sortingCase.loadSectionSortOrder(any()) } returns Pair(SortOrder.NAME, SortType.ASCENDING)
    every { settingsRepository.sorting.myShowsAllSortOrder } returns SortOrder.NAME
    every { settingsRepository.filters.myShowsType } returns MyShowsSection.ALL
    every { settingsRepository.filters.myShowsNetworks } returns emptyList()
    every { settingsRepository.filters.myShowsGenres } returns emptyList()
    coEvery { ratingsCase.loadRatings() } returns emptyMap()
    coEvery { settingsRepository.spoilers.getAll() } returns SpoilersSettings.INITIAL
    every { eventsManager.events } returns MutableSharedFlow()

    SUT = MyShowsViewModel(loadCase, sortingCase, ratingsCase, translationsCase, settingsRepository, imagesProvider, eventsManager)
  }

  @After
  fun tearDown() {
    SUT.viewModelScope.cancel()
  }

  @Test
  fun `Should load every missing image of the recently added section`() =
    runTest {
      val pendingImages = shows.associateWith { CompletableDeferred<Image>() }
      pendingImages.forEach { (show, pending) ->
        coEvery { imagesProvider.loadRemoteImage(show, FANART, any()) } coAnswers { pending.await() }
      }

      backgroundScope.launch { SUT.uiState.collect {} }
      SUT.loadShows()
      advanceUntilIdle()

      pendingImages.forEach { (show, pending) ->
        pending.complete(Image.createAvailable(show.ids, FANART, ImageFamily.SHOW, "/${show.ids.tmdb.id}.jpg", ImageSource.TMDB))
      }
      advanceUntilIdle()

      val items = SUT.uiState.value.items!!
      val recents = items.firstNotNullOf { it.recentsSection }.items
      assertThat(recents.map { it.image.status }.distinct()).containsExactly(AVAILABLE)
      assertThat(recents.map { it.image.fileUrl }).containsExactly("/1.jpg", "/2.jpg", "/3.jpg", "/4.jpg").inOrder()

      // The same titles are in the full list below with a poster of their own, which the wide images must not replace.
      val all = items.filter { it.type == ALL_SHOWS_ITEM }
      assertThat(all.map { it.image.type }.distinct()).containsExactly(POSTER)
      assertThat(all.map { it.image.status }.distinct()).containsExactly(UNKNOWN)
    }

  @Test
  fun `Should keep loading the other recently added images when one fails`() =
    runTest {
      shows.forEach { show ->
        coEvery { imagesProvider.loadRemoteImage(show, FANART, any()) } returns
          Image.createAvailable(show.ids, FANART, ImageFamily.SHOW, "/${show.ids.tmdb.id}.jpg", ImageSource.TMDB)
      }
      coEvery { imagesProvider.loadRemoteImage(shows[1], FANART, any()) } throws IllegalStateException()

      backgroundScope.launch { SUT.uiState.collect {} }
      SUT.loadShows()
      advanceUntilIdle()

      val recents =
        SUT.uiState.value.items!!
          .firstNotNullOf { it.recentsSection }
          .items
      assertThat(recents.map { it.image.status }).containsExactly(AVAILABLE, UNKNOWN, AVAILABLE, AVAILABLE).inOrder()
    }
}
