package xyz.stignarnia.uiBackup.features.imports.result

import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.ViewGroup.MarginLayoutParams
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import xyz.stignarnia.uiBackup.databinding.FragmentBackupUnmatchedItemsBinding
import xyz.stignarnia.uiBackup.databinding.ItemBackupUnmatchedHeaderBinding
import xyz.stignarnia.uiBase.utilities.extensions.doOnApplyWindowInsets
import xyz.stignarnia.uiBase.utilities.extensions.onClick
import xyz.stignarnia.uiBase.utilities.extensions.visibleIf

/**
 * Fills the page the four unmatched screens share: a title that scrolls with the rows, the rows themselves, and the floating back button.
 * The title is a row of the list, so the list stays visible when there is nothing to show and the empty message sits over it.
 */
internal fun FragmentBackupUnmatchedItemsBinding.setupPage(
  title: String,
  subtitle: String? = null,
  items: List<BackupUnmatchedRowUi>,
  onBack: () -> Unit,
) {
  backArrow.root.onClick { onBack() }

  val rowsAdapter = BackupUnmatchedAdapter()
  recyclerView.layoutManager = LinearLayoutManager(recyclerView.context)
  recyclerView.adapter = ConcatAdapter(BackupUnmatchedHeaderAdapter(title, subtitle), rowsAdapter)
  rowsAdapter.submitList(items)
  emptyView.visibleIf(items.isEmpty(), gone = true)

  recyclerView.doOnApplyWindowInsets { view, insets, padding, _ ->
    val inset = insets.getInsets(WindowInsetsCompat.Type.systemBars())
    view.updatePadding(
      top = padding.top + inset.top,
      bottom = padding.bottom + inset.bottom,
    )
    backArrow.root.updateLayoutParams<MarginLayoutParams> { topMargin = inset.top }
  }
}

private class BackupUnmatchedHeaderAdapter(
  private val title: String,
  private val subtitle: String?,
) : RecyclerView.Adapter<BackupUnmatchedHeaderAdapter.ViewHolder>() {
  override fun getItemCount() = 1

  override fun onCreateViewHolder(
    parent: ViewGroup,
    viewType: Int,
  ) = ViewHolder(ItemBackupUnmatchedHeaderBinding.inflate(LayoutInflater.from(parent.context), parent, false))

  override fun onBindViewHolder(
    holder: ViewHolder,
    position: Int,
  ) {
    with(holder.binding) {
      unmatchedHeaderTitle.text = title
      unmatchedHeaderSubtitle.text = subtitle
      unmatchedHeaderSubtitle.visibleIf(!subtitle.isNullOrBlank())
    }
  }

  class ViewHolder(
    val binding: ItemBackupUnmatchedHeaderBinding,
  ) : RecyclerView.ViewHolder(binding.root)
}
