package xyz.stignarnia.uiShow.episodes.cases

import dagger.hilt.android.scopes.ViewModelScoped
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import xyz.stignarnia.common.dispatchers.CoroutineDispatchers
import xyz.stignarnia.repository.EpisodesManager
import xyz.stignarnia.uiModel.Show
import xyz.stignarnia.uiShow.episodes.recycler.EpisodeListItem
import xyz.stignarnia.uiShow.sections.seasons.recycler.SeasonListItem
import javax.inject.Inject

@ViewModelScoped
class EpisodesMarkWatchedCase
  @Inject
  constructor(
    private val dispatchers: CoroutineDispatchers,
    private val episodesManager: EpisodesManager,
  ) {
    suspend fun markWatchedEpisodes(
      show: Show,
      season: SeasonListItem,
    ): SeasonListItem =
      withContext(dispatchers.IO) {
        val (watchedSeasonsIds, watchedEpisodesIds) =
          awaitAll(
            async { episodesManager.getWatchedSeasonsIds(show) },
            async { episodesManager.getWatchedEpisodesIds(show) },
          )

        val episodes =
          season.episodes.map { episodeItem ->
            val isEpisodeWatched = watchedEpisodesIds.any { id -> id == episodeItem.id }
            episodeItem.copy(season = season.season, isWatched = isEpisodeWatched)
          }

        season.copy(episodes = episodes, isWatched = isSeasonWatched(season, episodes, watchedSeasonsIds))
      }

    suspend fun markWatchedEpisodes(
      show: Show,
      seasonsList: List<SeasonListItem>?,
    ): List<SeasonListItem> =
      withContext(dispatchers.IO) {
        val items = mutableListOf<SeasonListItem>()

        val (watchedSeasonsIds, watchedEpisodesIds) =
          awaitAll(
            async { episodesManager.getWatchedSeasonsIds(show) },
            async { episodesManager.getWatchedEpisodesIds(show) },
          )

        seasonsList?.forEach { item ->
          val episodes =
            item.episodes.map { episodeItem ->
              val isEpisodeWatched = watchedEpisodesIds.any { id -> id == episodeItem.id }
              episodeItem.copy(season = item.season, isWatched = isEpisodeWatched)
            }
          val updated = item.copy(episodes = episodes, isWatched = isSeasonWatched(item, episodes, watchedSeasonsIds))
          items.add(updated)
        }

        items
      }

    /**
     * A season of the alternative grouping is not stored, so it counts as watched when all of its episodes are.
     */
    private fun isSeasonWatched(
      item: SeasonListItem,
      episodes: List<EpisodeListItem>,
      watchedSeasonsIds: List<Long>,
    ) = when {
      item.id < 0 -> episodes.isNotEmpty() && episodes.all { it.isWatched }
      else -> watchedSeasonsIds.any { id -> id == item.id }
    }
  }
