package xyz.stignarnia.dataLocal.database.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Which numbering a show's episodes are read in, and whether the alternative one has been looked for.
 *
 * Every episode keeps its standard TMDB season and episode number.
 * When [status] is [STATUS_ALT] the alternative numbers stored on the episodes are the ones in use, and [selectedGroupId] names the TMDB episode group they came from.
 *
 * A show with no row has never been looked at.
 * A row is only written for a definitive answer or a failure to retry, mirroring `sync_trakt_log`.
 *
 * [selectedGroupId] is a hint when [status] is [STATUS_NOT_CHECKED]: a backup or another device named a group before this one verified it.
 */
@Entity(tableName = "show_groupings")
data class ShowGrouping(
  @PrimaryKey @ColumnInfo(name = "id_show_tmdb") val idTmdb: Long,
  @ColumnInfo(name = "status") val status: String,
  @ColumnInfo(name = "selected_group_id", defaultValue = "") val selectedGroupId: String,
  @ColumnInfo(name = "checked_at") val checkedAt: Long,
  // How many episodes the show had stored when its grouping was read.
  // A group never lists every episode, so the episodes without alternative numbers cannot tell a new episode from one the group leaves out; a different count can.
  @ColumnInfo(name = "episodes_count", defaultValue = "0") val episodesCount: Int = 0,
) {
  companion object {
    const val STATUS_NOT_CHECKED = "NOT_CHECKED"
    const val STATUS_STANDARD = "STANDARD"
    const val STATUS_ALT = "ALT"
    const val STATUS_FAILED = "FAILED"
  }
}
