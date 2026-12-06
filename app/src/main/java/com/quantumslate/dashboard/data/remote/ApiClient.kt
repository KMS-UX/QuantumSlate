package com.quantumslate.dashboard.data.remote

import com.quantumslate.dashboard.BuildConfig
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object ApiClient {

    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14) QuantumSlate/1.0 (+dashboard feed reader)"

    private var flightRetrofit: Retrofit? = null
    private var rssRetrofit: Retrofit? = null

    private fun createOkHttpClient(): OkHttpClient {
        val logging = RedactingLogInterceptor(enabled = BuildConfig.DEBUG)
        return OkHttpClient.Builder()
            .addInterceptor(LocalCleartextGuard())
            .addInterceptor(logging)
            // Many feed hosts (rss.app, Cloudflare-fronted sites, several news outlets)
            // reject requests with OkHttp's default User-Agent, or with none at all, and
            // return 403. A conventional UA is required in practice, not optional.
            .addInterceptor { chain ->
                chain.proceed(
                    chain.request().newBuilder()
                        .header("User-Agent", USER_AGENT)
                        .header("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml, */*")
                        .build()
                )
            }
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    fun getFlightApiService(baseUrl: String): FlightApiService {
        if (flightRetrofit == null || flightRetrofit?.baseUrl()?.toString() != baseUrl) {
            flightRetrofit = Retrofit.Builder()
                .baseUrl(baseUrl)
                .client(createOkHttpClient())
                .addConverterFactory(GsonConverterFactory.create())
                .build()
        }
        return flightRetrofit!!.create(FlightApiService::class.java)
    }

    // getSpotifyApiService() was removed 2026-09-13 with the Spotify widget: Spotify no longer
    // accepts app-scheme redirects, so its sign-in could not complete. Now Playing reads the
    // device's media sessions instead (data/media).

    // getRssApiService() was removed 2026-09-13: it used each feed URL as a Retrofit base
    // address, which Retrofit rejects unless it ends in "/". Feeds go through FeedFetcher.
}
