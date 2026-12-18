package xyz.stignarnia.uiSettings.sections.webdav

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup.MarginLayoutParams
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.fragment.app.viewModels
import dagger.hilt.android.AndroidEntryPoint
import xyz.stignarnia.common.extensions.dateFromMillis
import xyz.stignarnia.common.extensions.toLocalZone
import xyz.stignarnia.uiBackup.features.sync.model.SyncDeviceInfo
import xyz.stignarnia.uiBase.BaseFragment
import xyz.stignarnia.uiBase.dates.DateFormatProvider
import xyz.stignarnia.uiBase.utilities.extensions.capitalizeWords
import xyz.stignarnia.uiBase.utilities.extensions.colorFromAttr
import xyz.stignarnia.uiBase.utilities.extensions.doOnApplyWindowInsets
import xyz.stignarnia.uiBase.utilities.extensions.hideKeyboard
import xyz.stignarnia.uiBase.utilities.extensions.launchAndRepeatStarted
import xyz.stignarnia.uiBase.utilities.extensions.navigateBack
import xyz.stignarnia.uiBase.utilities.extensions.onClick
import xyz.stignarnia.uiBase.utilities.extensions.showInfoSnackbar
import xyz.stignarnia.uiBase.utilities.extensions.visibleIf
import xyz.stignarnia.uiBase.utilities.viewBinding
import xyz.stignarnia.uiSettings.R
import xyz.stignarnia.uiSettings.databinding.FragmentSettingsWebdavBinding
import xyz.stignarnia.uiSettings.databinding.ItemSyncedDeviceBinding
import xyz.stignarnia.uiSettings.databinding.ViewDeviceNameInputBinding
import xyz.stignarnia.uiSettings.sections.backup.ConnectionTest
import xyz.stignarnia.uiSettings.sections.backup.DevicesLoadState
import xyz.stignarnia.uiSettings.sections.backup.SettingsBackupUiState
import xyz.stignarnia.uiSettings.sections.backup.SettingsBackupViewModel
import javax.inject.Inject

/**
 * The WebDAV page, opened from the WebDAV row under Backup and by the welcome flow and the sync failure notification.
 * It shares [SettingsBackupViewModel] with the Backup section, since both read and write the same settings.
 */
@AndroidEntryPoint
class SettingsWebDavFragment : BaseFragment<SettingsBackupViewModel>(R.layout.fragment_settings_webdav) {
  override val viewModel by viewModels<SettingsBackupViewModel>()
  private val binding by viewBinding(FragmentSettingsWebdavBinding::bind)

  @Inject
  lateinit var dateFormatProvider: DateFormatProvider

  override fun onViewCreated(
    view: View,
    savedInstanceState: Bundle?,
  ) {
    super.onViewCreated(view, savedInstanceState)
    viewModel.refresh()
    // On a recreated view the fields restore what was being typed, which must not be overwritten with the stored values.
    if (savedInstanceState == null) fillForm(viewModel.uiState.value)
    setupView()
    setupInsets()
    viewModel.loadDevices()

    launchAndRepeatStarted(
      { viewModel.uiState.collect { render(it) } },
    )
  }

  private fun fillForm(uiState: SettingsBackupUiState) {
    with(binding.webDavForm) {
      webdavUrlInput.setText(uiState.webDavUrl)
      webdavUsernameInput.setText(uiState.webDavUsername)
    }
  }

  private fun setupView() {
    with(binding) {
      backArrow.root.onClick { navigateBack() }
      webDavTestButton.onClick {
        viewModel.testConnection(formUrl(), formUsername(), formPassword())
      }
      webDavSaveButton.onClick { save() }
      settingsBackupDeviceName.onClick {
        if (viewModel.uiState.value.isWebDavConfigured) showDeviceNameSheet()
      }
    }
  }

  private fun setupInsets() {
    with(binding) {
      webDavRoot.doOnApplyWindowInsets { view, insets, padding, _ ->
        val inset = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
        view.updatePadding(
          top = padding.top + inset.top,
          bottom = padding.bottom + inset.bottom,
        )
        backArrow.root.updateLayoutParams<MarginLayoutParams> { topMargin = inset.top }
      }
    }
  }

  /**
   * The password field is emptied after saving: the stored password is never shown, and a blank field now means "keep the one just saved".
   * The device list is reloaded, since the server it lists may have just changed.
   */
  private fun save() {
    viewModel.saveWebDav(formUrl(), formUsername(), formPassword())
    with(binding) {
      webDavForm.webdavPasswordInput.text?.clear()
      root.findFocus()?.let {
        it.clearFocus()
        it.hideKeyboard()
      }
      webDavRoot.showInfoSnackbar(getString(R.string.textSettingsWebDavSaved))
    }
    viewModel.loadDevices()
  }

  private fun formUrl() =
    binding.webDavForm.webdavUrlInput.text
      ?.toString()
      .orEmpty()

  private fun formUsername() =
    binding.webDavForm.webdavUsernameInput.text
      ?.toString()
      .orEmpty()

  private fun formPassword() =
    binding.webDavForm.webdavPasswordInput.text
      ?.toString()
      .orEmpty()

