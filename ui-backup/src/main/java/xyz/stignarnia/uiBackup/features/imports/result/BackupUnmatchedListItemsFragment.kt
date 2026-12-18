package xyz.stignarnia.uiBackup.features.imports.result

import android.os.Bundle
import android.view.View
import androidx.activity.addCallback
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import dagger.hilt.android.AndroidEntryPoint
import xyz.stignarnia.uiBackup.R
import xyz.stignarnia.uiBackup.databinding.FragmentBackupUnmatchedItemsBinding
import xyz.stignarnia.uiBase.utilities.viewBinding
import javax.inject.Inject

@AndroidEntryPoint
class BackupUnmatchedListItemsFragment : Fragment(R.layout.fragment_backup_unmatched_items) {
  private val binding by viewBinding(FragmentBackupUnmatchedItemsBinding::bind)

  @Inject
  internal lateinit var resultHolder: BackupImportResultHolder

  override fun onViewCreated(
    view: View,
    savedInstanceState: Bundle?,
  ) {
    super.onViewCreated(view, savedInstanceState)
    setupBackPressed()
    setupView()
  }

  private fun setupBackPressed() {
    val dispatcher = requireActivity().onBackPressedDispatcher
    dispatcher.addCallback(viewLifecycleOwner) {
      findNavController().popBackStack()
    }
  }

  private fun setupView() {
    val listIndex = arguments?.getInt(ARG_LIST_INDEX, -1) ?: -1
    val list = resultHolder.result?.unmatchedLists?.getOrNull(listIndex)

    val title = list?.title ?: getString(R.string.textBackupUnmatchedListsTitle)
    val items =
      list?.unmatchedItems.orEmpty().map { item ->
        BackupUnmatchedRowUi(
          title = item.title.resolve(requireContext()),
          reason = item.reason.resolve(requireContext()),
          isClickable = false,
        )
      }

    binding.setupPage(
      title = title,
      items = items,
      onBack = { findNavController().popBackStack() },
    )
  }

  companion object {
    const val ARG_LIST_INDEX = "list_index"
  }
}
