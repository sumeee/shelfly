package xyz.stignarnia.repository

import xyz.stignarnia.uiModel.Episode
import xyz.stignarnia.dataLocal.database.model.Episode as EpisodeDb

/**
 * Pairs the episodes TMDB just returned with the rows the database already holds, so a rebuild can keep what only this device knows.
 *
 * The TMDB episode id is the identity.
 * A season and episode number is a fallback for an episode whose id changed, and is only used for a local row that no remote episode claims by id - otherwise two remote episodes could inherit one watched state.
 */
internal class LocalEpisodeMatcher(
  local: List<EpisodeDb>,
  remoteIds: Set<Long>,
) {
  private val byId = local.associateBy { it.idTmdb }
  private val byPosition =
    local
      .filter { it.idTmdb !in remoteIds }
      .associateBy { it.seasonNumber to it.episodeNumber }

  fun find(remote: Episode): EpisodeDb? = byId[remote.ids.tmdb.id] ?: byPosition[remote.season to remote.number]
}

/**
 * Returns this freshly built episode with every column the database owns taken from [local].
 *
 * A rebuild from TMDB replaces the whole row, so a column that TMDB does not provide is lost unless it is copied here.
 * Every such column belongs in this function, and `LocalEpisodeStateTest` fails when a column is added to the entity without being decided on.
 *
 * An air time is the one conditional case: Trakt supplies it on its own schedule, so it survives only while TMDB offers no time of day of its own.
 */
internal fun EpisodeDb.carryingOverLocalState(local: EpisodeDb?): EpisodeDb {
  if (local == null) {
    return this
  }
  val keepsAirTime = local.hasAirTime && !hasAirTime
  return copy(
    isWatched = local.isWatched,
    lastExportedAt = local.lastExportedAt,
    lastWatchedAt = local.lastWatchedAt,
    firstAired = if (keepsAirTime) local.firstAired else firstAired,
    hasAirTime = hasAirTime || keepsAirTime,
  )
}
