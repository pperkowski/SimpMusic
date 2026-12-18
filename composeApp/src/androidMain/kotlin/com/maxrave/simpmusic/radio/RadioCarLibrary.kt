package com.maxrave.simpmusic.radio

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import org.jetbrains.compose.resources.getString
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.radio_internet

/**
 * Saved stations in Android Auto, as a folder the RSS tab lists first: the car shows only four tabs,
 * so radio shares one rather than pushing Favorites out.
 */
class RadioCarLibrary(
    private val context: Context,
    private val repository: RadioRepository,
) {
    suspend fun folder(): MediaItem =
        MediaItem
            .Builder()
            .setMediaId(ROOT)
            .setMediaMetadata(
                MediaMetadata
                    .Builder()
                    .setTitle(getString(Res.string.radio_internet))
                    .setArtworkUri(drawableUri(com.maxrave.media3.R.drawable.baseline_radio_24))
                    .setIsPlayable(false)
                    .setIsBrowsable(true)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_RADIO_STATIONS)
                    .build(),
            ).build()

    suspend fun item(mediaId: String): MediaItem? {
        if (mediaId == ROOT) return folder()
        if (!mediaId.startsWith("$STATION/")) return null
        return repository.db.stationOnce(mediaId.removePrefix("$STATION/"))?.let(::stationItem)
    }

    suspend fun children(parentId: String): List<MediaItem>? =
        if (parentId == ROOT) repository.db.stationsOnce().map(::stationItem) else null

    suspend fun play(mediaId: String): Boolean? {
        if (!mediaId.startsWith("$STATION/")) return null
        val stations = repository.db.stationsOnce()
        val index = stations.indexOfFirst { it.id == mediaId.removePrefix("$STATION/") }
        if (index < 0) return false
        repository.play(stations, index)
        return true
    }

    private fun stationItem(station: RadioStation) =
        MediaItem
            .Builder()
            .setMediaId("$STATION/${station.id}")
            .setMediaMetadata(
                MediaMetadata
                    .Builder()
                    .setTitle(station.name)
                    .setSubtitle(station.summary())
                    .setArtist(station.summary())
                    .setArtworkUri(station.favicon?.toUri())
                    .setIsPlayable(true)
                    .setIsBrowsable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION)
                    .build(),
            ).build()

    private fun drawableUri(id: Int) =
        Uri
            .Builder()
            .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
            .authority(context.resources.getResourcePackageName(id))
            .appendPath(context.resources.getResourceTypeName(id))
            .appendPath(context.resources.getResourceEntryName(id))
            .build()

    private companion object {
        const val ROOT = "radio_stations"
        const val STATION = "radio_station"
    }
}
