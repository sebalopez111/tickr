package com.tickr.watch.data.remote

import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/** Lenient JSON: Yahoo adds fields constantly, unknown keys must never fail parsing. */
val yahooJson: Json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
}

private const val USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"

/**
 * Builds a [YahooFinanceApi] with a browser User-Agent (Yahoo rejects the default OkHttp
 * one) and short timeouts: a watch refresh must fail fast and fall back to cache.
 */
fun createYahooApi(
    baseUrl: String = "https://query1.finance.yahoo.com/",
    timeoutSeconds: Long = 8,
): YahooFinanceApi {
    val client = OkHttpClient.Builder()
        .connectTimeout(timeoutSeconds, TimeUnit.SECONDS)
        .readTimeout(timeoutSeconds, TimeUnit.SECONDS)
        .callTimeout(timeoutSeconds + 2, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build())
        }
        .build()

    return Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(yahooJson.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(YahooFinanceApi::class.java)
}
