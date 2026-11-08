package xyz.stignarnia.dataLocal.database.dao

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import xyz.stignarnia.dataLocal.database.model.TraktSyncLog

@RunWith(AndroidJUnit4::class)
class TraktSyncLogDaoTest : BaseDaoTest() {
  @Test
  fun shouldInsertAndSaveDataIncludingAnUnknownTraktShow() {
    runBlocking {
      val known = TraktSyncLog(1, 1388, 999)
      val unknown = TraktSyncLog(2, null, 999)
      database.traktSyncLogDao().upsert(known)
      database.traktSyncLogDao().upsert(unknown)

      assertThat(database.traktSyncLogDao().getAll()).containsExactly(known, unknown)
    }
  }

  @Test
  fun shouldUpdateRowIfAlreadyExists() {
    runBlocking {
      database.traktSyncLogDao().upsert(TraktSyncLog(1, null, 999))
      database.traktSyncLogDao().upsert(TraktSyncLog(1, 1388, 888))

      assertThat(database.traktSyncLogDao().getAll()).containsExactly(TraktSyncLog(1, 1388, 888))
    }
  }

  @Test
  fun shouldDeleteOnlyTheRowOfTheGivenShow() {
    runBlocking {
      database.traktSyncLogDao().upsert(TraktSyncLog(1, 1388, 999))
      database.traktSyncLogDao().upsert(TraktSyncLog(2, 1389, 999))

      database.traktSyncLogDao().delete(1)

      assertThat(database.traktSyncLogDao().getAll()).containsExactly(TraktSyncLog(2, 1389, 999))
    }
  }
}
