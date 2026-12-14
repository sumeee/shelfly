package xyz.stignarnia.uiBase.notifications

import android.Manifest
import android.app.PendingIntent
import android.app.PendingIntent.FLAG_IMMUTABLE
import android.app.PendingIntent.FLAG_UPDATE_CURRENT
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Data
import com.bumptech.glide.Glide
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import timber.log.Timber
import xyz.stignarnia.common.Config
import xyz.stignarnia.common.dispatchers.CoroutineDispatchers
import xyz.stignarnia.common.extensions.nowUtcMillis
import xyz.stignarnia.common.extensions.toMillis
import xyz.stignarnia.dataLocal.LocalDataSource
import xyz.stignarnia.uiBase.R
import xyz.stignarnia.uiBase.notifications.AnnouncementWorker.Companion.DATA_CHANNEL
import xyz.stignarnia.uiBase.notifications.AnnouncementWorker.Companion.DATA_CONTENT
import xyz.stignarnia.uiBase.notifications.AnnouncementWorker.Companion.DATA_EPISODE_ID
import xyz.stignarnia.uiBase.notifications.AnnouncementWorker.Companion.DATA_IMAGE_URL
import xyz.stignarnia.uiBase.notifications.AnnouncementWorker.Companion.DATA_MOVIE_ID
import xyz.stignarnia.uiBase.notifications.AnnouncementWorker.Companion.DATA_SEASON_ID
import xyz.stignarnia.uiBase.notifications.AnnouncementWorker.Companion.DATA_SHOW_ID
import xyz.stignarnia.uiBase.notifications.AnnouncementWorker.Companion.DATA_TITLE
import xyz.stignarnia.uiBase.utilities.AndroidVersion
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

/**
 * Builds and posts the episode and movie announcements, for [AnnouncementWorker] and for the buttons on them handled by [AnnouncementActionReceiver].
 * Every notification it posts for one announcement carries the same id, so the "Marked as watched" confirmation and an undo replace the announcement in place rather than stacking beside it.
 */
