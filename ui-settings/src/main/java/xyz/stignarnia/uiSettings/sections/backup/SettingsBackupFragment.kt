package xyz.stignarnia.uiSettings.sections.backup

import android.os.Bundle
import android.view.View
import androidx.fragment.app.viewModels
import dagger.hilt.android.AndroidEntryPoint
import xyz.stignarnia.repository.settings.SettingsWebDavRepository
import xyz.stignarnia.uiBase.BaseFragment
import xyz.stignarnia.uiBase.utilities.extensions.launchAndRepeatStarted
import xyz.stignarnia.uiBase.utilities.extensions.onClick
import xyz.stignarnia.uiBase.utilities.extensions.visibleIf
import xyz.stignarnia.uiBase.utilities.viewBinding
import xyz.stignarnia.uiModel.BackupTarget
import xyz.stignarnia.uiSettings.R
import xyz.stignarnia.uiSettings.databinding.FragmentSettingsBackupBinding

@AndroidEntryPoint
class SettingsBackupFragment : BaseFragment<SettingsBackupViewModel>(R.layout.fragment_settings_backup) {
  companion object {
    /** Matches the argument declared on settingsFragment in the navigation graph. */
    const val ARG_OPEN_WEB_DAV = "openWebDav"
    private val RETENTION_PRESETS = listOf(1, 3, 5, 10, 30, 180, 365, SettingsWebDavRepository.RETENTION_KEEP_ALL)
  }

  override val viewModel by viewModels<SettingsBackupViewModel>()
  private val binding by viewBinding(FragmentSettingsBackupBinding::bind)

  override fun onViewCreated(
    view: View,
    savedInstanceState: Bundle?,
  ) {
    super.onViewCreated(view, savedInstanceState)
    setupView()

    launchAndRepeatStarted(
      { viewModel.uiState.collect { render(it) } },
    )

    viewModel.refresh()
    openWebDavPageIfRequested(view)
  }

  /**
   * The welcome flow and the sync failure notification send the user here to set sync up, so open the WebDAV page for them instead of leaving it one more tap away.
   * Settings stays underneath, so back from the WebDAV page lands on the Backup section the page belongs to.
   * The flag is cleared once consumed, otherwise the page would open again on every return to Settings.
   * Posted, because this runs while Settings itself is still being shown.
   */
  private fun openWebDavPageIfRequested(view: View) {
    val arguments = parentFragment?.arguments ?: return
    if (!arguments.getBoolean(ARG_OPEN_WEB_DAV, false)) return
    arguments.putBoolean(ARG_OPEN_WEB_DAV, false)
    view.post { openWebDavPage() }
  }

  private fun openWebDavPage() = navigateTo(R.id.actionSettingsFragmentToSettingsWebDav)

  private fun setupView() {
    with(binding) {
      settingsBackupExport.onClick {
        navigateTo(R.id.actionSettingsFragmentToBackupExport)
      }
      settingsBackupImport.onClick {
        navigateTo(R.id.actionSettingsFragmentToBackupImport)
      }
      settingsBackupWebDav.onClick { openWebDavPage() }
      settingsBackupTarget.onClick { showTargetDialog() }
      settingsBackupRetention.onClick { showRetentionDialog() }
    }
  }

  private fun render(uiState: SettingsBackupUiState) {
    with(binding) {
      settingsBackupWebDavValue.text =
        when {
          uiState.isWebDavConfigured -> uiState.webDavUrl
          else -> getString(R.string.textSettingsWebDavNotConfigured)
        }
      settingsBackupTargetValue.setText(uiState.backupTarget.displayName())
      settingsBackupRetentionValue.text = retentionLabel(uiState.backupRetention)
      // Choosing a destination is meaningless with nowhere to send it.
      settingsBackupTarget.visibleIf(uiState.isWebDavConfigured)
    }
  }

  /**
   * Presets rather than a number field: no keyboard, no invalid input, and "Keep all" is an option instead of a rule about zero.
   * The top end is a year of daily backups, with a month and six months below it.
   * A count set before the presets existed is slotted in where it falls, so it still shows as selected and is not changed until something else is picked.
   */
  private fun showRetentionDialog() {
    val current = viewModel.uiState.value.backupRetention
    val options = (RETENTION_PRESETS + current).distinct().sortedWith(compareBy<Int> { it == SettingsWebDavRepository.RETENTION_KEEP_ALL }.thenBy { it })
    showSingleChoiceModal(
      options = options,
      selected = current,
      label = ::retentionLabel,
    ) { viewModel.setBackupRetention(it) }
  }

  private fun retentionLabel(count: Int): String =
    when (count) {
      SettingsWebDavRepository.RETENTION_KEEP_ALL -> getString(R.string.textSettingsBackupRetentionKeepAll)
      else -> resources.getQuantityString(R.plurals.textSettingsBackupRetentionValue, count, count)
    }

  private fun showTargetDialog() =
    showSingleChoiceModal(
      options = BackupTarget.entries,
      selected = viewModel.uiState.value.backupTarget,
      label = { getString(it.displayName()) },
    ) { viewModel.setBackupTarget(it) }

  private fun BackupTarget.displayName() =
    when (this) {
      BackupTarget.LOCAL_FOLDER -> R.string.textSettingsBackupTargetLocal
      BackupTarget.WEBDAV -> R.string.textSettingsBackupTargetWebDav
    }
}
