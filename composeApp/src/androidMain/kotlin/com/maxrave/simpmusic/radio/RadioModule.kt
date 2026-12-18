package com.maxrave.simpmusic.radio

import com.maxrave.domain.data.player.ExternalMedia
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.android.ext.koin.androidContext
import org.koin.core.Koin
import org.koin.dsl.module

val radioModule =
    module {
        single { RadioDatabase(androidContext()) }
        single { RadioRepository(get(), RadioBrowserApi(), CoroutineScope(SupervisorJob() + Dispatchers.IO), { get() }) }
        single { RadioCarLibrary(androidContext(), get()) }
    }

/** Hooks radio into playback; called once the app's Koin graph is up. */
fun Koin.startRadio() {
    ExternalMedia.radio = get<RadioRepository>()
}