@Singleton
class AnnouncementNotifier
  @Inject
  constructor(
    @param:ApplicationContext private val context: Context,
    private val localSource: LocalDataSource,
    private val dispatchers: CoroutineDispatchers,
  ) {
    companion object {
      /** Opens Progress at the show's row, set on announcements for shows in My Shows. */
      const val EXTRA_PROGRESS_SHOW_ID = "EXTRA_PROGRESS_SHOW_ID"

      // The keys BaseActivity reads, shared with the widgets.
      private const val EXTRA_SHOW_ID = "EXTRA_SHOW_ID"
      private const val EXTRA_MOVIE_ID = "EXTRA_MOVIE_ID"

      // Long enough to read the line and reach Undo, short enough to be gone before the shade is opened again.
      private const val MARKED_TIMEOUT_MS = 8000L

      // The poster is a nicety: a button tap runs inside a broadcast's few seconds, and a slow or cold image load must not use them up.
      private const val IMAGE_TIMEOUT_S = 3L
    }

    /**
     * Posts the announcement described by [input], with a "Mark as watched" button when [canMarkWatched] allows it.
     * [isSilent] is for putting it back after an undo, which must not ring a second time for the same episode.
     */
    suspend fun post(
      input: Data,
      isSilent: Boolean = false,
    ) = withContext(dispatchers.IO) {
      val title = input.getString(DATA_TITLE)
      val showId = input.getLong(DATA_SHOW_ID, -1)
      val isMyShows = showId != -1L && localSource.myShows.getById(showId) != null

      val notification =
        baseBuilder(input)
          .setContentText(input.getString(DATA_CONTENT))
          .setContentIntent(createContentIntent(input, isMyShows))
          .setPriority(NotificationCompat.PRIORITY_DEFAULT)
          .setSilent(isSilent)

      if (canMarkWatched(input)) {
        notification.addAction(
          R.drawable.ic_check,
          context.getString(R.string.textNotificationMarkWatched),
          AnnouncementActionReceiver.createIntent(context, AnnouncementActionReceiver.ACTION_MARK_WATCHED, input, notificationIdOf(title)),
        )
      }

      loadImage(input)?.let { notification.setLargeIcon(it) }
      notify(notificationIdOf(title), notification)
    }

    /** Replaces the announcement with a short-lived confirmation that offers to undo the mark. */
    suspend fun postMarkedWatched(input: Data) =
      withContext(dispatchers.IO) {
        val notificationId = notificationIdOf(input.getString(DATA_TITLE))
        val notification =
          baseBuilder(input)
            .setContentText(context.getString(R.string.textNotificationMarkedWatched))
            .setContentIntent(createContentIntent(input, isMyShows = true))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setTimeoutAfter(MARKED_TIMEOUT_MS)
            .addAction(
              R.drawable.ic_undo,
              context.getString(R.string.textNotificationUndo),
              AnnouncementActionReceiver.createIntent(context, AnnouncementActionReceiver.ACTION_UNDO, input, notificationId),
            )

        loadImage(input)?.let { notification.setLargeIcon(it) }
        notify(notificationId, notification)
      }

    fun cancel(input: Data) = NotificationManagerCompat.from(context).cancel(notificationIdOf(input.getString(DATA_TITLE)))

    /**
     * Whether marking the announced episode watched from the notification is the right thing to offer.
     * It is only when the show is in My Shows, the episode has already aired - a notification set to arrive before air time has nothing to mark yet - it is still unwatched, and it is the user's next episode.
     * A user who is behind would otherwise have a later episode marked while the ones before it stay unwatched, so for them the notification only opens Progress, where the row offers the episode they actually have next.
     */
    suspend fun canMarkWatched(input: Data): Boolean =
      withContext(dispatchers.IO) {
        val showId = input.getLong(DATA_SHOW_ID, -1)
        val episodeId = input.getLong(DATA_EPISODE_ID, -1)
        val seasonId = input.getLong(DATA_SEASON_ID, -1)

        fun no(reason: String): Boolean {
          Timber.d("Announcement for show $showId episode $episodeId offers no mark: $reason")
          return false
        }
        if (showId == -1L || episodeId == -1L || seasonId == -1L) return@withContext no("ids missing, season $seasonId")
        if (localSource.myShows.getById(showId) == null) return@withContext no("show not in My Shows")

        val now = nowUtcMillis()
        val episode = localSource.episodes.getById(showId, episodeId) ?: return@withContext no("episode not stored")
        val airedAt = episode.firstAired?.toMillis() ?: return@withContext no("no air date")
        if (episode.isWatched) return@withContext no("already watched")
        if (episode.idSeason != seasonId) return@withContext no("stored season ${episode.idSeason} differs from $seasonId")
        if (airedAt > now) return@withContext no("airs at $airedAt, now $now")

        val next = localSource.episodes.getFirstUnwatched(showId, now)
        if (next?.idTmdb != episodeId) return@withContext no("next episode to watch is ${next?.idTmdb}")
        true
      }

    private fun baseBuilder(input: Data) =
      NotificationCompat
        .Builder(context, input.getString(DATA_CHANNEL)!!)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(input.getString(DATA_TITLE))
        .setAutoCancel(true)
        .setOnlyAlertOnce(true)
        .setColor(ContextCompat.getColor(context, R.color.colorNotificationDark))

    private fun createContentIntent(
      input: Data,
      isMyShows: Boolean,
    ): PendingIntent {
      var requestCode = 0L
      val targetClass = Class.forName(Config.HOST_ACTIVITY_NAME)
      val notifyIntent =
        Intent(context, targetClass).apply {
          val showId = input.getLong(DATA_SHOW_ID, -1)
          val movieId = input.getLong(DATA_MOVIE_ID, -1)
          when {
            showId != -1L -> {
              // A show in My Shows has a row in Progress, which is where its next episode is checked off.
              // A watchlist premiere has none, so it keeps opening the show's own page.
              putExtra(if (isMyShows) EXTRA_PROGRESS_SHOW_ID else EXTRA_SHOW_ID, showId.toString())
              requestCode = showId
            }

            movieId != -1L -> {
              putExtra(EXTRA_MOVIE_ID, movieId.toString())
              requestCode = movieId
            }
          }
          flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
      return PendingIntent.getActivity(
        context,
        requestCode.toInt(),
        notifyIntent,
        FLAG_IMMUTABLE or FLAG_UPDATE_CURRENT,
      )
    }

    private fun loadImage(input: Data): android.graphics.Bitmap? {
      val imageUrl = input.getString(DATA_IMAGE_URL)
      if (imageUrl.isNullOrBlank()) return null
      val target =
        Glide
          .with(context)
          .asBitmap()
          .load(imageUrl)
          .submit()
      return try {
        target.get(IMAGE_TIMEOUT_S, TimeUnit.SECONDS)
      } catch (_: Exception) {
        null
      } finally {
        Glide.with(context).clear(target)
      }
    }

    private fun notificationIdOf(title: String?) =
      when {
        !title.isNullOrBlank() -> title.hashCode()
        else -> Random.nextInt()
      }

    private fun notify(
      notificationId: Int,
      notification: NotificationCompat.Builder,
    ) {
      // POST_NOTIFICATIONS became a runtime permission in Android 13; below that it does not exist and posting is always allowed.
      // Checked here rather than through a helper, because notify() drops the notification silently when the permission was refused.
      if (AndroidVersion.isAtLeastAndroid13 &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED
      ) {
        return
      }
      NotificationManagerCompat.from(context).notify(notificationId, notification.build())
    }
  }

private val longKeys = listOf(DATA_SHOW_ID, DATA_MOVIE_ID, DATA_EPISODE_ID, DATA_SEASON_ID)
private val stringKeys = listOf(DATA_TITLE, DATA_CONTENT, DATA_CHANNEL, DATA_IMAGE_URL)

/** The announcement's input, carried on a button's intent so the receiver can rebuild the same notification. */
internal fun Data.toBundle(): Bundle {
  // Read through an explicit receiver: inside Bundle().apply, getLong and getString resolve to the new, empty Bundle rather than to this Data.
  val data = this
  return Bundle().apply {
    longKeys.filter { data.hasKeyWithValueOfType(it, Long::class.javaObjectType) }.forEach { putLong(it, data.getLong(it, -1)) }
    stringKeys.forEach { key -> data.getString(key)?.let { putString(key, it) } }
  }
}

internal fun Bundle.toAnnouncementData(): Data {
  val bundle = this
  return Data
    .Builder()
    .apply {
      longKeys.filter { bundle.containsKey(it) }.forEach { putLong(it, bundle.getLong(it)) }
      stringKeys.forEach { key -> bundle.getString(key)?.let { putString(key, it) } }
    }.build()
}
