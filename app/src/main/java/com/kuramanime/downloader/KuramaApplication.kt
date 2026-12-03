package com.kuramanime.downloader

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.kuramanime.downloader.data.remote.SITE_USER_AGENT
import okhttp3.OkHttpClient

class KuramaApplication : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.logger.info(
            "App",
            "Kuramanime Downloader ${BuildConfig.VERSION_NAME} dimulai"
        )
    }

    override fun newImageLoader(): ImageLoader {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                chain.proceed(
                    chain.request().newBuilder()
                        .header("User-Agent", SITE_USER_AGENT)
                        .header("Referer", "https://kuramanime.com/")
                        .build()
                )
            }
            .build()

        return ImageLoader.Builder(this)
            .okHttpClient(client)
            .crossfade(true)
            .build()
    }
}
