package xyz.stignarnia.dataRemote

import xyz.stignarnia.dataRemote.omdb.OmdbRemoteDataSource
import xyz.stignarnia.dataRemote.tmdb.TmdbRemoteDataSource
import xyz.stignarnia.dataRemote.trakt.TraktRemoteDataSource
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Provides external data sources access points.
 */
interface RemoteDataSource {
  val tmdb: TmdbRemoteDataSource
  val omdb: OmdbRemoteDataSource
  val trakt: TraktRemoteDataSource
}

@Singleton
internal class MainRemoteDataSource
  @Inject
  constructor(
    override val tmdb: TmdbRemoteDataSource,
    override val omdb: OmdbRemoteDataSource,
    override val trakt: TraktRemoteDataSource,
  ) : RemoteDataSource
