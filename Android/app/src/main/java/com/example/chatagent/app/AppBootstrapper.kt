package com.example.chatagent.app

import android.content.Context
import com.walkmate.BuildConfig
import com.example.chatagent.platform.database.AppDatabase
import com.example.chatagent.platform.weather.KmaWeatherProvider
import com.example.chatagent.platform.weather.WeatherService
import com.google.android.gms.maps.MapsInitializer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Prepares process-wide infrastructure before feature UI is exposed. */
object AppBootstrapper {
    suspend fun prepareStorage(context: Context) {
        withContext(Dispatchers.IO) {
            AppDatabase.getInstance(context.applicationContext)
            com.example.chatagent.feature.history.data.HistoryRepository.getInstance(context.applicationContext).startMaintenance()
        }
    }

    fun initializeRuntime(context: Context) {
        runCatching { MapsInitializer.initialize(context.applicationContext) }
        if (!WeatherService.isConfigured && BuildConfig.KMA_AUTH_KEY.isNotBlank()) {
            WeatherService.installProvider(KmaWeatherProvider(BuildConfig.KMA_AUTH_KEY))
        }
    }
}
