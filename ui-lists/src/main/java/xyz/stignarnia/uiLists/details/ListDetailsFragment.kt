package xyz.stignarnia.uiLists.details

import android.os.Bundle
import android.view.Gravity
import android.view.View
import androidx.activity.addCallback
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.setFragmentResultListener
import androidx.fragment.app.viewModels
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.RecyclerView.Adapter.StateRestorationPolicy
import androidx.recyclerview.widget.RecyclerView.LayoutManager
import androidx.recyclerview.widget.SimpleItemAnimator
import dagger.hilt.android.AndroidEntryPoint
import xyz.stignarnia.common.Mode
import xyz.stignarnia.repository.settings.SettingsViewModeRepository
import xyz.stignarnia.uiBase.BaseFragment
import xyz.stignarnia.uiBase.common.ListViewMode.LIST_NORMAL
import xyz.stignarnia.uiBase.common.sheets.sortOrder.SortOrderBottomSheet
import xyz.stignarnia.uiBase.utilities.events.Event
import xyz.stignarnia.uiBase.utilities.extensions.add
import xyz.stignarnia.uiBase.utilities.extensions.dimenToPx
import xyz.stignarnia.uiBase.utilities.extensions.disableUi
import xyz.stignarnia.uiBase.utilities.extensions.doOnApplyWindowInsets
import xyz.stignarnia.uiBase.utilities.extensions.enableUi
import xyz.stignarnia.uiBase.utilities.extensions.fadeIf
import xyz.stignarnia.uiBase.utilities.extensions.fadeIn
import xyz.stignarnia.uiBase.utilities.extensions.fadeOut
import xyz.stignarnia.uiBase.utilities.extensions.launchAndRepeatStarted
import xyz.stignarnia.uiBase.utilities.extensions.navigateBack
import xyz.stignarnia.uiBase.utilities.extensions.onClick
import xyz.stignarnia.uiBase.utilities.extensions.requireParcelable
import xyz.stignarnia.uiBase.utilities.extensions.requireSerializable
import xyz.stignarnia.uiBase.utilities.extensions.visibleIf
import xyz.stignarnia.uiBase.utilities.extensions.withSpanSizeLookup
import xyz.stignarnia.uiBase.utilities.viewBinding
import xyz.stignarnia.uiLists.R
import xyz.stignarnia.uiLists.databinding.FragmentListDetailsBinding
import xyz.stignarnia.uiLists.details.helpers.ListItemDragListener
import xyz.stignarnia.uiLists.details.helpers.ListItemSwipeListener
import xyz.stignarnia.uiLists.details.helpers.ReorderListCallback
import xyz.stignarnia.uiLists.details.helpers.ReorderListCallbackAdapter
import xyz.stignarnia.uiLists.details.recycler.ListDetailsAdapter
import xyz.stignarnia.uiLists.details.recycler.ListDetailsItem
import xyz.stignarnia.uiLists.details.recycler.helpers.ListDetailsLayoutManagerProvider
import xyz.stignarnia.uiLists.details.recycler.helpers.ListDetailsListItemDecoration
import xyz.stignarnia.uiModel.CustomList
import xyz.stignarnia.uiModel.SortOrder
import xyz.stignarnia.uiModel.SortOrder.DATE_ADDED
import xyz.stignarnia.uiModel.SortOrder.NAME
import xyz.stignarnia.uiModel.SortOrder.NEWEST
import xyz.stignarnia.uiModel.SortOrder.RANDOM
import xyz.stignarnia.uiModel.SortOrder.RANK
import xyz.stignarnia.uiModel.SortOrder.RATING
import xyz.stignarnia.uiModel.SortOrder.USER_RATING
import xyz.stignarnia.uiModel.SortType
import xyz.stignarnia.uiNavigation.java.NavigationArgs
import xyz.stignarnia.uiNavigation.java.NavigationArgs.ARG_LIST
import xyz.stignarnia.uiNavigation.java.NavigationArgs.ARG_MOVIE_ID
import xyz.stignarnia.uiNavigation.java.NavigationArgs.ARG_SELECTED_SORT_ORDER
import xyz.stignarnia.uiNavigation.java.NavigationArgs.ARG_SELECTED_SORT_TYPE
import xyz.stignarnia.uiNavigation.java.NavigationArgs.ARG_SHOW_ID
import xyz.stignarnia.uiNavigation.java.NavigationArgs.REQUEST_SORT_ORDER
import javax.inject.Inject

