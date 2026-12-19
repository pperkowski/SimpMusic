package com.maxrave.simpmusic.rss

import com.maxrave.simpmusic.ForkConfig
import com.maxrave.domain.data.player.ExternalMedia
import com.maxrave.media3.service.callback.CarLibraryExtension
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.android.ext.koin.androidContext
import org.koin.core.Koin
import org.koin.dsl.module

val rssModule =
    module {
        single { RssDatabase(androidContext()) }
        single { RssRepository(androidContext(), get(), { get() }, { get() }, { get() }) }
        single<CarLibraryExtension> { RssCarLibrary(androidContext(), get(), get()) }
    }

/** Hooks RSS into playback; called once the app's Koin graph is up. */
fun Koin.startRss(scope: CoroutineScope) {
    val repository = get<RssRepository>()
    ExternalMedia.source = repository
    repository.observePlayback(scope)
    scope.launch(Dispatchers.IO) {
        repository.purgeExpiredDownloads()
        repository.seedDefaultFeeds()
        repository.reschedule()
    }
}
