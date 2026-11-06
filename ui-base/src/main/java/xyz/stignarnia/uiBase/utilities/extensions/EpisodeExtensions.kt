package xyz.stignarnia.uiBase.utilities.extensions

import android.content.Context
import android.text.format.DateFormat
import xyz.stignarnia.common.extensions.toLocalZone
import xyz.stignarnia.uiModel.Episode
import java.time.format.DateTimeFormatter
import java.util.Date

/**
 * The air date in the user's date format, followed by the time of day when it is known.
 *
 * The time follows the device's 12 or 24 hour setting.
 * Returns null when the air date is unknown or there is no format to print it with.
 */
fun Episode.formatAirDate(
  context: Context,
  dateFormat: DateTimeFormatter?,
): String? {
  val local = firstAired?.toLocalZone() ?: return null
  val date = dateFormat?.format(local)?.capitalizeWords() ?: return null
  if (!hasAirTime) {
    return date
  }
  return "$date, ${DateFormat.getTimeFormat(context).format(Date.from(local.toInstant()))}"
}
