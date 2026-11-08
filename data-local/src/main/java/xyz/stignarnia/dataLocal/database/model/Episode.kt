package xyz.stignarnia.dataLocal.database.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.ForeignKey.Companion.CASCADE
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverters
import xyz.stignarnia.dataLocal.database.converters.DateConverter
import java.time.ZonedDateTime

@Entity(
  tableName = "episodes",
  foreignKeys = [
    ForeignKey(
      entity = Season::class,
      parentColumns = arrayOf("id_tmdb"),
      childColumns = arrayOf("id_season"),
      onDelete = CASCADE,
    ),
  ],
  indices = [
    Index("id_season"),
    Index("id_show_tmdb"),
    Index("id_show_tmdb", "alt_season_number", "alt_episode_number"),
  ],
)
@TypeConverters(DateConverter::class)
data class Episode(
  @PrimaryKey @ColumnInfo(name = "id_tmdb") val idTmdb: Long,
  @ColumnInfo(name = "id_season") val idSeason: Long,
  @ColumnInfo(name = "id_show_tmdb") val idShowTmdb: Long,
  @ColumnInfo(name = "id_show_tvdb") val idShowTvdb: Long,
  @ColumnInfo(name = "id_show_imdb") val idShowImdb: String,
  @ColumnInfo(name = "season_number") val seasonNumber: Int,
  @ColumnInfo(name = "episode_number") val episodeNumber: Int,
  @ColumnInfo(name = "episode_number_abs") val episodeNumberAbs: Int?,
  @ColumnInfo(name = "episode_overview") val episodeOverview: String,
  @ColumnInfo(name = "episode_title") val title: String,
  @ColumnInfo(name = "first_aired") val firstAired: ZonedDateTime?,
  @ColumnInfo(name = "comments_count") val commentsCount: Int,
  @ColumnInfo(name = "rating") val rating: Float,
  @ColumnInfo(name = "runtime") val runtime: Int,
  @ColumnInfo(name = "votes_count") val votesCount: Int,
  @ColumnInfo(name = "is_watched") val isWatched: Boolean,
  @ColumnInfo(name = "last_exported_at") val lastExportedAt: ZonedDateTime?,
  @ColumnInfo(name = "last_watched_at") val lastWatchedAt: ZonedDateTime?,
  // Whether first_aired carries a real time of day from Trakt, rather than the bare date TMDB provides.
  @ColumnInfo(name = "has_air_time", defaultValue = "0") val hasAirTime: Boolean = false,
  // The season and episode number in the show's alternative grouping.
  // Null when the show has none, or when its chosen group does not list this episode.
  // season_number and episode_number stay the standard TMDB numbers either way, and are the only ones that sync and backups use.
  @ColumnInfo(name = "alt_season_number") val altSeasonNumber: Int? = null,
  @ColumnInfo(name = "alt_episode_number") val altEpisodeNumber: Int? = null,
)
