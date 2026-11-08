package xyz.stignarnia.uiModel

import android.os.Parcelable
import kotlinx.parcelize.Parcelize
import xyz.stignarnia.common.extensions.nowUtc
import java.time.ZonedDateTime

@Parcelize
data class Episode(
  val season: Int,
  val number: Int,
  val title: String,
  val ids: Ids,
  val overview: String,
  val rating: Float,
  val votes: Int,
  val commentCount: Int,
  val firstAired: ZonedDateTime?,
  val runtime: Int,
  val numberAbs: Int?,
  val lastWatchedAt: ZonedDateTime?,
  // Whether firstAired carries a real time of day, rather than just the air date.
  val hasAirTime: Boolean = false,
  // The TMDB id of the standard season this episode belongs to, whatever numbering is on screen.
  val seasonId: IdTmdb = IdTmdb(),
  // The numbers in the show's alternative grouping, or null when it has none or its chosen group does not list this episode.
  // season and number above are always the standard TMDB numbers.
  val altSeason: Int? = null,
  val altNumber: Int? = null,
) : Parcelable {
  companion object {
    val EMPTY = Episode(-1, -1, "", Ids.EMPTY, "", -1F, -1, -1, null, -1, -1, null)
  }

  // The season and number the show is read under, which are the alternative ones when its grouping lists this episode.
  val displaySeason get() = altSeason ?: season
  val displayNumber get() = altNumber ?: number

  fun hasAired(season: Season): Boolean {
    val nowUtc = nowUtc()
    return when (firstAired) {
      null -> {
        season.episodes.any {
          it.displayNumber > displayNumber && (it.firstAired != null && nowUtc.isAfter(it.firstAired))
        }
      }

      else -> {
        nowUtc.isAfter(firstAired)
      }
    }
  }
}
