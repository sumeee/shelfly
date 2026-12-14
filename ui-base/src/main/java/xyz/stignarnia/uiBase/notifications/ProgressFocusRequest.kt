package xyz.stignarnia.uiBase.notifications

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A show the Progress list should scroll to, set when an episode announcement is tapped.
 * Held here rather than passed as a navigation argument because the Progress screen may already be on screen, in which case navigating to its tab keeps the fragment it has and its arguments never change.
 * The list consumes it once it has loaded, so a later reload or a recreation does not jump back to the row.
 * It also expires: if the user leaves Progress before the list loads, the request must not fire the next time they open it, which may be hours later.
 */
@Singleton
class ProgressFocusRequest
  @Inject
  constructor() {
    private companion object {
      // Covers a cold start and a full list load on a slow device, and nothing like a later visit.
      const val EXPIRY_MS = 30_000L
    }

    private val requestState = MutableStateFlow<Request?>(null)

    /** Emits whenever a request is made or consumed; read [current] for the show itself. */
    val changes: StateFlow<Request?> = requestState.asStateFlow()

    fun request(showId: Long) {
      requestState.value = Request(showId, SystemClock.elapsedRealtime())
    }

    /** The requested show, or null when there is none or it has expired, in which case it is dropped. */
    fun current(): Long? {
      val request = requestState.value ?: return null
      if (SystemClock.elapsedRealtime() - request.madeAt > EXPIRY_MS) {
        requestState.compareAndSet(request, null)
        return null
      }
      return request.showId
    }

    fun consume(showId: Long) {
      requestState.value?.takeIf { it.showId == showId }?.let { requestState.compareAndSet(it, null) }
    }

    data class Request(
      val showId: Long,
      val madeAt: Long,
    )
  }
