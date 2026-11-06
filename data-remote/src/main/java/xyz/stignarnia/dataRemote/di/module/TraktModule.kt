package xyz.stignarnia.dataRemote.di.module

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import xyz.stignarnia.dataRemote.apikey.ApiKeyProvider
import xyz.stignarnia.dataRemote.trakt.TraktInterceptor
import xyz.stignarnia.dataRemote.trakt.TraktRemoteDataSource
import xyz.stignarnia.dataRemote.trakt.api.TraktApi
import xyz.stignarnia.dataRemote.trakt.api.TraktService
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object TraktModule {
  @Provides
  @Singleton
  fun providesTraktApi(
    @Named("retrofitTrakt") retrofit: Retrofit,
  ): TraktRemoteDataSource = TraktApi(retrofit.create(TraktService::class.java))

  @Provides
  @Singleton
  fun providesTraktInterceptor(apiKeyProvider: ApiKeyProvider) = TraktInterceptor(apiKeyProvider)
}
