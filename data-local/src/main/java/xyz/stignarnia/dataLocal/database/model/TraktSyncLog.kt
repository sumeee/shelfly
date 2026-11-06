package xyz.stignarnia.dataLocal.database.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Records that Trakt was asked about a show, so the answer is not asked for again until it can have changed.
 *
 * [idTrakt] is null when Trakt does not know the show.
 * A row is only written for a definitive answer, never for a network failure or a rate limit.
 */
@Entity(tableName = "sync_trakt_log")
data class TraktSyncLog(
  @PrimaryKey @ColumnInfo(name = "id_show_tmdb") val idTmdb: Long,
  @ColumnInfo(name = "id_trakt") val idTrakt: Long?,
  @ColumnInfo(name = "synced_at") val syncedAt: Long,
)
