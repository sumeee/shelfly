package xyz.stignarnia.uiProgress.progress

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber
import xyz.stignarnia.common.Config
import xyz.stignarnia.repository.TranslationsRepository
import xyz.stignarnia.repository.images.ShowImagesProvider
import xyz.stignarnia.repository.settings.SettingsRepository
import xyz.stignarnia.uiBackup.features.export.workers.BackupExportScheduleWorker
import xyz.stignarnia.uiBase.utilities.events.Event
import xyz.stignarnia.uiBase.utilities.extensions.SUBSCRIBE_STOP_TIMEOUT
import xyz.stignarnia.uiBase.utilities.extensions.combine
import xyz.stignarnia.uiBase.utilities.extensions.findReplace
import xyz.stignarnia.uiBase.viewmodel.ChannelsDelegate
import xyz.stignarnia.uiBase.viewmodel.DefaultChannelsDelegate
import xyz.stignarnia.uiModel.BackupTarget
import xyz.stignarnia.uiModel.EpisodeBundle
import xyz.stignarnia.uiModel.Image
import xyz.stignarnia.uiModel.SortOrder
import xyz.stignarnia.uiModel.SortType
import xyz.stignarnia.uiProgress.main.EpisodeCheckActionUiEvent
import xyz.stignarnia.uiProgress.main.ProgressMainUiState
import xyz.stignarnia.uiProgress.main.ProgressReloadCause
import xyz.stignarnia.uiProgress.main.RequestWidgetsUpdate
import xyz.stignarnia.uiProgress.progress.cases.ProgressFiltersCase
import xyz.stignarnia.uiProgress.progress.cases.ProgressHeadersCase
import xyz.stignarnia.uiProgress.progress.cases.ProgressItemsCase
import xyz.stignarnia.uiProgress.progress.cases.ProgressSortOrderCase
import xyz.stignarnia.uiProgress.progress.recycler.ProgressListItem
import javax.inject.Inject

