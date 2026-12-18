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
class BackupUnmatchedEpisodesFragment : Fragment(R.layout.fragment_backup_unmatched_items) {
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
    val showIndex = arguments?.getInt(ARG_SHOW_INDEX, -1) ?: -1
    val seasonIndex = arguments?.getInt(ARG_SEASON_INDEX, -1) ?: -1

    val show = resultHolder.result?.unmatchedShows?.getOrNull(showIndex)
    val season = show?.unmatchedSeasons?.getOrNull(seasonIndex)

    val title =
      if (season != null) {
        getString(R.string.textBackupUnmatchedSeasonSingle, season.seasonNumber)
      } else {
        getString(R.string.textBackupUnmatchedShowsTitle)
      }
    val items =
      season?.unmatchedEpisodes.orEmpty().map { episode ->
        BackupUnmatchedRowUi(
          title = episode.title ?: getString(R.string.textBackupUnmatchedEpisodeSingle, episode.episodeNumber),
          reason = episode.reason.resolve(requireContext()),
          isClickable = false,
        )
      }

    binding.setupPage(
      title = title,
      subtitle = show?.title?.resolve(requireContext()),
      items = items,
      onBack = { findNavController().popBackStack() },
    )
  }

  companion object {
    const val ARG_SHOW_INDEX = "show_index"
    const val ARG_SEASON_INDEX = "season_index"
  }
}
