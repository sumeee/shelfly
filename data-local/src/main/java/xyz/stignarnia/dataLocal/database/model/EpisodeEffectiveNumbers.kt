package xyz.stignarnia.dataLocal.database.model

/**
 * The season and episode number a stored episode is read under.
 *
 * Alternative numbers are only stored while the show reads in them, so this is the standard number for every other show.
 * An episode its show's chosen group does not list has neither, which a caller that knows the show is on the alternative numbering must account for.
 */
val Episode.effectiveSeasonNumber get() = altSeasonNumber ?: seasonNumber

val Episode.effectiveEpisodeNumber get() = altEpisodeNumber ?: episodeNumber
