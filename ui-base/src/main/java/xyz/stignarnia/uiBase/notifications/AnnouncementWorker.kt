package xyz.stignarnia.uiBase.notifications

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class AnnouncementWorker
  @AssistedInject
  constructor(
    @Assisted context: Context,
    @Assisted workerParams: WorkerParameters,
    private val announcementNotifier: AnnouncementNotifier,
  ) : CoroutineWorker(context, workerParams) {
    companion object {
      const val DATA_SHOW_ID = "DATA_SHOW_ID"
      const val DATA_MOVIE_ID = "DATA_MOVIE_ID"
      const val DATA_EPISODE_ID = "DATA_EPISODE_ID"
      const val DATA_SEASON_ID = "DATA_SEASON_ID"
      const val DATA_TITLE = "DATA_TITLE"
      const val DATA_CONTENT = "DATA_CONTENT"
      const val DATA_CHANNEL = "DATA_CHANNEL"
      const val DATA_IMAGE_URL = "DATA_IMAGE_URL"
    }

    override suspend fun doWork(): Result {
      // Whether the episode can be marked from the notification is decided now rather than when it was scheduled, since the user may have caught up or fallen behind in between.
      // A refused notification permission ends in success too: there is nothing a retry would change.
      announcementNotifier.post(inputData)
      return Result.success()
    }
  }