@AndroidEntryPoint
class ListDetailsFragment :
  BaseFragment<ListDetailsViewModel>(R.layout.fragment_list_details),
  ListItemDragListener,
  ListItemSwipeListener {
  @Inject lateinit var settings: SettingsViewModeRepository

  override val navigationId = R.id.listDetailsFragment
  override val viewModel by viewModels<ListDetailsViewModel>()
  private val binding by viewBinding(FragmentListDetailsBinding::bind)

  private val list by lazy { requireParcelable<CustomList>(ARG_LIST) }

  private val recyclerPaddingBottom by lazy { requireContext().dimenToPx(R.dimen.spaceNormal) }
  private val tabletGridSpanSize by lazy { settings.tabletGridSpanSize }

  private var adapter: ListDetailsAdapter? = null
  private var touchHelper: ItemTouchHelper? = null
  private var layoutManager: LayoutManager? = null

  private var isReorderMode = false

  override fun onViewCreated(
    view: View,
    savedInstanceState: Bundle?,
  ) {
    super.onViewCreated(view, savedInstanceState)
    setupView()
    setupInsets()
    setupRecycler()
    setupScrollingHeader()

    launchAndRepeatStarted(
      { viewModel.uiState.collect { render(it) } },
      { viewModel.messageFlow.collect { showSnack(it) } },
      doAfterLaunch = { viewModel.loadDetails(list.id) },
    )
  }

  override fun onResume() {
    super.onResume()
    hideNavigation()
  }

  override fun onPause() {
    enableUi()
    super.onPause()
  }

  private fun setupView() {
    with(binding) {
      fragmentListDetailsTitle.text = list.name
      renderDescription(list.description)
      fragmentListDetailsBackArrow.root.onClick {
        if (isReorderMode) {
          toggleReorderMode()
        } else {
          navigateBack()
        }
      }
      with(fragmentListDetailsFiltersView) {
        onTypesChangeListener = { viewModel.setFilterTypes(list.id, it) }
        onSortClickListener = { order, type -> openSortOrderDialog(order, type) }
      }
      fragmentListDetailsManageButton.onClick { toggleReorderMode() }
    }
  }

  private fun setupInsets() {
    with(binding) {
      fragmentListDetailsRoot.doOnApplyWindowInsets { view, insets, padding, _ ->
        val inset = insets.getInsets(WindowInsetsCompat.Type.systemBars())
        view.updatePadding(top = padding.top + inset.top)
      }
      fragmentListDetailsRecycler.doOnApplyWindowInsets { view, insets, _, _ ->
        val inset = insets.getInsets(WindowInsetsCompat.Type.systemBars())
        view.updatePadding(bottom = inset.bottom + recyclerPaddingBottom)
      }
    }
  }

  /**
   * Makes the header scroll with the list as if it were the list's first row.
   *
   * The recycler's top padding is kept equal to the header's height, so the first item starts right below it.
   * The header then follows that item: it is moved up by however far the item has scrolled from its resting place, and once the item is off screen the header is too.
   * Reading the item's position, rather than adding up scroll deltas, keeps the two in step through restores, jumps to the top and changes to the items above the fold.
   */
  private fun setupScrollingHeader() {
    with(binding) {
      fragmentListDetailsHeader.addOnLayoutChangeListener { header, _, top, _, bottom, _, oldTop, _, oldBottom ->
        if (bottom - top != oldBottom - oldTop) {
          fragmentListDetailsRecycler.updatePadding(top = header.height)
        }
      }
      fragmentListDetailsRecycler.addOnScrollListener(
        object : RecyclerView.OnScrollListener() {
          override fun onScrolled(
            recyclerView: RecyclerView,
            dx: Int,
            dy: Int,
          ) = syncHeader()
        },
      )
      fragmentListDetailsRecycler.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> syncHeader() }
    }
  }

  private fun syncHeader() {
    with(binding) {
      val header = fragmentListDetailsHeader
      val recycler = fragmentListDetailsRecycler
      val layoutManager = recycler.layoutManager ?: return
      // The header starts below the status bar, so it has to travel its own height plus that inset to clear the screen.
      // The status bar is transparent, and stopping at the header's height alone leaves the chips showing through it.
      val hidden = -header.bottom.toFloat()
      val firstItem = layoutManager.findViewByPosition(0)
      header.translationY =
        when (firstItem) {
          null -> if (layoutManager.itemCount == 0) 0F else hidden
          else -> (layoutManager.getDecoratedTop(firstItem) - recycler.paddingTop).toFloat().coerceIn(hidden, 0F)
        }
    }
  }

  private fun renderDescription(description: String?) {
    with(binding.fragmentListDetailsDescription) {
      text = description
      visibleIf(!description.isNullOrBlank())
    }
  }

  private fun setupRecycler() {
    layoutManager =
      ListDetailsLayoutManagerProvider
        .provideLayoutManger(requireContext(), LIST_NORMAL, tabletGridSpanSize)
    adapter =
      ListDetailsAdapter(
        itemClickListener = { openItemDetails(it) },
        missingImageListener = { item: ListDetailsItem, force: Boolean ->
          viewModel.loadMissingImage(item, force)
        },
        missingTranslationListener = {
          viewModel.loadMissingTranslation(it)
        },
        itemsChangedListener = {
          binding.fragmentListDetailsRecycler.scrollToPosition(0)
        },
        itemsClearedListener = {
          if (isReorderMode) viewModel.updateRanks(list.id, it)
        },
        itemsSwipedListener = {
          viewModel.deleteListItem(list.id, it)
        },
        itemDragStartListener = this,
        itemSwipeStartListener = this,
      ).apply {
        stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY
      }
    binding.fragmentListDetailsRecycler.apply {
      adapter = this@ListDetailsFragment.adapter
      layoutManager = this@ListDetailsFragment.layoutManager
      (itemAnimator as SimpleItemAnimator).supportsChangeAnimations = false
      setHasFixedSize(true)
      addItemDecoration(ListDetailsListItemDecoration(requireContext(), R.dimen.spaceSmall))
    }

    val touchCallback = ReorderListCallback(requireContext(), adapter as ReorderListCallbackAdapter)
    touchHelper = ItemTouchHelper(touchCallback)
    touchHelper?.attachToRecyclerView(binding.fragmentListDetailsRecycler)
  }

  override fun setupBackPressed() {
    val dispatcher = requireActivity().onBackPressedDispatcher
    dispatcher.addCallback(viewLifecycleOwner) {
      if (isReorderMode) {
        toggleReorderMode()
      } else {
        isEnabled = false
        findNavControl()?.popBackStack()
      }
    }
  }

  private fun openSortOrderDialog(
    order: SortOrder,
    type: SortType,
  ) {
    val options = listOf(RANK, NAME, RATING, USER_RATING, NEWEST, DATE_ADDED, RANDOM)
    val args = SortOrderBottomSheet.createBundle(options, order, type)

    setFragmentResultListener(REQUEST_SORT_ORDER) { _, bundle ->
      val sortOrder = bundle.requireSerializable<SortOrder>(ARG_SELECTED_SORT_ORDER)
      val sortType = bundle.requireSerializable<SortType>(ARG_SELECTED_SORT_TYPE)
      viewModel.setSortOrder(list.id, sortOrder, sortType)
    }

    navigateTo(R.id.actionListDetailsFragmentToSortOrder, args)
  }

  private fun openDeleteDialog() {
    modal()
      .setTitle(R.string.textConfirmDeleteListTitle)
      .setMessage(R.string.textConfirmDeleteListSubtitle)
      .setPositiveButton(R.string.textYes) { modal ->
        viewModel.deleteList(list.id)
        modal.dismiss()
      }.setNegativeButton(R.string.textNo)
      .show()
  }

  private fun openMergeDialog(targets: List<CustomList>) {
    modal()
      .setTitle(R.string.textMergeListPickTitle)
      .setItems(targets.map { it.name }) { index ->
        openMergeConfirmDialog(targets[index])
      }.show()
  }

  private fun openMergeConfirmDialog(target: CustomList) {
    val name =
      viewModel.uiState.value.listDetails
        ?.name ?: list.name
    modal()
      .setTitle(R.string.textConfirmMergeListTitle)
      .setMessage(getString(R.string.textConfirmMergeListSubtitle, name, target.name))
      .setPositiveButton(R.string.textYes) { modal ->
        viewModel.mergeList(list.id, target.id)
        modal.dismiss()
      }.setNegativeButton(R.string.textNo)
      .show()
  }

  private fun openEditDialog() {
    setFragmentResultListener(NavigationArgs.REQUEST_CREATE_LIST) { _, _ ->
      viewModel.loadDetails(list.id)
    }
    val bundle = Bundle().apply { putParcelable(ARG_LIST, list) }
    navigateTo(R.id.actionListDetailsFragmentToEditListDialog, bundle)
  }

  private fun openItemDetails(listItem: ListDetailsItem) {
    disableUi()
    binding.fragmentListDetailsRoot
      .fadeOut(150) {
        val bundle =
          Bundle().apply {
            listItem.show?.tmdbId?.let { putLong(ARG_SHOW_ID, it) }
            listItem.movie?.tmdbId?.let { putLong(ARG_MOVIE_ID, it) }
          }
        val destination =
          when {
            listItem.isShow() -> R.id.actionListDetailsFragmentToShowDetailsFragment
            listItem.isMovie() -> R.id.actionListDetailsFragmentToMovieDetailsFragment
            else -> throw IllegalStateException()
          }
        navigateTo(destination, bundle)
      }.add(animations)
  }

  private fun openPopupMenu(quickRemoveEnabled: Boolean) {
    PopupMenu(requireContext(), binding.fragmentListDetailsMoreButton, Gravity.CENTER).apply {
      inflate(R.menu.menu_list_details)
      // Merging needs somewhere to merge into.
      val mergeTargets = viewModel.uiState.value.mergeTargets
      menu.findItem(R.id.menuListDetailsMerge).isVisible = mergeTargets.isNotEmpty()
      setOnMenuItemClickListener { menuItem ->
        when (menuItem.itemId) {
          R.id.menuListDetailsEdit -> openEditDialog()
          R.id.menuListDetailsMerge -> openMergeDialog(mergeTargets)
          R.id.menuListDetailsDelete -> openDeleteDialog()
        }
        true
      }
      show()
    }
  }

  private fun toggleReorderMode() {
    isReorderMode = !isReorderMode
    viewModel.setReorderMode(list.id, isReorderMode)
  }

  private fun render(uiState: ListDetailsUiState) {
    fun renderTitle(
      name: String?,
      itemsCount: Int? = null,
    ) {
      if (name.isNullOrBlank()) return
      binding.fragmentListDetailsTitle.text =
        when {
          itemsCount != null && itemsCount > 0 -> "$name ($itemsCount)"
          else -> name
        }
    }

    uiState.run {
      renderTitle(listDetails?.name, listItems?.size)
      with(binding) {
        viewMode.let {
          if (adapter?.listViewMode != it) {
            layoutManager =
              ListDetailsLayoutManagerProvider
                .provideLayoutManger(requireContext(), it, tabletGridSpanSize)
            adapter?.listViewMode = it
            fragmentListDetailsRecycler.let { recycler ->
              recycler.layoutManager = layoutManager
              recycler.adapter = adapter
            }
          }
        }
        listDetails?.let { details ->
          val isQuickRemoveEnabled = isQuickRemoveEnabled
          renderDescription(details.description)
          fragmentListDetailsMoreButton.onClick { openPopupMenu(isQuickRemoveEnabled) }
          fragmentListDetailsFiltersView.setFilters(details.filterTypeLocal, details.sortByLocal, details.sortHowLocal)
        }
        listItems?.let {
          val isRealEmpty = it.isEmpty() && listDetails?.filterTypeLocal?.containsAll(Mode.getAll()) == true
          fragmentListDetailsEmptyView.root.fadeIf(it.isEmpty())
          fragmentListDetailsManageButton.visibleIf(!isRealEmpty)

          val scrollTop = resetScroll?.consume() == true
          view?.post {
            adapter?.setItems(it, scrollTop)
          }
          (layoutManager as? GridLayoutManager)?.withSpanSizeLookup { pos ->
            adapter
              ?.items
              ?.get(pos)
              ?.image
              ?.type
              ?.getSpan(isTablet)!!
          }
        }
        isManageMode.let { isManageMode ->
          if (listItems?.isEmpty() == true && listDetails?.filterTypeLocal?.containsAll(Mode.getAll()) == true) {
            return@let
          }

          fragmentListDetailsManageButton.visibleIf(!isManageMode)
          fragmentListDetailsMoreButton.visibleIf(!isManageMode)

          if (isManageMode) {
            fragmentListDetailsTitle.text = getString(R.string.textChangeRanks)
            renderDescription(getString(R.string.textChangeRanksSubtitle))
          } else {
            renderTitle(listDetails?.name ?: list.name, listItems?.size)
            renderDescription(listDetails?.description)
          }

          if (resetScroll?.consume() == true) {
            fragmentListDetailsRecycler.scrollToPosition(0)
          }
        }
        isFiltersVisible.let {
          fragmentListDetailsFiltersView.visibleIf(it)
        }
        isLoading.let {
          fragmentListDetailsLoadingView.visibleIf(it)
          if (it) disableUi() else enableUi()
        }
        deleteEvent?.let { event ->
          event.consume()?.let { navigateBack() }
        }
      }
    }
  }

  override fun onListItemDragStarted(viewHolder: RecyclerView.ViewHolder) {
    touchHelper?.startDrag(viewHolder)
  }

  override fun onListItemSwipeStarted(viewHolder: RecyclerView.ViewHolder) {
    touchHelper?.startSwipe(viewHolder)
  }

  override fun onDestroyView() {
    adapter = null
    touchHelper = null
    layoutManager = null
    super.onDestroyView()
  }
}
