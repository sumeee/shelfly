package xyz.stignarnia.uiBase.notifications

import android.app.PendingIntent
import android.app.PendingIntent.FLAG_IMMUTABLE
import android.app.PendingIntent.FLAG_UPDATE_CURRENT
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.Data
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import timber.log.Timber
import xyz.stignarnia.common.dispatchers.CoroutineDispatchers
import xyz.stignarnia.dataLocal.LocalDataSource
import xyz.stignarnia.repository.EpisodesManager
import xyz.stignarnia.uiBase.common.WidgetsProvider
import xyz.stignarnia.uiBase.events.EventsManager
import xyz.stignarnia.uiBase.events.ReloadData
import xyz.stignarnia.uiBase.notifications.AnnouncementWorker.Companion.DATA_EPISODE_ID
import xyz.stignarnia.uiBase.notifications.AnnouncementWorker.Companion.DATA_SEASON_ID
import xyz.stignarnia.uiBase.notifications.AnnouncementWorker.Companion.DATA_SHOW_ID
import xyz.stignarnia.uiModel.IdTmdb

/**
 * Handles the buttons on an episode announcement: "Mark as watched", and the "Undo" on the confirmation that replaces it.
 * Runs without opening the app, so it does itself what the app's own check does afterwards: reload the open lists and update the widgets.
 * It does not reschedule announcements, as neither the in-app check nor the widget does.
 * A refresh cancels every queued announcement and only requeues episodes still ahead of their notification time, so one run while other shows' announcements are due but not yet posted would drop those for good - and a button tap happens exactly when announcements are going out.
 */
class AnnouncementActionReceiver : BroadcastReceiver() {
  /**
   * Dependencies are fetched from the application component rather than injected with @AndroidEntryPoint.
   * Hilt injects a receiver from its generated parent's onReceive, which the source has to call through super - and BroadcastReceiver.onReceive is abstract, so Kotlin refuses that call.
   */
  @EntryPoint
  @InstallIn(SingletonComponent::class)
  interface Dependencies {
    fun episodesManager(): EpisodesManager

    fun localSource(): LocalDataSource

    fun announcementNotifier(): AnnouncementNotifier

    fun eventsManager(): EventsManager

    fun dispatchers(): CoroutineDispatchers
  }

  private lateinit var episodesManager: EpisodesManager
  private lateinit var localSource: LocalDataSource
  private lateinit var announcementNotifier: AnnouncementNotifier

  companion object {
    const val ACTION_MARK_WATCHED = "xyz.stignarnia.shelfly.action.ANNOUNCEMENT_MARK_WATCHED"
    const val ACTION_UNDO = "xyz.stignarnia.shelfly.action.ANNOUNCEMENT_UNDO"
    private const val EXTRA_INPUT = "EXTRA_ANNOUNCEMENT_INPUT"

    fun createIntent(
      context: Context,
      action: String,
      input: Data,
      requestCode: Int,
    ): PendingIntent {
      val intent =
        Intent(context, AnnouncementActionReceiver::class.java)
          .setAction(action)
          .putExtra(EXTRA_INPUT, input.toBundle())
      // The action is part of what tells two PendingIntents apart, so the two buttons of one announcement can share its request code without overwriting each other.
      return PendingIntent.getBroadcast(context, requestCode, intent, FLAG_IMMUTABLE or FLAG_UPDATE_CURRENT)
    }
  }

  override fun onReceive(
    context: Context,
    intent: Intent,
  ) {
    Timber.d("Announcement action ${intent.action} received")
    val input = intent.getBundleExtra(EXTRA_INPUT)?.toAnnouncementData()
    val action = intent.action
    if (input == null || action == null) {
      Timber.w("Announcement action dropped: input=$input action=$action")
      return
    }
    val appContext = context.applicationContext
    val dependencies = EntryPointAccessors.fromApplication(appContext, Dependencies::class.java)

    val pendingResult = goAsync()
    CoroutineScope(dependencies.dispatchers().IO).launch {
      try {
        // Resolved off the main thread: when the tap starts a cold process, building these opens the database and reads preferences from disk.
        episodesManager = dependencies.episodesManager()
        localSource = dependencies.localSource()
        announcementNotifier = dependencies.announcementNotifier()
        val eventsManager = dependencies.eventsManager()

        val isChanged =
          when (action) {
            ACTION_MARK_WATCHED -> markWatched(input)
            ACTION_UNDO -> undo(input)
            else -> false
          }
        Timber.d("Announcement action $action done, changed=$isChanged")
        if (isChanged) {
          eventsManager.sendEvent(ReloadData)
          (appContext as? WidgetsProvider)?.requestShowsWidgetsUpdate()
        }
      } catch (error: Throwable) {
        Timber.e(error, "Announcement action $action failed")
      } finally {
        pendingResult.finish()
      }
    }
  }

  /** Returns whether the episode's watched state changed. */
  private suspend fun markWatched(input: Data): Boolean {
    val showId = input.getLong(DATA_SHOW_ID, -1)
    val episodeId = input.getLong(DATA_EPISODE_ID, -1)
    val seasonId = input.getLong(DATA_SEASON_ID, -1)

    if (!announcementNotifier.canMarkWatched(input)) {
      Timber.d("Announcement mark skipped: episode $episodeId of show $showId is no longer the next one to watch")
      // A second tap before the confirmation replaced the button finds the episode already marked, and the confirmation is what should stay up.
      if (localSource.episodes.isEpisodeWatched(showId, episodeId)) return false
      // Otherwise the episode stopped being the user's next one since the notification was posted: put it back without the button.
      announcementNotifier.post(input, isSilent = true)
      return false
    }

    episodesManager.setEpisodeWatched(episodeId, seasonId, IdTmdb(showId), null)
    announcementNotifier.postMarkedWatched(input)
    return true
  }

  /** Returns whether the episode's watched state changed. */
  private suspend fun undo(input: Data): Boolean {
    val showId = input.getLong(DATA_SHOW_ID, -1)
    val episodeId = input.getLong(DATA_EPISODE_ID, -1)
    val seasonId = input.getLong(DATA_SEASON_ID, -1)

    val isShowFollowed = localSource.myShows.getById(showId) != null
    val episode = localSource.episodes.getById(showId, episodeId)
    if (!isShowFollowed || episode == null || localSource.seasons.getById(seasonId) == null) {
      // The show left My Shows in the seconds since the mark, so there is nothing left to undo it on.
      announcementNotifier.cancel(input)
      return false
    }

    if (episode.isWatched) {
      episodesManager.setEpisodeUnwatched(episodeId, seasonId, IdTmdb(showId))
    }
    announcementNotifier.post(input, isSilent = true)
    return episode.isWatched
  }
}