  private fun render(uiState: SettingsBackupUiState) {
    with(binding) {
      // The stored password is never shown, so the hint is what says one is already set.
      webDavForm.webdavPasswordInputLayout.hint =
        getString(if (uiState.hasWebDavPassword) R.string.textSettingsWebDavPasswordSetHint else R.string.textSettingsWebDavPasswordHint)
      webDavTestButton.isEnabled = uiState.connectionTest != ConnectionTest.Testing
      renderTestResult(uiState.connectionTest)

      val configured = uiState.isWebDavConfigured
      val alpha = if (configured) 1.0F else DISABLED_ALPHA
      webDavCategorySync.alpha = alpha
      webDavDevicesMessage.alpha = alpha
      settingsBackupDeviceName.isEnabled = configured
      settingsBackupDeviceName.alpha = alpha
      settingsBackupDeviceNameValue.text =
        if (configured) uiState.deviceName else getString(R.string.textSettingsBackupDeviceNameDisabled)
      webDavDevices.root.visibleIf(configured)
      renderDevices(uiState.devicesLoadState)
    }
  }

  /**
   * Coloured by outcome so it reads at a glance: grey while testing, the accent once connected, red on failure.
   */
  private fun renderTestResult(test: ConnectionTest) {
    with(binding.webDavTestResult) {
      visibleIf(test != ConnectionTest.Idle)
      when (test) {
        is ConnectionTest.Idle -> {
          text = ""
        }

        is ConnectionTest.Testing -> {
          setText(R.string.textSettingsWebDavTesting)
          setTextColor(requireContext().colorFromAttr(android.R.attr.textColorSecondary))
        }

        is ConnectionTest.Succeeded -> {
          setText(R.string.textSettingsWebDavConnected)
          setTextColor(requireContext().colorFromAttr(R.attr.colorAccentText))
        }

        is ConnectionTest.Failed -> {
          setText(test.reason)
          setTextColor(requireContext().colorFromAttr(R.attr.colorError))
        }
      }
    }
  }

  private fun renderDevices(loadState: DevicesLoadState) {
    with(binding.webDavDevices) {
      devicesLoading.visibleIf(loadState is DevicesLoadState.Loading)
      devicesError.visibleIf(loadState is DevicesLoadState.Error)
      if (loadState is DevicesLoadState.Error) devicesError.setText(loadState.messageRes)
      val devices = (loadState as? DevicesLoadState.Loaded)?.devices
      devicesEmpty.visibleIf(devices?.isEmpty() == true)
      devicesList.visibleIf(!devices.isNullOrEmpty())
      devicesList.removeAllViews()
      devices?.forEach { addDevice(it) }
    }
  }

  private fun addDevice(device: SyncDeviceInfo) {
    val list = binding.webDavDevices.devicesList
    with(ItemSyncedDeviceBinding.inflate(layoutInflater, list, false)) {
      itemDeviceName.text =
        if (device.isCurrentDevice) {
          "${device.deviceName} (${getString(R.string.textSettingsBackupDevicesThisDevice)})"
        } else {
          device.deviceName
        }
      itemDeviceSubtitle.text =
        if (device.updatedAt > 0L) {
          getString(R.string.textSettingsBackupDevicesLastSynced, formatDate(device.updatedAt))
        } else {
          getString(R.string.textSettingsBackupDevicesNeverSynced)
        }
      itemDeviceDelete.onClick { confirmDeleteDevice(device) }
      list.addView(root)
    }
  }

  private fun confirmDeleteDevice(device: SyncDeviceInfo) {
    val message =
      if (device.isCurrentDevice) {
        getString(R.string.textSettingsBackupDevicesDeleteOwnMessage)
      } else {
        getString(R.string.textSettingsBackupDevicesDeleteMessage, device.deviceName)
      }

    modal()
      .setTitle(R.string.textSettingsBackupDevicesDeleteTitle)
      .setMessage(message)
      .setPositiveButton(xyz.stignarnia.uiBase.R.string.textRemove) { modal ->
        viewModel.deleteDevice(device.deviceId)
        modal.dismiss()
      }.setNegativeButton(R.string.textCancel)
      .show()
  }

  private fun showDeviceNameSheet() {
    val currentName = viewModel.uiState.value.deviceName
    val inputBinding = ViewDeviceNameInputBinding.inflate(LayoutInflater.from(requireContext()))
    inputBinding.deviceNameInput.setText(currentName)
    inputBinding.deviceNameInput.setSelection(currentName.length)

    sheet()
      .setTitle(R.string.textSettingsBackupDeviceNameTitle)
      .setMessage(R.string.textSettingsBackupDeviceNameDialogMessage)
      .setView(inputBinding.root)
      .setNeutralButton(R.string.textSettingsBackupDeviceNameReset) {
        viewModel.setDeviceName("")
        val defaultName = viewModel.uiState.value.deviceName
        inputBinding.deviceNameInput.setText(defaultName)
        inputBinding.deviceNameInput.setSelection(defaultName.length)
      }.setPositiveButton(R.string.textOk) { sheet ->
        viewModel.setDeviceName(
          inputBinding.deviceNameInput.text
            ?.toString()
            ?.trim()
            .orEmpty(),
        )
        sheet.dismiss()
      }.setNegativeButton(R.string.textCancel)
      .show()
  }

  private fun formatDate(timestamp: Long): String {
    val date = dateFromMillis(timestamp).toLocalZone()
    return dateFormatProvider.loadFullHourFormat().format(date).capitalizeWords()
  }

  private companion object {
    const val DISABLED_ALPHA = 0.5F
  }
}
