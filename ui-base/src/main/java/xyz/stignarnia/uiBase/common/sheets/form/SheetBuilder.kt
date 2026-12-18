package xyz.stignarnia.uiBase.common.sheets.form

import android.app.Activity
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import xyz.stignarnia.uiBase.R
import xyz.stignarnia.uiBase.databinding.ViewFormSheetBinding
import xyz.stignarnia.uiBase.utilities.extensions.onClick
import xyz.stignarnia.uiBase.utilities.extensions.visible

/**
 * Assembles a slide-up sheet for a form: anything the user types into, or more than one thing on a single screen.
 * Picking one option from a list stays in [xyz.stignarnia.uiBase.common.views.modal.ModalBuilder]'s centred popup.
 *
 * The calls match ModalBuilder's, including that **a button never closes the sheet by itself**: the confirm lambda is handed the [FormSheet] and dismisses when it is satisfied.
 *
 * Inflated against the Activity, for the reason BaseBottomSheetFragment gives: the Activity's theme carries the Material You and AMOLED overlays, which a fresh wrapper around the style resource would lose.
 */
class SheetBuilder(
  activity: Activity,
) {
  private val dialog = BottomSheetDialog(activity, R.style.FormBottomSheetDialog)
  private val binding = ViewFormSheetBinding.inflate(LayoutInflater.from(activity))
  private val sheet = FormSheet(dialog, binding)

  fun setTitle(
    @StringRes textResId: Int,
  ) = apply { binding.formSheetTitle.show(textResId) }

  fun setMessage(
    @StringRes textResId: Int,
  ) = apply { binding.formSheetMessage.show(textResId) }

  fun setView(view: View) =
    apply {
      binding.formSheetContent.addView(view)
      binding.formSheetContent.visible()
    }

  fun setPositiveButton(
    @StringRes textResId: Int,
    onClick: (FormSheet) -> Unit,
  ) = apply {
    binding.formSheetPositiveButton.run {
      setText(textResId)
      visible()
      onClick { onClick(sheet) }
    }
  }

  /** A side action that leaves the sheet open, such as testing WebDAV credentials before saving them. */
  fun setNeutralButton(
    @StringRes textResId: Int,
    onClick: () -> Unit,
  ) = apply {
    binding.formSheetNeutralButton.run {
      setText(textResId)
      visible()
      onClick { onClick() }
    }
  }

  fun setNegativeButton(
    @StringRes textResId: Int,
    onClick: () -> Unit = {},
  ) = apply {
    binding.formSheetNegativeButton.run {
      setText(textResId)
      visible()
      onClick {
        onClick()
        sheet.dismiss()
      }
    }
  }

  fun setOnDismiss(action: () -> Unit) = apply { dialog.setOnDismissListener { action() } }

  /**
   * Opens fully expanded, since a half-open form hides its own buttons.
   *
   * The keyboard needs no handling here.
   * BottomSheetBehavior already pads the sheet by the bottom system window inset, and that inset includes the keyboard, so the form rides up above it on its own.
   * Padding for the keyboard again on top of that counted it twice: the content grew taller than the screen and was cut off just below the first field.
   */
  fun show(): FormSheet {
    dialog.setContentView(binding.root)
    with(dialog.behavior) {
      state = BottomSheetBehavior.STATE_EXPANDED
      skipCollapsed = true
    }
    dialog.show()
    return sheet
  }

  private fun TextView.show(
    @StringRes textResId: Int,
  ) {
    setText(textResId)
    isVisible = true
  }
}

/** The open sheet, as the confirm lambda and the caller of [SheetBuilder.show] see it. */
class FormSheet internal constructor(
  private val dialog: BottomSheetDialog,
  private val binding: ViewFormSheetBinding,
) {
  fun dismiss() = dialog.dismiss()

  /** For a neutral action that has to stand down while it is already running. */
  fun setNeutralButtonEnabled(enabled: Boolean) {
    binding.formSheetNeutralButton.isEnabled = enabled
  }
}
