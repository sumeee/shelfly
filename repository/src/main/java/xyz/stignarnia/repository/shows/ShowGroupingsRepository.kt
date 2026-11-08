package xyz.stignarnia.repository.shows

import xyz.stignarnia.common.extensions.nowUtcMillis
import xyz.stignarnia.dataLocal.LocalDataSource
import xyz.stignarnia.dataLocal.database.model.EpisodeAltNumbers
import xyz.stignarnia.dataLocal.database.model.GroupingSeason
import xyz.stignarnia.dataLocal.database.model.ShowGrouping
import xyz.stignarnia.dataLocal.utilities.TransactionsProvider
import xyz.stignarnia.uiModel.EpisodeGrouping
import xyz.stignarnia.uiModel.IdTmdb
import xyz.stignarnia.uiModel.ShowGroupingState
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stores which numbering each show is read in.
 *
 * It only stores: where a grouping comes from, and which of a show's groups to use, is decided elsewhere.
 * Every write that changes the numbers is one transaction, so a reader sees the numbers and the status agree.
 */
@Singleton
class ShowGroupingsRepository
  @Inject
  constructor(
    private val localSource: LocalDataSource,
    private val transactions: TransactionsProvider,
  ) {
    /**
     * Null when the show has never been looked at.
     */
    suspend fun load(showId: IdTmdb): ShowGroupingState? = localSource.showGroupings.getByShow(showId.id)?.toState()

    suspend fun loadSeasonTitles(showId: IdTmdb): Map<Int, String> =
      localSource.showGroupings.getSeasons(showId.id).associate { it.altSeasonNumber to it.title }

    /**
     * Whether the show reads in its alternative numbering but has a different number of episodes than when the grouping was read, which is what TMDB adding an episode looks like.
     * Such an episode is left out of progress until the grouping is read again.
     *
     * The count is compared rather than the episodes without alternative numbers, because a group does not have to list every episode.
     */
    suspend fun hasEpisodesToRegroup(showId: IdTmdb): Boolean {
      val stored = localSource.showGroupings.getByShow(showId.id) ?: return false
      return stored.status == ShowGrouping.STATUS_ALT && stored.episodesCount != localSource.episodes.countForShow(showId.id)
    }

    /**
     * Makes [grouping] the numbering the show is read in.
     *
     * Numbers from an earlier grouping are cleared first, so an episode the new group does not list ends up with none rather than with a stale one.
     * An episode of the grouping that is not stored is ignored: its numbers arrive with the episode.
     */
    suspend fun saveAlternative(
      showId: IdTmdb,
      grouping: EpisodeGrouping,
    ) {
      val numbers =
        grouping.seasons.flatMap { season ->
          season.episodes.map { EpisodeAltNumbers(it.episodeTmdbId, season.number, it.number) }
        }
      val titles = grouping.seasons.map { GroupingSeason(showId.id, it.number, it.title) }

      transactions.withTransaction {
        localSource.episodes.clearAltNumbers(showId.id)
        localSource.episodes.updateAltNumbers(numbers)
        localSource.showGroupings.replaceSeasons(showId.id, titles)
        localSource.showGroupings.upsert(
          ShowGrouping(
            idTmdb = showId.id,
            status = ShowGrouping.STATUS_ALT,
            selectedGroupId = grouping.groupId,
            checkedAt = nowUtcMillis(),
            episodesCount = localSource.episodes.countForShow(showId.id),
          ),
        )
      }
    }

    /**
     * Records that the show has no grouping to use and goes back to the standard numbering.
     */
    suspend fun saveStandard(showId: IdTmdb) {
      transactions.withTransaction {
        localSource.episodes.clearAltNumbers(showId.id)
        localSource.showGroupings.replaceSeasons(showId.id, emptyList())
        localSource.showGroupings.upsert(
          ShowGrouping(showId.id, ShowGrouping.STATUS_STANDARD, "", nowUtcMillis()),
        )
      }
    }

    /**
     * Remembers the group a backup or another device named, until this device has looked for itself.
     *
     * It is only a hint: the show keeps reading in its standard numbering and counts as not yet checked.
     * Anything this device already knows about the show wins, so a hint can never replace a result.
     */
    suspend fun seedHint(
      showId: IdTmdb,
      groupId: String,
    ) {
      if (groupId.isBlank()) {
        return
      }
      transactions.withTransaction {
        if (localSource.showGroupings.getByShow(showId.id) == null) {
          localSource.showGroupings.upsert(ShowGrouping(showId.id, ShowGrouping.STATUS_NOT_CHECKED, groupId, 0))
        }
      }
    }

    /**
     * Records that looking for a grouping failed, so it can be tried again.
     * An earlier definitive answer is kept: one failed attempt is no reason to drop a numbering the show was already read in.
     */
    suspend fun saveFailed(showId: IdTmdb) {
      transactions.withTransaction {
        val existing = localSource.showGroupings.getByShow(showId.id)
        if (existing == null || existing.status == ShowGrouping.STATUS_FAILED || existing.status == ShowGrouping.STATUS_NOT_CHECKED) {
          localSource.showGroupings.upsert(
            ShowGrouping(showId.id, ShowGrouping.STATUS_FAILED, existing?.selectedGroupId.orEmpty(), nowUtcMillis()),
          )
        }
      }
    }

    private fun ShowGrouping.toState() =
      ShowGroupingState(
        showId = IdTmdb(idTmdb),
        status = ShowGroupingState.Status.valueOf(status),
        groupId = selectedGroupId,
        checkedAt = checkedAt,
      )
  }
