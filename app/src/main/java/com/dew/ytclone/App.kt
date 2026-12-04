package com.dew.ytclone

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.dew.ytclone.data.auth.AuthStore
import com.dew.ytclone.data.net.Http
import com.dew.ytclone.data.net.NewPipeDownloader
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization

class App : Application(), SingletonImageLoader.Factory {
    override fun onCreate() {
        super.onCreate()
        instance = this
        AuthStore.init(this)
        NewPipe.init(NewPipeDownloader, Localization("en", "IN"), ContentCountry("IN"))
        runCatching { com.dew.ytclone.data.UploadsJob.schedule(this) }
    }

    override fun newImageLoader(context: PlatformContext) = ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { Http.client })) }
        .crossfade(true)
        .build()

    companion object { lateinit var instance: App; private set }
}
