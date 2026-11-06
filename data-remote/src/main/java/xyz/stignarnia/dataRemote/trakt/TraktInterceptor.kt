package xyz.stignarnia.dataRemote.trakt

import okhttp3.Interceptor
import okhttp3.Response
import xyz.stignarnia.dataRemote.apikey.ApiKeyProvider

/**
 * Authenticates against Trakt with a client ID, which is all its public read endpoints need.
 */
class TraktInterceptor(
  private val apiKeyProvider: ApiKeyProvider,
) : Interceptor {
  override fun intercept(chain: Interceptor.Chain): Response {
    val request =
      chain
        .request()
        .newBuilder()
        .header("trakt-api-key", apiKeyProvider.getTraktApiKey())
        .header("trakt-api-version", "2")
        .header("Content-Type", "application/json")
        .build()

    return chain.proceed(request)
  }
}
