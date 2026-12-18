package com.maxrave.simpmusic.rss

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.rss_play
import simpmusic.composeapp.generated.resources.rss_new_episodes
import simpmusic.composeapp.generated.resources.rss_notification_channel

object RssNotifications {
    private const val CHANNEL_ID = "rss_new_episodes"
    const val ACTION_PLAY_EPISODE = "com.maxrave.simpmusic.action.PLAY_RSS_EPISODE"
    const val EXTRA_ID = "rss_id"

    /** Opens Library on the RSS chip, through the app's own `simpmusic://` link. */
    private const val FEEDS_LINK = "simpmusic://library?tab=rss_feeds"

    suspend fun notifyNewEpisodes(
        context: Context,
        feedId: String,
        feedTitle: String,
        newEpisodes: List<RssEpisode>,
    ) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(Res.string.rss_notification_channel), NotificationManager.IMPORTANCE_DEFAULT),
        )
        val open =
            context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
                action = Intent.ACTION_VIEW
                data = FEEDS_LINK.toUri()
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
        val play =
            Intent(context, RssPlayReceiver::class.java)
                .setAction(ACTION_PLAY_EPISODE)
                .putExtra(EXTRA_ID, newEpisodes.first().id)
        val notification =
            NotificationCompat
                .Builder(context, CHANNEL_ID)
                .setSmallIcon(com.maxrave.media3.R.drawable.mono)
                .setContentTitle(feedTitle)
                .setContentText(getPluralString(Res.plurals.rss_new_episodes, newEpisodes.size, newEpisodes.size))
                .setStyle(NotificationCompat.BigTextStyle().bigText(newEpisodes.take(2).joinToString("\n") { it.title }))
                .addAction(
                    0,
                    getString(Res.string.rss_play),
                    PendingIntent.getBroadcast(
                        context,
                        feedId.hashCode() + 1,
                        play,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ),
                ).apply {
                    open?.let {
                        setContentIntent(
                            PendingIntent.getActivity(context, feedId.hashCode(), it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
                        )
                    }
                }.setAutoCancel(true)
                .build()
        runCatching { manager.notify(feedId.hashCode(), notification) }
    }
}

/** Plays the newest episode, with the rest of its feed queued after it, without opening the app. */
private const val MEDIA_SERVICE = "com.maxrave.media3.service.SimpleMediaService"

class RssPlayReceiver :
    BroadcastReceiver(),
    KoinComponent {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val episodeId = intent.getStringExtra(RssNotifications.EXTRA_ID) ?: return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val repository = get<RssRepository>()
                val episode = repository.db.episodeOnce(episodeId) ?: return@launch
                val feed = repository.db.feedOnce(episode.feedId) ?: return@launch
                val episodes = repository.db.episodesOnce(feed.id)
                // Connecting a controller starts the media service, which then keeps playback in the foreground.
                val controller =
                    MediaController
                        .Builder(context, SessionToken(context, ComponentName(context, MEDIA_SERVICE)))
                        .buildAsync()
                        .await()
                try {
                    repository.play(feed, episodes, episodes.indexOfFirst { it.id == episodeId }.coerceAtLeast(0))
                } finally {
                    withContext(Dispatchers.Main) { controller.release() }
                }
                NotificationManagerCompat.from(context).cancel(feed.id.hashCode())
            } finally {
                pending.finish()
            }
        }
    }
}
