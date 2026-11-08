package xyz.stignarnia.uiShow.sections.seasons.helpers

import android.content.Context
import xyz.stignarnia.uiModel.Season
import xyz.stignarnia.uiShow.R
import java.util.Locale

/**
 * The name a season is listed under.
 * A season of the alternative grouping keeps the name its group gave it, the specials aside.
 */
fun Season.displayTitle(context: Context): String =
  when {
    isSpecial() -> context.getString(R.string.textSpecials)
    ids.tmdb.id < 0 && title.isNotBlank() -> title
    else -> String.format(Locale.ENGLISH, context.getString(R.string.textSeason), number)
  }
