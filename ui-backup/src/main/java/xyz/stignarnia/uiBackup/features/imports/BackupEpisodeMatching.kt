package xyz.stignarnia.uiBackup.features.imports

import xyz.stignarnia.uiBackup.model.BackupEpisode

/**
 * Pairs watched episodes from a backup with the episodes TMDB currently lists for a show.
 *
 * The TMDB episode id is the identity, because the standard numbers are TMDB's to change.
 * A file written before alternative groupings has no id, so those fall back to the numbers.
 *
 * The numbers are also the fallback for an entry whose episode TMDB has since replaced under a new id.
 * They are only used for an entry no remote episode claims by id: otherwise an episode that took over the numbers of another one would inherit its watched mark.
 */
internal class BackupEpisodeIndex(
  entries: List<BackupEpisode>,
  remoteIds: Set<Long>,
) {
  private val byId = entries.filter { it.episodeTmdbId != null }.associateBy { it.episodeTmdbId }
  private val byPosition =
    entries
      .filter { it.episodeTmdbId == null || it.episodeTmdbId !in remoteIds }
      .associateBy { it.seasonNumber to it.episodeNumber }

  fun find(
    tmdbId: Long?,
    season: Int?,
    number: Int?,
  ): BackupEpisode? = byId[tmdbId] ?: byPosition[season to number]
}

/**
 * The stored episode an imported one stands for, by id first and by numbers otherwise.
 */
internal fun <T> BackupEpisode.findIn(
  candidates: Iterable<T>,
  tmdbId: (T) -> Long,
  season: (T) -> Int,
  number: (T) -> Int,
): T? {
  if (episodeTmdbId != null) {
    candidates.firstOrNull { tmdbId(it) == episodeTmdbId }?.let { return it }
  }
  return candidates.firstOrNull { season(it) == seasonNumber && number(it) == episodeNumber }
}
