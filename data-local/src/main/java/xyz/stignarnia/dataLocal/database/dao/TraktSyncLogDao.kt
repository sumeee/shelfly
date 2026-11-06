package xyz.stignarnia.dataLocal.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import xyz.stignarnia.dataLocal.database.model.TraktSyncLog
import xyz.stignarnia.dataLocal.sources.TraktSyncLogLocalDataSource

@Dao
interface TraktSyncLogDao : TraktSyncLogLocalDataSource {
  @Query("SELECT * FROM sync_trakt_log")
  override suspend fun getAll(): List<TraktSyncLog>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  override suspend fun upsert(log: TraktSyncLog)
}
