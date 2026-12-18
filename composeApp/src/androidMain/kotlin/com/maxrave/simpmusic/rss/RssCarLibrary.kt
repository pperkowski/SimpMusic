package com.maxrave.simpmusic.rss

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.maxrave.media3.service.callback.CarLibraryExtension
import com.maxrave.simpmusic.radio.RadioCarLibrary
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.getString
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.radio_rss_tab
import java.util.concurrent.TimeUnit

/** The "Radio/RSS" tab in Android Auto: the radio folder, the feeds, then each feed's episodes, played as one queue. */
class RssCarLibrary(
    private val context: Context,
    private val repository: RssRepository,
    private val radio: RadioCarLibrary,
) : CarLibraryExtension {
    override suspend fun rootItems(): List<MediaItem> =
        listOf(
            folder(
                ROOT,
                getString(Res.string.radio_rss_tab),
                null,
                drawableUri(com.maxrave.media3.R.drawable.baseline_rss_feed_24),
                MediaMetadata.MEDIA_TYPE_FOLDER_PODCASTS,
            ),
        )

    override suspend fun item(mediaId: String): MediaItem? {
        if (mediaId == ROOT) return rootItems().first()
        radio.item(mediaId)?.let { return it }
        if (!mediaId.startsWith("$FEED/")) return null
        val parts = mediaId.removePrefix("$FEED/").split("/", limit = 2)
        val feed = repository.db.feedOnce(parts[0]) ?: return null
        if (parts.size == 1) return feedFolder(feed)
        return repository.db.episodeOnce(parts[1])?.let { episodeItem(mediaId, it, feed) }
    }

    override suspend fun children(parentId: String): List<MediaItem>? {
        if (parentId == ROOT) {
            return listOf(radio.folder()) + repository.db.allFeeds().map(::feedFolder)
        }
        radio.children(parentId)?.let { return it }
        if (!parentId.startsWith("$FEED/")) return null
        val feedId = parentId.removePrefix("$FEED/")
        val stored = repository.db.feedOnce(feedId) ?: return emptyList()
        // Opening a feed in the car is when fresh episodes matter most; a slow host must not stall the list.
        if (System.currentTimeMillis() - stored.lastRefresh > STALE_MS) {
            withTimeoutOrNull(REFRESH_TIMEOUT_MS) { repository.refresh(feedId) }
        }
        val feed = repository.db.feedOnce(feedId) ?: return emptyList()
        return repository.db.episodesOnce(feedId).map { episodeItem("$parentId/${it.id}", it, feed) }
    }

    override suspend fun play(mediaId: String): Boolean? {
        radio.play(mediaId)?.let { return it }
        if (!mediaId.startsWith("$FEED/")) return null
        val (feedId, episodeId) = mediaId.removePrefix("$FEED/").split("/", limit = 2).takeIf { it.size == 2 } ?: return false
        val feed = repository.db.feedOnce(feedId) ?: return false
        val episodes = repository.db.episodesOnce(feedId)
        val index = episodes.indexOfFirst { it.id == episodeId }
        if (index < 0) return false
        repository.play(feed, episodes, index)
        return true
    }

    private fun feedFolder(feed: RssFeed) = folder("$FEED/${feed.id}", feed.title, feed.author, feed.imageUrl?.toUri(), MediaMetadata.MEDIA_TYPE_PODCAST)

    private fun episodeItem(
        mediaId: String,
        episode: RssEpisode,
        feed: RssFeed,
    ) = MediaItem
        .Builder()
        .setMediaId(mediaId)
        .setMediaMetadata(
            MediaMetadata
                .Builder()
                .setTitle(episode.title)
                .setSubtitle(feed.title)
                .setArtist(feed.title)
                .setArtworkUri((episode.imageUrl ?: feed.imageUrl)?.toUri())
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE)
                .build(),
        ).build()

    private fun folder(
        id: String,
        title: String,
        subtitle: String?,
        artwork: Uri?,
        mediaType: Int,
    ) = MediaItem
        .Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata
                .Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setArtist(subtitle)
                .setArtworkUri(artwork)
                .setIsPlayable(false)
                .setIsBrowsable(true)
                .setMediaType(mediaType)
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
        const val ROOT = "rss_feeds"
        const val FEED = "rss_feed"
        val STALE_MS = TimeUnit.MINUTES.toMillis(30)
        const val REFRESH_TIMEOUT_MS = 5_000L
    }
}
