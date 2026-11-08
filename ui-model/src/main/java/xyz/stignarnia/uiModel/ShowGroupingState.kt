package xyz.stignarnia.uiModel

/**
 * Which numbering a show's episodes are read in, and what is known about its alternative grouping.
 *
 * A show with no state at all has never been looked at, and reads in the standard numbering.
 */
data class ShowGroupingState(
  val showId: IdTmdb,
  val status: Status,
  // The TMDB episode group the alternative numbers came from.
  // For [Status.NOT_CHECKED] it is only a hint that another device or a backup named, not yet verified here.
  val groupId: String,
  val checkedAt: Long,
) {
  enum class Status {
    NOT_CHECKED,
    STANDARD,
    ALT,
    FAILED,
  }

  val usesAlternative get() = status == Status.ALT
}

/**
 * An alternative grouping as TMDB describes it, reduced to what is stored.
 *
 * Episodes are identified by their TMDB id, the only identity that survives a different numbering.
 */
data class EpisodeGrouping(
  val groupId: String,
  val seasons: List<Season>,
) {
  data class Season(
    val number: Int,
    val title: String,
    val episodes: List<Episode>,
  )

  data class Episode(
    val episodeTmdbId: Long,
    val number: Int,
  )
}
