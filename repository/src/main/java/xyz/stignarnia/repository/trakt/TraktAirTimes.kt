package xyz.stignarnia.repository.trakt

import xyz.stignarnia.dataLocal.database.model.Episode
import xyz.stignarnia.dataRemote.trakt.model.TraktEpisode
import xyz.stignarnia.dataRemote.trakt.model.TraktSeason
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeParseException
import xyz.stignarnia.uiModel.Episode as EpisodeUi
import xyz.stignarnia.uiModel.Season as SeasonUi

/**
 * Lays the air times Trakt knows over episodes.
 *
 * An episode is matched by its TMDB id, which is exact, and only then by its season and episode number.
 * The number match is used only when Trakt has no TMDB id for that episode, because otherwise the two catalogs order the show differently and the number points at another episode.
 * Trakt reports midnight UTC for an air date it has no time for, so that is treated as no time at all.
 */
class TraktAirTimes(
  seasons: List<TraktSeason>,
) {
  private val byTmdbId: Map<Long?, TraktEpisode>
  private val byPosition: Map<Pair<Int?, Int?>, TraktEpisode>

  init {
    val remote = seasons.flatMap { it.episodes.orEmpty() }
    byTmdbId = remote.filter { it.ids?.tmdb != null }.associateBy { it.ids?.tmdb }
    byPosition = remote.filter { it.season != null && it.number != null }.associateBy { it.season to it.number }
  }

  fun find(
    tmdbId: Long,
    season: Int,
    number: Int,
  ): Instant? {
    val match = byTmdbId[tmdbId] ?: byPosition[season to number]?.takeIf { it.ids?.tmdb == null }
    return match?.firstAired()
  }

  /**
   * Returns the stored episodes whose air time has to be written, already updated.
   */
  fun merge(local: List<Episode>): List<Episode> =
    local.mapNotNull { episode ->
      val airTime = find(episode.idTmdb, episode.seasonNumber, episode.episodeNumber) ?: return@mapNotNull null

      when {
        episode.hasAirTime && episode.firstAired?.toInstant() == airTime -> null
        else -> episode.copy(firstAired = airTime.atZone(ZoneOffset.UTC), hasAirTime = true)
      }
    }

  /**
   * Returns the seasons with the air time of every episode Trakt knows one for.
   */
  fun apply(seasons: List<SeasonUi>): List<SeasonUi> =
    seasons.map { season -> season.copy(episodes = season.episodes.map { apply(it) }) }

  fun apply(episode: EpisodeUi): EpisodeUi {
    val airTime = find(episode.ids.tmdb.id, episode.season, episode.number) ?: return episode
    return episode.copy(firstAired = airTime.atZone(ZoneOffset.UTC), hasAirTime = true)
  }

  companion object {
    fun merge(
      local: List<Episode>,
      seasons: List<TraktSeason>,
    ): List<Episode> = TraktAirTimes(seasons).merge(local)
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
