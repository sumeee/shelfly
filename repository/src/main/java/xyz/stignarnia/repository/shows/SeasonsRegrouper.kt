package xyz.stignarnia.repository.shows

import xyz.stignarnia.common.extensions.nowUtc
import xyz.stignarnia.uiModel.IdTmdb
import xyz.stignarnia.uiModel.Ids
import xyz.stignarnia.uiModel.Season
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Turns the standard seasons of a show into the seasons it is read in.
 *
 * A show that does not use an alternative grouping gets its seasons back untouched.
 */
@Singleton
class SeasonsRegrouper
  @Inject
  constructor(
    private val groupingsRepository: ShowGroupingsRepository,
  ) {
    suspend fun regroup(
      showId: IdTmdb,
      seasons: List<Season>,
    ): List<Season> {
      if (groupingsRepository.load(showId)?.usesAlternative != true) {
        return seasons
      }
      return regroup(seasons, groupingsRepository.loadSeasonTitles(showId))
    }

    companion object {
      /**
       * A season of the grouping has no TMDB id of its own, so it gets a negative one that is unique within the show.
       * Negative ids are how the rest of the app tells it apart from a stored season.
       */
      fun groupingSeasonId(number: Int) = IdTmdb(-1L - number)

      /**
       * Episodes the chosen group does not list have no alternative numbers and are left out.
       */
      fun regroup(
        seasons: List<Season>,
        titles: Map<Int, String>,
      ): List<Season> {
        val now = nowUtc()
        return seasons
          .flatMap { it.episodes }
          .filter { it.altSeason != null && it.altNumber != null }
          .groupBy { it.altSeason!! }
          .map { (number, episodes) ->
            val sorted = episodes.sortedBy { it.altNumber }
            Season.EMPTY.copy(
              ids = Ids.EMPTY.copy(tmdb = groupingSeasonId(number)),
              number = number,
              episodeCount = sorted.size,
              airedEpisodes = sorted.count { it.firstAired?.isBefore(now) == true },
              title = titles[number].orEmpty(),
              firstAired = sorted.mapNotNull { it.firstAired }.minOrNull(),
              rating = -1F,
              episodes = sorted,
            )
          }.sortedBy { it.number }
      }
    }
  }
