package xyz.stignarnia.uiBase.utilities.extensions

import xyz.stignarnia.common.extensions.toLocalZone
import xyz.stignarnia.uiModel.Episode
import java.time.format.DateTimeFormatter

/**
 * The air date of an episode as every screen prints it.
 *
 * An episode with a real air time is printed with [airTimeFormat], one that only has a date from TMDB with [dateFormat].
 * Returns null when the air date is unknown or there is no format to print it with.
 */
fun Episode.formatAirDate(
  dateFormat: DateTimeFormatter?,
  airTimeFormat: DateTimeFormatter?,
): String? {
  val local = firstAired?.toLocalZone() ?: return null
  val format = if (hasAirTime) airTimeFormat ?: dateFormat else dateFormat
  return format?.format(local)?.capitalizeWords()
}
