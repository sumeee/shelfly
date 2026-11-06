package xyz.stignarnia.repository.trakt

import xyz.stignarnia.dataLocal.database.model.Episode
import xyz.stignarnia.dataRemote.trakt.model.TraktEpisode
import xyz.stignarnia.dataRemote.trakt.model.TraktSeason
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeParseException

/**
 * Lays the air times Trakt knows over the episodes stored locally.
 */
object TraktAirTimes {
  /**
   * Returns the local episodes whose air time has to be written, already updated.
   *
   * An episode is matched by its TMDB id, which is exact, and only then by its season and episode number.
   * The number match is used only when Trakt has no TMDB id for that episode, because otherwise the two catalogs order the show differently and the number points at another episode.
   * Trakt reports midnight UTC for an air date it has no time for, so that is treated as no time at all.
   */
  fun merge(
    local: List<Episode>,
    seasons: List<TraktSeason>,
  ): List<Episode> {
    val remote = seasons.flatMap { it.episodes.orEmpty() }
    val byTmdbId = remote.filter { it.ids?.tmdb != null }.associateBy { it.ids?.tmdb }
    val byPosition = remote.filter { it.season != null && it.number != null }.associateBy { it.season to it.number }

    return local.mapNotNull { episode ->
      val match =
        byTmdbId[episode.idTmdb]
          ?: byPosition[episode.seasonNumber to episode.episodeNumber]?.takeIf { it.ids?.tmdb == null }
      val airTime = match?.firstAired() ?: return@mapNotNull null

      when {
        episode.hasAirTime && episode.firstAired?.toInstant() == airTime -> null
        else -> episode.copy(firstAired = airTime.atZone(ZoneOffset.UTC), hasAirTime = true)
      }
    }
  }

  private fun TraktEpisode.firstAired(): Instant? {
    val instant =
      try {
        Instant.parse(first_aired ?: return null)
      } catch (_: DateTimeParseException) {
        return null
      }
    return instant.takeUnless { it.atZone(ZoneOffset.UTC).toLocalTime() == LocalTime.MIDNIGHT }
  }
}
