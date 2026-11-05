package xyz.stignarnia.uiProgress.main

/**
 * Why the progress tabs were asked to reload, so a list can tell a reload that should keep its order from one that should sort it again.
 */
enum class ProgressReloadCause {
  /** The screen came back into view, or data changed somewhere else. */
  REFRESH,

  /** An episode was marked as watched from one of the progress tabs. */
  EPISODE_WATCHED,

  /** A show was changed from its context menu: pinned, put on hold, or removed. */
  SHOW_CHANGED,
}
