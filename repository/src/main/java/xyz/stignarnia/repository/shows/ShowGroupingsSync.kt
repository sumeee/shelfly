package xyz.stignarnia.repository.shows

import kotlinx.coroutines.CancellationException
import timber.log.Timber
import xyz.stignarnia.common.ConfigVariant.SHOW_SYNC_COOLDOWN
import xyz.stignarnia.common.extensions.nowUtcMillis
import xyz.stignarnia.dataLocal.LocalDataSource
import xyz.stignarnia.dataRemote.RemoteDataSource
import xyz.stignarnia.dataRemote.catalog.model.EpisodeGroup
import xyz.stignarnia.dataRemote.catalog.model.EpisodeGroupSummary
import xyz.stignarnia.uiModel.EpisodeGrouping
import xyz.stignarnia.uiModel.IdTmdb
import xyz.stignarnia.uiModel.ShowGroupingState
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads a show's alternative season grouping from TMDB and stores it next to the standard seasons.
 *
 * It only ever adds to episodes that are already stored.
 * The standard seasons are what create the rows, so this has to run after they were stored, and does nothing for a show that has none.
 *
 * A failure is recorded and never thrown: the grouping is an extra, and the standard seasons it follows must not fail because of it.
 */
@Singleton
class ShowGroupingsSync
  @Inject
  constructor(
    private val remoteSource: RemoteDataSource,
    private val localSource: LocalDataSource,
    private val groupings: ShowGroupingsRepository,
  ) {
    enum class Result {
      /** Nothing was due, or there is nothing to attach a grouping to. */
      SKIPPED,
      STANDARD,
      ALTERNATIVE,
      FAILED,
    }

    suspend fun refresh(
      showId: IdTmdb,
      now: Long = nowUtcMillis(),
    ): Result {
      if (localSource.episodes.getTotalCount(showId.id) == 0) {
        return Result.SKIPPED
      }
      if (!isDue(showId, now)) {
        return Result.SKIPPED
      }

      return try {
        fetchAndStore(showId)
      } catch (error: CancellationException) {
        throw error
      } catch (error: Throwable) {
        Timber.w(error, "Failed to read the episode groups of show ${showId.id}")
        groupings.saveFailed(showId)
        Result.FAILED
      }
    }

    private suspend fun fetchAndStore(showId: IdTmdb): Result {
      val chosen = EpisodeGroupSelection.select(remoteSource.tmdb.fetchEpisodeGroups(showId.id))
      if (chosen == null) {
        groupings.saveStandard(showId)
        return Result.STANDARD
      }

      val grouping = remoteSource.tmdb.fetchEpisodeGroup(chosen.id)?.toGrouping()
      if (grouping == null) {
        // The group was listed but came back with nothing usable, which is not an answer about the show.
        groupings.saveFailed(showId)
        return Result.FAILED
      }

      groupings.saveAlternative(showId, grouping)
      return Result.ALTERNATIVE
    }

    /**
     * Due when never looked at, when only a hint exists, once the cooldown has passed, or sooner when episodes were added since.
     * A grouping that failed waits out the same cooldown, so a broken response is not asked for again on every sync.
     */
    private suspend fun isDue(
      showId: IdTmdb,
      now: Long,
    ): Boolean {
      val state = groupings.load(showId) ?: return true
      return when {
        state.status == ShowGroupingState.Status.NOT_CHECKED -> true
        now - state.checkedAt >= SHOW_SYNC_COOLDOWN -> true
        else -> groupings.hasEpisodesToRegroup(showId)
      }
    }
  }

/**
 * Picks the one group a show is read in, the same way on every device.
 *
 * Only a group named "Seasons" qualifies, because that is the one TMDB contributors use for a show's real seasons.
 * Empty groups are common and are ignored, and of several that qualify the fullest wins, then the lowest id.
 */
internal object EpisodeGroupSelection {
  const val PREFERRED_NAME = "Seasons"

  fun select(groups: List<EpisodeGroupSummary>): EpisodeGroupSummary? =
    groups
      .filter { it.episodeCount > 0 && it.name.trim().equals(PREFERRED_NAME, ignoreCase = true) }
      .sortedWith(compareByDescending<EpisodeGroupSummary> { it.episodeCount }.thenBy { it.id })
      .firstOrNull()
}

/**
 * A group's order is the season number, so the group TMDB names "Specials" at order 0 is season 0.
 * An episode's order starts at 0 and its number at 1.
 *
 * An episode listed in two seasons keeps the first, and a season left empty by that is dropped.
 * A group with no episodes at all maps to null.
 */
internal fun EpisodeGroup.toGrouping(): EpisodeGrouping? {
  val seen = mutableSetOf<Long>()
  val mapped =
    seasons
      .sortedBy { it.order }
      .mapNotNull { season ->
        val episodes =
          season.episodes
            .sortedBy { it.order }
            .filter { seen.add(it.tmdbId) }
            .map { EpisodeGrouping.Episode(episodeTmdbId = it.tmdbId, number = it.order + 1) }
        if (episodes.isEmpty()) null else EpisodeGrouping.Season(number = season.order, title = season.name, episodes = episodes)
      }
  return if (mapped.isEmpty()) null else EpisodeGrouping(groupId = id, seasons = mapped)
}
