package com.maxrave.simpmusic.rss

import com.maxrave.simpmusic.ForkConfig
import android.content.Context
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.maxrave.common.Config
import com.maxrave.domain.data.entities.DownloadState
import com.maxrave.domain.data.player.ExternalMedia
import com.maxrave.domain.mediaservice.handler.DownloadHandler
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import com.maxrave.domain.mediaservice.handler.PlaylistType
import com.maxrave.domain.mediaservice.handler.QueueData
import com.maxrave.domain.mediaservice.handler.SimpleMediaState
import com.maxrave.domain.repository.SongRepository
import com.maxrave.domain.utils.toSongEntity
import com.maxrave.ktorext.network.applyAppNetwork
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.MessageDigest
import java.util.Calendar
import java.util.concurrent.TimeUnit

/** Feeds a new install starts with (RMF FM news). */
private val DEFAULT_RSS_FEEDS = listOf("https://podcasts.rmffm.pl/podcasts/xml/fakty.xml")

class RssRepository(
    private val context: Context,
    val db: RssDatabase,
    private val mediaPlayerHandler: () -> MediaPlayerHandler,
    private val downloadHandler: () -> DownloadHandler,
    private val songRepository: () -> SongRepository,
) : ExternalMedia.Source {
    private val client by lazy {
        OkHttpClient
            .Builder()
            .applyAppNetwork()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    private val prefs get() = context.getSharedPreferences("rss_schedule", Context.MODE_PRIVATE)
    private val speedPrefs get() = context.getSharedPreferences("rss_speed", Context.MODE_PRIVATE)

    // Episode id -> when it was played (0 = not yet), for episodes downloaded through RSS.
    private val downloadPrefs get() = context.getSharedPreferences("rss_downloads", Context.MODE_PRIVATE)

    override suspend fun streamUrl(mediaId: String): String? = db.episodeOnce(mediaId)?.enclosureUrl

    override fun playbackSpeed(mediaId: String): Float? =
        if (RssIds.isEpisode(mediaId)) speedPrefs.getFloat(RssIds.feedIdOf(mediaId), 1f) else null

    fun feedSpeed(feedId: String): Float = speedPrefs.getFloat(feedId, 1f)

    fun setFeedSpeed(
        feedId: String,
        speed: Float,
    ) {
        speedPrefs.edit { putFloat(feedId, speed) }
        ExternalMedia.notifySpeedChanged()
    }

    /** Plays [episodes] as one queue from [index], so next and previous move between episodes. */
    suspend fun play(
        feed: RssFeed,
        episodes: List<RssEpisode>,
        index: Int,
    ) = withContext(Dispatchers.Main) {
        val tracks = episodes.map { it.toTrack(feed) }
        val first = tracks.getOrNull(index) ?: return@withContext
        val handler = mediaPlayerHandler()
        handler.reset()
        handler.setQueueData(
            QueueData.Data(
                listTracks = ArrayList(tracks),
                firstPlayedTrack = first,
                playlistId = "${RssIds.PREFIX}${feed.id}",
                playlistName = feed.title,
                playlistType = PlaylistType.PLAYLIST,
                continuation = null,
            ),
        )
        handler.loadMediaItem(first, Config.PLAYLIST_CLICK, index)
    }

    /** Marks an episode played once it is in its last minute, which is also when SimpMusic forgets its resume point. */
    fun observePlayback(scope: CoroutineScope) {
        scope.launch(Dispatchers.IO) {
            val handler = mediaPlayerHandler()
            handler.simpleMediaState.filterIsInstance<SimpleMediaState.Progress>().collect { state ->
                val id = handler.nowPlayingState.value.mediaItem.mediaId
                if (!RssIds.isEpisode(id)) return@collect
                val episode = db.episodeOnce(id) ?: return@collect
                if (episode.played || episode.durationSec <= 0) return@collect
                if (state.progress >= (episode.durationSec - 60) * 1000L) setPlayed(episode, true)
            }
        }
    }

    suspend fun setPlayed(
        episode: RssEpisode,
        played: Boolean,
    ) {
        db.setPlayed(episode.id, played)
        if (downloadPrefs.contains(episode.id)) {
            val playedAt = downloadPrefs.getLong(episode.id, 0L)
            if (played && playedAt == 0L) downloadPrefs.edit { putLong(episode.id, System.currentTimeMillis()) }
            if (!played && playedAt != 0L) downloadPrefs.edit { putLong(episode.id, 0L) }
        }
    }

    /** The download state SimpMusic keeps for each song, by episode id. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun downloadStates(feedId: String): Flow<Map<String, Int>> =
        db
            .episodes(feedId)
            .map { episodes -> episodes.map { it.id } }
            .distinctUntilChanged()
            // The song rows are read once per call, so they are read again whenever a download moves on.
            .combine(downloadHandler().downloadTask) { ids, _ -> ids }
            .flatMapLatest { ids -> songRepository().getSongsByListVideoId(ids) }
            .map { songs -> songs.associate { it.videoId to it.downloadState } }

    /** Downloads [episode]; it is removed again one day after it was played. */
    suspend fun download(
        episode: RssEpisode,
        feed: RssFeed,
    ) {
        val track = episode.toTrack(feed)
        songRepository().insertSong(track.toSongEntity()).firstOrNull()
        songRepository().updateDownloadState(episode.id, DownloadState.STATE_PREPARING)
        downloadPrefs.edit { putLong(episode.id, if (episode.played) System.currentTimeMillis() else 0L) }
        downloadHandler().downloadTrack(episode.id, episode.title, track.thumbnails?.lastOrNull()?.url.orEmpty())
    }

    fun removeDownload(episodeId: String) {
        downloadHandler().removeDownload(episodeId)
        downloadPrefs.edit { remove(episodeId) }
    }

    fun purgeExpiredDownloads() {
        val now = System.currentTimeMillis()
        downloadPrefs.all
            .filter { (_, playedAt) -> (playedAt as? Long ?: 0L).let { it > 0L && now - it >= DOWNLOAD_EXPIRY_MS } }
            .keys
            .forEach(::removeDownload)
    }

    fun globalSchedule(): RssSchedule = RssSchedule.fromJson(prefs.getString(KEY_GLOBAL, null)) ?: RssSchedule()

    suspend fun setGlobalSchedule(schedule: RssSchedule) {
        prefs.edit { putString(KEY_GLOBAL, schedule.toJson()) }
        reschedule()
    }

    /** Null means the feed follows [globalSchedule]. */
    fun feedSchedule(feedId: String): RssSchedule? = RssSchedule.fromJson(prefs.getString(feedKey(feedId), null))

    suspend fun setFeedSchedule(
        feedId: String,
        schedule: RssSchedule?,
    ) {
        prefs.edit { if (schedule == null) remove(feedKey(feedId)) else putString(feedKey(feedId), schedule.toJson()) }
        reschedule()
    }

    private fun effectiveSchedule(feedId: String) = feedSchedule(feedId) ?: globalSchedule()

    /** One worker serves all feeds; it wakes hourly when any time window is set so the windows are honoured. */
    suspend fun reschedule() {
        val workManager = WorkManager.getInstance(context)
        val schedules = db.allFeeds().map { effectiveSchedule(it.id) }.filter { it.intervalHours > 0 }
        if (schedules.isEmpty()) {
            workManager.cancelUniqueWork(WORK_NAME)
            return
        }
        val periodHours = if (schedules.any { it.rules.isNotEmpty() }) 1L else schedules.minOf { it.intervalHours }.toLong()
        val request =
            PeriodicWorkRequestBuilder<RssRefreshWorker>(periodHours, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
        workManager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    /** Called by the background worker: refreshes feeds that are inside a window and whose interval has passed. */
    suspend fun refreshDue() {
        val now = Calendar.getInstance()
        db.allFeeds().forEach { feed ->
            val schedule = effectiveSchedule(feed.id)
            if (schedule.intervalHours <= 0 || !schedule.allows(now)) return@forEach
            // 5 min slack so an hourly wake-up isn't skipped by a few seconds of drift.
            val lastCheck = prefs.getLong(checkKey(feed.id), feed.lastRefresh)
            val dueAt = lastCheck + TimeUnit.HOURS.toMillis(schedule.intervalHours.toLong()) - TimeUnit.MINUTES.toMillis(5)
            if (System.currentTimeMillis() < dueAt) return@forEach
            refresh(feed.id)
            // Episodes saved by refreshes in the app still count, so compare with what the last background check saw.
            val episodes = db.episodesOnce(feed.id)
            val known = prefs.getStringSet(knownKey(feed.id), null)
            val newEpisodes = if (known == null) emptyList() else episodes.filter { it.id !in known }
            prefs.edit {
                putStringSet(knownKey(feed.id), episodes.mapTo(HashSet()) { it.id })
                putLong(checkKey(feed.id), System.currentTimeMillis())
            }
            if (newEpisodes.isNotEmpty() && schedule.notify) {
                RssNotifications.notifyNewEpisodes(context, feed.id, db.feedOnce(feed.id)?.title ?: feed.title, newEpisodes)
            }
        }
    }

    /**
     * Subscribes a new install to [DEFAULT_RSS_FEEDS], each once: a feed the user removes stays removed.
     * One that cannot be fetched (offline first launch) is tried again on the next launch.
     */
    suspend fun seedDefaultFeeds() {
        val seeded = context.getSharedPreferences("rss_defaults", Context.MODE_PRIVATE)
        DEFAULT_RSS_FEEDS.filterNot { seeded.getBoolean(it, false) }.forEach { url ->
            if (subscribe(url).isSuccess) seeded.edit { putBoolean(url, true) }
        }
    }

    /** Fetches [rawUrl], stores the feed and its episodes, and returns the feed id. */
    suspend fun subscribe(rawUrl: String): Result<String> =
        runCatching {
            val url = normalizeUrl(rawUrl)
            val feedId = feedIdFor(url)
            if (db.feedOnce(feedId) != null) return@runCatching feedId
            val fetched = fetch(url, etag = null, lastModified = null) ?: error("Empty response")
            store(RssFeed(id = feedId, url = url, title = fetched.feed.title), fetched)
            reschedule()
            feedId
        }

    /** Returns true when new data was fetched. A 304 answer keeps the stored feed as it is. */
    suspend fun refresh(
        feedId: String,
        force: Boolean = false,
    ): Result<Boolean> =
        runCatching {
            val feed = db.feedOnce(feedId) ?: return@runCatching false
            val fetched = if (force) fetch(feed.url, null, null) else fetch(feed.url, feed.etag, feed.lastModified)
            if (fetched == null) {
                db.upsertFeed(feed.copy(lastRefresh = System.currentTimeMillis()))
                false
            } else {
                store(feed, fetched)
                true
            }
        }

    suspend fun refreshAll() {
        db.allFeeds().forEach { refresh(it.id) }
    }

    suspend fun unsubscribe(feedId: String) {
        db.episodesOnce(feedId).filter { downloadPrefs.contains(it.id) }.forEach { removeDownload(it.id) }
        db.deleteFeed(feedId)
        prefs.edit {
            remove(knownKey(feedId))
            remove(checkKey(feedId))
        }
        setFeedSchedule(feedId, null)
    }

    private suspend fun store(
        base: RssFeed,
        fetched: Fetched,
    ) {
        val parsed = fetched.feed
        db.upsertFeed(
            base.copy(
                title = parsed.title,
                author = parsed.author,
                description = parsed.description,
                imageUrl = parsed.imageUrl,
                etag = fetched.etag,
                lastModified = fetched.lastModified,
                lastRefresh = System.currentTimeMillis(),
            ),
        )
        db.syncEpisodes(
            parsed.episodes.map {
                RssEpisode(
                    id = "${RssIds.PREFIX}${base.id}:${sha1(it.guid).take(16)}",
                    feedId = base.id,
                    title = it.title,
                    description = it.description,
                    enclosureUrl = it.enclosureUrl,
                    durationSec = it.durationSec,
                    publishedAt = it.publishedAt,
                    imageUrl = it.imageUrl ?: parsed.imageUrl,
                )
            },
        )
    }

    private class Fetched(
        val feed: ParsedFeed,
        val etag: String?,
        val lastModified: String?,
    )

    private suspend fun fetch(
        url: String,
        etag: String?,
        lastModified: String?,
    ): Fetched? =
        withContext(Dispatchers.IO) {
            val request =
                Request
                    .Builder()
                    .url(url)
                    .apply {
                        etag?.let { header("If-None-Match", it) }
                        lastModified?.let { header("If-Modified-Since", it) }
                    }.build()
            client.newCall(request).execute().use { response ->
                if (response.code == 304) return@use null
                if (!response.isSuccessful) error("HTTP ${response.code}")
                Fetched(
                    feed = RssFeedParser.parse(response.body?.byteStream() ?: error("Empty response")),
                    etag = response.header("ETag"),
                    lastModified = response.header("Last-Modified"),
                )
            }
        }

    companion object {
        private const val WORK_NAME = "rss_refresh"
        private const val KEY_GLOBAL = "global"
        private val DOWNLOAD_EXPIRY_MS = TimeUnit.DAYS.toMillis(1)

        private fun feedKey(feedId: String) = "feed_$feedId"

        private fun knownKey(feedId: String) = "known_$feedId"

        private fun checkKey(feedId: String) = "check_$feedId"

        fun normalizeUrl(raw: String): String {
            val trimmed = raw.trim()
            require(trimmed.isNotEmpty()) { "Empty URL" }
            val withScheme = if ("://" in trimmed) trimmed else "https://$trimmed"
            return withScheme.replaceFirst(Regex("^feed://", RegexOption.IGNORE_CASE), "https://")
        }

        fun feedIdFor(url: String) = sha1(url).take(12)

        private fun sha1(value: String) = MessageDigest.getInstance("SHA-1").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}
