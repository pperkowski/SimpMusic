package com.maxrave.simpmusic.radio

import com.maxrave.common.Config
import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.data.model.searchResult.songs.Artist
import com.maxrave.domain.data.model.searchResult.songs.Thumbnail
import com.maxrave.domain.data.player.ExternalMedia
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import com.maxrave.domain.mediaservice.handler.PlaylistType
import com.maxrave.domain.mediaservice.handler.QueueData
import com.maxrave.domain.utils.LIVE_RESULT_TYPE
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.radio_internet
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

object RadioIds {
    const val PREFIX = ExternalMedia.RADIO_PREFIX

    fun of(stationId: String) = "$PREFIX$stationId"

    fun stationIdOf(id: String) = id.removePrefix(PREFIX)
}

/** Second line under a station's name: its genres, country and stream quality. */
fun RadioStation.summary(): String =
    listOfNotNull(
        tags
            ?.split(',')
            ?.map(String::trim)
            ?.filter(String::isNotEmpty)
            ?.take(2)
            ?.joinToString(" · ")
            ?.takeIf(String::isNotEmpty),
        countryCode,
        listOfNotNull(codec, bitrate.takeIf { it > 0 }?.let { "$it kbps" }).joinToString(" ").takeIf(String::isNotEmpty),
    ).joinToString(" · ")

/** LIVE as the result type gives the station the player's live mode; an audio type keeps it off the video path. */
fun RadioStation.toTrack(): Track =
    Track(
        album = null,
        artists = listOf(Artist(id = null, name = summary().ifEmpty { name })),
        duration = null,
        durationSeconds = null,
        isAvailable = true,
        isExplicit = false,
        likeStatus = "INDIFFERENT",
        thumbnails = favicon?.let { listOf(Thumbnail(height = 544, url = it, width = 544)) },
        title = name,
        videoId = RadioIds.of(id),
        videoType = "MUSIC_VIDEO_TYPE_ATV",
        category = null,
        feedbackTokens = null,
        resultType = LIVE_RESULT_TYPE,
    )

class RadioRepository(
    val db: RadioDatabase,
    private val api: RadioBrowserApi,
    private val scope: CoroutineScope,
    private val mediaPlayerHandler: () -> MediaPlayerHandler,
) : ExternalMedia.RadioSource {
    private val recent = ConcurrentHashMap<String, RadioStation>()

    override suspend fun stream(mediaId: String): ExternalMedia.Stream? {
        val station = station(RadioIds.stationIdOf(mediaId)) ?: return null
        countPlay(station)
        return ExternalMedia.Stream(station.streamUrl, station.hls)
    }

    suspend fun search(
        name: String? = null,
        countryCode: String? = null,
        tag: String? = null,
    ): Result<List<RadioStation>> =
        runCatching { api.search(name, countryCode, tag) }.onSuccess { stations -> stations.forEach { recent[it.id] = it } }

    suspend fun save(station: RadioStation) = db.upsert(station.copy(addedAt = System.currentTimeMillis()))

    suspend fun remove(stationId: String) = db.delete(stationId)

    /** Adds a stream the directory doesn't know, keyed by its URL so adding it twice keeps one copy. */
    suspend fun addStream(
        name: String,
        url: String,
    ): RadioStation {
        val trimmed = url.trim()
        require(trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            "Not a stream URL"
        }
        val station =
            RadioStation(
                id = "url-" + sha1(trimmed).take(16),
                name = name.trim().ifEmpty { trimmed },
                streamUrl = trimmed,
                hls = trimmed.substringBefore('?').endsWith(".m3u8", ignoreCase = true),
            )
        db.upsert(station)
        return station
    }

    /** Saved stations first, then the last search results, which play before they are saved. */
    suspend fun station(stationId: String): RadioStation? = db.stationOnce(stationId) ?: recent[stationId]

    /** Plays [stations] as one queue from [index], so next and previous switch stations. */
    suspend fun play(
        stations: List<RadioStation>,
        index: Int,
    ) = withContext(Dispatchers.Main) {
        val tracks = stations.map { it.toTrack() }
        val first = tracks.getOrNull(index) ?: return@withContext
        val handler = mediaPlayerHandler()
        handler.reset()
        handler.setQueueData(
            QueueData.Data(
                listTracks = ArrayList(tracks),
                firstPlayedTrack = first,
                playlistId = RadioIds.PREFIX,
                playlistName = getString(Res.string.radio_internet),
                playlistType = PlaylistType.PLAYLIST,
                continuation = null,
            ),
        )
        handler.loadMediaItem(first, Config.PLAYLIST_CLICK, index)
    }

    private fun countPlay(station: RadioStation) {
        if (!station.id.startsWith("url-")) scope.launch { api.countClick(station.id) }
    }

    private fun sha1(value: String) = MessageDigest.getInstance("SHA-1").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
}
