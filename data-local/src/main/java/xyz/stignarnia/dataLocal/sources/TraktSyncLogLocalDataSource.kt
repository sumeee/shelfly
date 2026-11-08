package xyz.stignarnia.dataLocal.sources

import xyz.stignarnia.dataLocal.database.model.TraktSyncLog

interface TraktSyncLogLocalDataSource {
  suspend fun getAll(): List<TraktSyncLog>

  suspend fun upsert(log: TraktSyncLog)

  suspend fun delete(showTmdbId: Long)
}