@HiltViewModel
class ProgressViewModel
  @Inject
  constructor(
    private val itemsCase: ProgressItemsCase,
    private val headersCase: ProgressHeadersCase,
    private val sortOrderCase: ProgressSortOrderCase,
    private val filtersCase: ProgressFiltersCase,
    private val imagesProvider: ShowImagesProvider,
    private val workManager: WorkManager,
    private val translationsRepository: TranslationsRepository,
    private val settingsRepository: SettingsRepository,
  ) : ViewModel(),
    ChannelsDelegate by DefaultChannelsDelegate() {
    private var loadItemsJob: Job? = null

    private val itemsState = MutableStateFlow<List<ProgressListItem>?>(null)
    private val filtersState = MutableStateFlow<ProgressFilters?>(null)
    private val loadingState = MutableStateFlow(false)
    private val overscrollState = MutableStateFlow(false)
    private val scrollState = MutableStateFlow(Event(false))
    private val sortOrderState = MutableStateFlow<Event<Triple<SortOrder, SortType, Boolean>>?>(null)
    private val backupProgressState = MutableStateFlow<Int?>(null)

    private var searchQuery: String? = null
    private var timestamp = 0L
    private var hasObservedBackupRun = false
    private var isCheckPending = false
    private var isOrderHeld = false

    /**
     * How far along the manual backup-and-sync run is, 0..100, or null when none is running.
     * Kept out of [uiState] because it is the state of a background job rather than of this list, and it changes on its own schedule.
     */
    val backupProgress = backupProgressState.asStateFlow()

    init {
      observeBackupRun()
    }

    private fun isWebDavConfigured(): Boolean =
      settingsRepository.webdav.backupTarget == BackupTarget.WEBDAV && settingsRepository.webdav.url.isNotBlank()

    /**
     * Follows the run started by the pull gesture so the indicator can report it.
     *
     * WorkManager publishes progress only while the work is RUNNING and drops it when the run ends, so there is no completion stage to wait for: the work leaving the active set is what takes the indicator down, succeeded or not.
     */
    private fun observeBackupRun() {
      viewModelScope.launch {
        workManager
          .getWorkInfosForUniqueWorkFlow(BackupExportScheduleWorker.TAG_ONE_OFF)
          .collect { infos ->
            val active = infos.firstOrNull { !it.state.isFinished }
            when {
              active != null -> {
                hasObservedBackupRun = true
                backupProgressState.value =
                  active.progress.getInt(BackupExportScheduleWorker.KEY_PROGRESS_PERCENT, 0)
              }

              // Runs from earlier launches stay on record under this name, already finished.
              // Only a run this screen watched start may take the indicator down, or the reading set optimistically by the pull would be cleared before WorkManager has registered the new request.
              hasObservedBackupRun -> {
                hasObservedBackupRun = false
                backupProgressState.value = null
              }
            }
          }
      }
    }

    fun onParentState(state: ProgressMainUiState) {
      when {
        this.timestamp != state.timestamp && state.timestamp != 0L -> {
          this.timestamp = state.timestamp ?: 0L
          when (state.reloadCause) {
            // Only a check tapped in this list starts holding its order; one made in the calendar leaves it as it was.
            ProgressReloadCause.EPISODE_WATCHED -> if (isCheckPending) isOrderHeld = true

            ProgressReloadCause.SHOW_CHANGED -> isOrderHeld = false

            ProgressReloadCause.REFRESH -> Unit
          }
          isCheckPending = false
          loadItems(resetScroll = state.resetScroll?.consume() == true)
        }

        this.searchQuery != state.searchQuery -> {
          this.searchQuery = state.searchQuery
          isOrderHeld = false
          loadItems(resetScroll = state.searchQuery.isNullOrBlank())
        }

        else -> {
          itemsState.value?.let { items ->
            overscrollState.value = isWebDavConfigured() && items.isNotEmpty()
          }
        }
      }
    }

    /**
     * While [isOrderHeld], every show stays where the list currently shows it instead of being sorted afresh, as long as it stays in its section.
     * Checking an episode bumps the show's last watched date, so under the default recently watched order the row would otherwise jump to the top and out of view mid-scroll.
     * The hold lasts through opening a show and coming back, and ends when the user asks for a different order: a sort, filter or search change, or a change from a show's context menu.
     * Leaving the tab ends it too, since tab navigation pops this screen and clears this view model with it.
     */
    private fun loadItems(resetScroll: Boolean = false) {
      val shownItems = itemsState.value.takeIf { isOrderHeld }
      loadItemsJob?.cancel()
      loadItemsJob =
        viewModelScope.launch {
          loadingState.value = true

          val items =
            itemsCase.loadItems(searchQuery ?: "").let { loaded ->
              shownItems?.let { loaded.inOrderOf(it) } ?: loaded
            }
          itemsState.value = items
          // The chips stay up over an empty list while a filter is on, so that filter can be turned off again.
          filtersState.value = itemsCase.loadFilters().takeIf { items.isNotEmpty() || it.hasActiveFilters() }
          loadingState.value = false
          scrollState.value = Event(resetScroll)
          overscrollState.value = isWebDavConfigured() && items.isNotEmpty()

          eventChannel.send(RequestWidgetsUpdate)
        }
    }

    fun loadSortOrder() {
      if (itemsState.value?.isEmpty() == true) return
      viewModelScope.launch {
        val sortOrder = sortOrderCase.loadSortOrder()
        sortOrderState.value = Event(sortOrder)
      }
    }

    fun onEpisodeChecked(episode: ProgressListItem.Episode) {
      isCheckPending = true
      viewModelScope.launch {
        val bundle = EpisodeBundle(episode.requireEpisode(), episode.requireSeason(), episode.show)
        eventChannel.send(
          EpisodeCheckActionUiEvent(
            episode = bundle,
            dateSelectionType = settingsRepository.progressDateSelectionType,
          ),
        )
      }
    }

    fun findMissingImage(
      item: ProgressListItem,
      force: Boolean,
    ) {
      check(item is ProgressListItem.Episode)
      viewModelScope.launch {
        updateItem(item.copy(isLoading = true))
        try {
          val image = imagesProvider.loadRemoteImage(item.show, item.image.type, force)
          updateItem(item.copy(image = image, isLoading = false))
        } catch (t: Throwable) {
          val unavailable = Image.createUnavailable(item.image.type)
          updateItem(item.copy(image = unavailable, isLoading = false))
        }
      }
    }

    fun findMissingTranslation(item: ProgressListItem) {
      check(item is ProgressListItem.Episode)
      val language = translationsRepository.getLanguage()
      if (item.translations?.show != null || language == Config.DEFAULT_LANGUAGE) return
      viewModelScope.launch {
        try {
          val translation = translationsRepository.loadTranslation(item.show, language)
          val translations = item.translations?.copy(show = translation)
          updateItem(item.copy(translations = translations))
        } catch (error: Throwable) {
          Timber.e(error)
        }
      }
    }

    fun setSortOrder(
      sortOrder: SortOrder,
      sortType: SortType,
      newAtTop: Boolean,
    ) {
      sortOrderCase.setSortOrder(sortOrder, sortType, newAtTop)
      isOrderHeld = false
      loadItems(resetScroll = true)
    }

    fun setUpcomingFilter(isEnabled: Boolean) {
      filtersCase.setUpcomingFilter(isEnabled)
      isOrderHeld = false
      loadItems(resetScroll = true)
    }

    fun setOnHoldFilter(isEnabled: Boolean) {
      filtersCase.setOnHoldFilter(isEnabled)
      isOrderHeld = false
      loadItems(resetScroll = true)
    }

    fun toggleHeaderCollapsed(headerType: ProgressListItem.Header.Type) {
      headersCase.toggleHeaderCollapsed(headerType)
      loadItems()
    }

    /**
     * Runs a backup now, in response to the pull gesture on this screen.
     *
     * Does nothing when there is nothing to back up to, which only happens if the WebDAV settings changed after the gesture was attached.
     * WorkManager keeps a run already in flight, so repeated pulls do not stack up.
     */
    fun startBackupNow() {
      if (!isWebDavConfigured()) return
      // Set here, synchronously, so the indicator takes over from the pull in the frame the gesture completes.
      // Waiting for WorkManager to register the request and report it back would blink the indicator out and in again.
      backupProgressState.value = 0
      BackupExportScheduleWorker.scheduleOneOff(workManager)
    }

    /**
     * Puts every show that is still in the section [shown] had it in back in the order [shown] had them.
     * The held shows trade places only among themselves, so any other show keeps the sorted place it has in its section.
     * That is how a show leaves the hold: one just caught up on, whose next episode is upcoming, goes to its place under Upcoming instead of staying under the user's thumb with nothing left to check.
     */
    private fun List<ProgressListItem>.inOrderOf(shown: List<ProgressListItem>): List<ProgressListItem> {
      // Taken out here, because inside buildList an unqualified sections() would split the list being built.
      val loadedSections = sections()
      val shownSections = shown.sections()
      return buildList {
        loadedSections.forEach { (type, section) ->
          section.header?.let(::add)
          val rowsById = section.rows.associateBy { it.show.tmdbId }
          val held = shownSections[type]?.rows.orEmpty().mapNotNull { rowsById[it.show.tmdbId] }
          val heldIds = held.mapTo(mutableSetOf()) { it.show.tmdbId }
          val heldInOrder = held.iterator()
          section.rows.forEach { row ->
            add(if (row.show.tmdbId in heldIds) heldInOrder.next() else row)
          }
        }
      }
    }

    private class Section(
      val header: ProgressListItem.Header?,
      val rows: MutableList<ProgressListItem.Episode> = mutableListOf(),
    )

    /**
     * Splits the list at its headers, keyed by header type, with the rows above the first header under null.
     */
    private fun List<ProgressListItem>.sections(): Map<ProgressListItem.Header.Type?, Section> {
      val sections = mutableMapOf<ProgressListItem.Header.Type?, Section>(null to Section(null))
      var current = sections.getValue(null)
      forEach { item ->
        when (item) {
          is ProgressListItem.Episode -> {
            current.rows += item
          }

          is ProgressListItem.Header -> {
            current = Section(item)
            sections[item.type] = current
          }
        }
      }
      return sections
    }

    private fun updateItem(newItem: ProgressListItem) {
      itemsState.update { value ->
        value?.toMutableList()?.apply {
          findReplace(newItem) { it.isSameAs(newItem) }
        }
      }
      scrollState.update { Event(false) }
    }

    /**
     * The list as loaded, or null while a load is running or while it holds search results rather than every show.
     * Read live rather than through [uiState], which can lag a step behind a load that has just started.
     */
    fun settledItems(): List<ProgressListItem>? = itemsState.value.takeIf { !loadingState.value && searchQuery.isNullOrBlank() }

    val uiState =
      combine(
        itemsState,
        filtersState,
        scrollState,
        sortOrderState,
        loadingState,
        overscrollState,
      ) { s1, s2, s3, s4, s5, s6 ->
        ProgressUiState(
          items = s1,
          filters = s2,
          scrollReset = s3,
          sortOrder = s4,
          isLoading = s5,
          isOverScrollEnabled = s6,
        )
      }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(SUBSCRIBE_STOP_TIMEOUT),
        initialValue = ProgressUiState(),
      )
  }
