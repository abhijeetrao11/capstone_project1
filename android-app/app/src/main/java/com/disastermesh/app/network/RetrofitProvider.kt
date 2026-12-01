package com.disastermesh.app.network

import com.disastermesh.app.data.local.SecurePrefs
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

class RetrofitProvider(private val securePrefs: SecurePrefs) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    @Volatile
    private var cachedUrl: String? = null

    @Volatile
    private var cachedApi: DisasterMeshApi? = null

    fun getApi(): DisasterMeshApi {
        val currentUrl = normalizeBaseUrl(securePrefs.apiBaseUrl)
        val existing = cachedApi
        if (existing != null && cachedUrl == currentUrl) {
            return existing
        }

        synchronized(this) {
            val recheck = cachedApi
            if (recheck != null && cachedUrl == currentUrl) {
                return recheck
            }

            val logging = HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
            }

            val client = OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .addInterceptor(logging)
                .build()

            val retrofit = Retrofit.Builder()
                .baseUrl(currentUrl)
                .client(client)
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build()

            val api = retrofit.create(DisasterMeshApi::class.java)
            cachedUrl = currentUrl
            cachedApi = api
            return api
        }
    }

    private fun normalizeBaseUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        return "$trimmed/"
    }
}
