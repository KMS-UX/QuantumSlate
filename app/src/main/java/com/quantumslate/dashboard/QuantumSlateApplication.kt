package com.quantumslate.dashboard

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.quantumslate.dashboard.data.remote.LocalCleartextGuard
import com.quantumslate.dashboard.notification.NotificationManager
import dagger.hilt.android.HiltAndroidApp
import okhttp3.OkHttpClient
import javax.inject.Inject

@HiltAndroidApp
class QuantumSlateApplication : Application(), Configuration.Provider, ImageLoaderFactory {

    /** Coil's image loads (article photos) go through the same plain-HTTP guard as everything else. */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient { OkHttpClient.Builder().addInterceptor(LocalCleartextGuard()).build() }
        .build()


    /**
     * [DashboardUpdateWorker] is a @HiltWorker, so WorkManager must be given the
     * Hilt-aware factory. The default initializer is removed in the manifest and
     * WorkManager is configured on demand from here instead.
     */
    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        // Until 2026-09-13 nothing created the notification channels. Every notification was
        // silently dropped, and the real-time service crashed the app the first time it ran
        // ("Bad notification for startForeground" - its channel did not exist). Creating a
        // channel that already exists is a no-op, so this is safe on every launch.
        NotificationManager(this).createNotificationChannels()
    }
}
