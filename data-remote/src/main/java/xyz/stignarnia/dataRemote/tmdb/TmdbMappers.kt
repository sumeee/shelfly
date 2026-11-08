package xyz.stignarnia.dataRemote.tmdb

import xyz.stignarnia.dataRemote.catalog.model.AirTime
import xyz.stignarnia.dataRemote.catalog.model.Episode
import xyz.stignarnia.dataRemote.catalog.model.EpisodeGroup
import xyz.stignarnia.dataRemote.catalog.model.EpisodeGroupEpisode
import xyz.stignarnia.dataRemote.catalog.model.EpisodeGroupSeason
import xyz.stignarnia.dataRemote.catalog.model.EpisodeGroupSummary
import xyz.stignarnia.dataRemote.catalog.model.Ids
import xyz.stignarnia.dataRemote.catalog.model.Movie
import xyz.stignarnia.dataRemote.catalog.model.Season
import xyz.stignarnia.dataRemote.catalog.model.Show
import xyz.stignarnia.dataRemote.tmdb.model.TmdbEpisode
import xyz.stignarnia.dataRemote.tmdb.model.TmdbEpisodeGroup
import xyz.stignarnia.dataRemote.tmdb.model.TmdbEpisodeGroupSummary
import xyz.stignarnia.dataRemote.tmdb.model.TmdbMovie
import xyz.stignarnia.dataRemote.tmdb.model.TmdbSearchItem
import xyz.stignarnia.dataRemote.tmdb.model.TmdbSeason
import xyz.stignarnia.dataRemote.tmdb.model.TmdbShow
import xyz.stignarnia.dataRemote.tmdb.model.TmdbVideos

/**
 * Maps TMDB responses onto the shared catalog DTOs the repository layer consumes.
 */

private const val CERTIFICATION_COUNTRY = "US"
private const val VIDEO_SITE_YOUTUBE = "YouTube"
private const val VIDEO_TYPE_TRAILER = "Trailer"

internal fun TmdbShow.toShow(): Show =
  Show(
    ids = toIds(),
    title = name,
    year = first_air_date.toYear(),
    overview = overview,
    first_aired = first_air_date.toIsoInstant(),
    runtime = episode_run_time?.firstOrNull(),
    // TMDB exposes no airtime of day or timezone, only the air date.
    // Episode notifications therefore fire on the date rather than at the exact time.
    airs = AirTime(day = null, time = null, timezone = null),
    certification =
      content_ratings
        ?.results
        ?.firstOrNull { it.iso_3166_1 == CERTIFICATION_COUNTRY }
        ?.rating,
    network = networks?.firstOrNull()?.name,
    network_logo_path = networks?.firstOrNull()?.logo_path,
    country = origin_country?.firstOrNull()?.lowercase(),
    trailer = videos.toTrailerUrl(),
    homepage = homepage,
    status = status?.lowercase(),
    rating = vote_average,
    votes = vote_count,
    comment_count = null,
    genres =
      genres?.mapNotNull { it.name?.lowercase() }
        ?: TmdbGenres.showSlugs(genre_ids.orEmpty()),
    aired_episodes = number_of_episodes,
  )

internal fun TmdbShow.toIds(): Ids =
  Ids(
    slug = null,
    tvdb = external_ids?.tvdb_id,
    imdb = external_ids?.imdb_id,
    tmdb = id,
    tvrage = null,
  )

internal fun TmdbMovie.toMovie(): Movie =
  Movie(
    ids =
      Ids(
        slug = null,
        tvdb = null,
        imdb = external_ids?.imdb_id,
        tmdb = id,
        tvrage = null,
      ),
    title = title,
    year = release_date.toYear(),
    overview = overview,
    released = release_date.toReleaseDate(),
    runtime = runtime,
    country = production_countries?.firstOrNull()?.iso_3166_1?.lowercase(),
    trailer = videos.toTrailerUrl(),
    homepage = homepage,
    status = status?.lowercase(),
    rating = vote_average,
    votes = vote_count,
    comment_count = null,
    genres =
      genres?.mapNotNull { it.name?.lowercase() }
        ?: TmdbGenres.movieSlugs(genre_ids.orEmpty()),
    language = original_language,
  )

/**
 * An entry missing what identifies it is dropped rather than guessed at.
 */
