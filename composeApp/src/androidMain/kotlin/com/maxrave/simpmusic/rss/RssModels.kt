package com.maxrave.simpmusic.rss

import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.data.model.searchResult.songs.Album
import com.maxrave.domain.data.model.searchResult.songs.Artist
import com.maxrave.domain.data.model.searchResult.songs.Thumbnail
import com.maxrave.domain.data.player.ExternalMedia

/** Episode ids are `rss:<feedId>:<guid hash>`, the same as ppMusic's, so they never look like a YouTube id. */
object RssIds {
    const val PREFIX = ExternalMedia.PREFIX

    fun isEpisode(id: String?) = id != null && id.startsWith(PREFIX) && id.count { it == ':' } == 2

    fun feedIdOf(id: String) = id.removePrefix(PREFIX).substringBefore(':')
}

/**
 * A square thumbnail and a set artist keep the player from taking the episode for a video, or asking YouTube
 * who sings it. "Podcast" as the result type turns on SimpMusic's resume-where-you-stopped for it.
 */
fun RssEpisode.toTrack(feed: RssFeed): Track {
    val image = imageUrl ?: feed.imageUrl
    return Track(
        album = Album(id = "${RssIds.PREFIX}${feed.id}", name = feed.title),
        artists = listOf(Artist(id = null, name = feed.title)),
        duration = durationSec.takeIf { it > 0 }?.let { "%d:%02d".format(it / 60, it % 60) },
        durationSeconds = durationSec.takeIf { it > 0 },
        isAvailable = true,
        isExplicit = false,
        likeStatus = "INDIFFERENT",
        thumbnails = image?.let { listOf(Thumbnail(height = 544, url = it, width = 544)) },
        title = title,
        videoId = id,
        videoType = "MUSIC_VIDEO_TYPE_PODCAST_EPISODE",
        category = null,
        feedbackTokens = null,
        resultType = "Podcast",
    )
}
