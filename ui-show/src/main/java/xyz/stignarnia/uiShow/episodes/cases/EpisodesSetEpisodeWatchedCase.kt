package xyz.stignarnia.uiShow.episodes.cases

import dagger.hilt.android.scopes.ViewModelScoped
import xyz.stignarnia.repository.EpisodesManager
import xyz.stignarnia.repository.settings.SettingsRepository
import xyz.stignarnia.repository.shows.ShowsRepository
import xyz.stignarnia.uiModel.EpisodeBundle
import xyz.stignarnia.uiModel.Season
import xyz.stignarnia.uiShow.sections.seasons.helpers.SeasonsCache
import java.time.ZonedDateTime
import javax.inject.Inject

@ViewModelScoped
class EpisodesSetEpisodeWatchedCase
  @Inject
  constructor(
    private val showsRepository: ShowsRepository,
    private val episodesManager: EpisodesManager,
    private val seasonsCache: SeasonsCache,
    private val settingsRepository: SettingsRepository,
  ) {
    suspend fun setEpisodeWatched(
      episodeBundle: EpisodeBundle,
      isChecked: Boolean,
      customDate: ZonedDateTime?,
    ): Result {
      val (episode, _, show) = episodeBundle

      val isMyShows = showsRepository.myShows.exists(show.ids.tmdb)
      val isWatchlist = showsRepository.watchlistShows.exists(show.ids.tmdb)
      val isHidden = showsRepository.hiddenShows.exists(show.ids.tmdb)
      val isCollection = isMyShows || isWatchlist || isHidden

      when {
        isChecked -> {
          episodesManager.setEpisodeWatched(episodeBundle, customDate)
          // Watching an episode means the ones before it were watched too, which is what catching up after adding a show or a binge looks like.
          val seasons = seasonsCache.loadSeasons(show.ids.tmdb)?.map { it.season }.orEmpty()
          episodesManager.setEpisodesWatched(findEarlierEpisodes(episodeBundle, seasons), customDate)
          if (isMyShows) {
          }
          return Result.SUCCESS
        }

        else -> {
          episodesManager.setEpisodeUnwatched(episodeBundle)

          return Result.SUCCESS
        }
      }
    }

    enum class Result {
      SUCCESS,
    }
  }

/**
 * The aired episodes that come before the one in [episodeBundle], in the numbering the show is displayed in.
 * Specials are left out on both sides: season 0 is not necessarily a prequel to season 1, and marking a special says nothing about the main seasons.
 */
internal fun findEarlierEpisodes(
  episodeBundle: EpisodeBundle,
  seasons: List<Season>,
): List<EpisodeBundle> {
  val (episode, season, show) = episodeBundle
  if (season.isSpecial()) return emptyList()
  return seasons
    .filter { !it.isSpecial() && it.number <= season.number }
    .flatMap { earlierSeason ->
      earlierSeason.episodes
        .filter { earlierSeason.number < season.number || it.displayNumber < episode.displayNumber }
        .filter { it.hasAired(earlierSeason) }
        .map { EpisodeBundle(it, earlierSeason, show) }
    }
}