internal fun TmdbEpisodeGroupSummary.toEpisodeGroupSummary(): EpisodeGroupSummary? {
  val id = id ?: return null
  return EpisodeGroupSummary(id = id, name = name.orEmpty(), type = type, episodeCount = episode_count ?: 0)
}

internal fun TmdbEpisodeGroup.toEpisodeGroup(): EpisodeGroup? {
  val id = id ?: return null
  val seasons =
    groups.orEmpty().mapNotNull { group ->
      val order = group.order ?: return@mapNotNull null
      EpisodeGroupSeason(
        order = order,
        name = group.name.orEmpty(),
        episodes =
          group.episodes.orEmpty().mapNotNull { episode ->
            EpisodeGroupEpisode(tmdbId = episode.id ?: return@mapNotNull null, order = episode.order ?: return@mapNotNull null)
          },
      )
    }
  return EpisodeGroup(id = id, name = name.orEmpty(), seasons = seasons)
}

internal fun TmdbSeason.toSeason(): Season =
  Season(
    ids =
      Ids(
        slug = null,
        tvdb = null,
        imdb = null,
        tmdb = id,
        tvrage = null,
      ),
    number = season_number,
    episode_count = episode_count ?: episodes?.size,
    aired_episodes = episodes?.count { it.air_date.isAired() },
    title = name,
    first_aired = air_date.toIsoInstant(),
    overview = overview,
    rating = vote_average,
    episodes = episodes?.map { it.toEpisode() },
  )

internal fun TmdbEpisode.toEpisode(): Episode =
  Episode(
    season = season_number,
    number = episode_number,
    title = name,
    ids =
      Ids(
        slug = null,
        tvdb = null,
        imdb = null,
        tmdb = id,
        tvrage = null,
      ),
    overview = overview,
    rating = vote_average,
    votes = vote_count,
    comment_count = null,
    first_aired = air_date.toIsoInstant(),
    runtime = runtime,
    number_abs = null,
    last_watched_at = null,
  )

internal fun TmdbSearchItem.toShow(): Show =
  Show(
    ids = Ids(slug = null, tvdb = null, imdb = null, tmdb = id, tvrage = null),
    title = name,
    year = first_air_date.toYear(),
    overview = overview,
    first_aired = first_air_date.toIsoInstant(),
    runtime = null,
    airs = AirTime(day = null, time = null, timezone = null),
    certification = null,
    network = null,
    country = origin_country?.firstOrNull()?.lowercase(),
    trailer = null,
    homepage = null,
    status = null,
    rating = vote_average,
    votes = vote_count,
    comment_count = null,
    genres = TmdbGenres.showSlugs(genre_ids.orEmpty()),
    aired_episodes = null,
  )

internal fun TmdbSearchItem.toMovie(): Movie =
  Movie(
    ids = Ids(slug = null, tvdb = null, imdb = null, tmdb = id, tvrage = null),
    title = title,
    year = release_date.toYear(),
    overview = overview,
    released = release_date.toReleaseDate(),
    runtime = null,
    country = null,
    trailer = null,
    homepage = null,
    status = null,
    rating = vote_average,
    votes = vote_count,
    comment_count = null,
    genres = TmdbGenres.movieSlugs(genre_ids.orEmpty()),
    language = null,
  )

private fun TmdbVideos?.toTrailerUrl(): String? =
  this
    ?.results
    ?.firstOrNull { it.site == VIDEO_SITE_YOUTUBE && it.type == VIDEO_TYPE_TRAILER }
    ?.key
    ?.let { "https://youtube.com/watch?v=$it" }

private fun String?.toYear(): Int? = this?.take(4)?.toIntOrNull()

private fun String?.isAired(): Boolean = !this.isNullOrBlank()

/**
 * TMDB returns plain dates ("2011-04-17") rather than full instants, and ZonedDateTime.parse rejects those, so dates are widened to midnight UTC.
 */
private fun String?.toIsoInstant(): String? {
  if (this.isNullOrBlank()) {
    return null
  }
  return if (length == "yyyy-MM-dd".length) "${this}T00:00:00.000Z" else this
}

/**
 * A movie's release date stays a plain yyyy-MM-dd.
 * Unlike a show's first_aired, which is carried around as an ISO instant, every consumer of [Movie.released] parses it with LocalDate, so widening it to an instant makes the parse throw.
 */
private fun String?.toReleaseDate(): String? = if (this.isNullOrBlank()) null else this
