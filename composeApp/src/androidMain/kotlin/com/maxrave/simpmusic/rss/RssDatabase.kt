package com.maxrave.simpmusic.rss

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

data class RssFeed(
    val id: String,
    val url: String,
    val title: String,
    val author: String? = null,
    val description: String? = null,
    val imageUrl: String? = null,
    val etag: String? = null,
    val lastModified: String? = null,
    val lastRefresh: Long = 0L,
    val subscribedAt: Long = System.currentTimeMillis(),
)

data class RssEpisode(
    val id: String,
    val feedId: String,
    val title: String,
    val description: String? = null,
    val enclosureUrl: String,
    val durationSec: Int = -1,
    val publishedAt: Long = 0L,
    val imageUrl: String? = null,
    val played: Boolean = false,
)

/**
 * Kept in its own file, apart from SimpMusic's Room database, so upstream schema bumps never meet it.
 * Plain SQLite: two small tables do not need Room's code generation in this module.
 */
class RssDatabase(
    context: Context,
) : SQLiteOpenHelper(context, "rss.db", null, 1) {
    private val changes = MutableStateFlow(0)

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE rss_feed (
                id TEXT PRIMARY KEY NOT NULL, url TEXT NOT NULL, title TEXT NOT NULL, author TEXT, description TEXT,
                imageUrl TEXT, etag TEXT, lastModified TEXT, lastRefresh INTEGER NOT NULL, subscribedAt INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE rss_episode (
                id TEXT PRIMARY KEY NOT NULL, feedId TEXT NOT NULL REFERENCES rss_feed(id) ON DELETE CASCADE,
                title TEXT NOT NULL, description TEXT, enclosureUrl TEXT NOT NULL, durationSec INTEGER NOT NULL,
                publishedAt INTEGER NOT NULL, imageUrl TEXT, played INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX index_rss_episode_feedId ON rss_episode(feedId)")
    }

    override fun onUpgrade(
        db: SQLiteDatabase,
        oldVersion: Int,
        newVersion: Int,
    ) = Unit

    private fun <T> observe(read: SQLiteDatabase.() -> T): Flow<T> = changes.map { readableDatabase.read() }.flowOn(Dispatchers.IO)

    private suspend fun <T> read(block: SQLiteDatabase.() -> T): T = withContext(Dispatchers.IO) { readableDatabase.block() }

    private suspend fun write(block: SQLiteDatabase.() -> Unit) =
        withContext(Dispatchers.IO) {
            writableDatabase.run {
                beginTransaction()
                try {
                    block()
                    setTransactionSuccessful()
                } finally {
                    endTransaction()
                }
            }
            changes.value++
        }

    fun feeds(): Flow<List<RssFeed>> = observe { feedQuery(null, null) }

    fun feed(id: String): Flow<RssFeed?> = observe { feedQuery("id = ?", arrayOf(id)).firstOrNull() }

    suspend fun allFeeds(): List<RssFeed> = read { feedQuery(null, null) }

    suspend fun feedOnce(id: String): RssFeed? = read { feedQuery("id = ?", arrayOf(id)).firstOrNull() }

    fun episodes(feedId: String): Flow<List<RssEpisode>> = observe { episodeQuery("feedId = ?", arrayOf(feedId)) }

    suspend fun episodesOnce(feedId: String): List<RssEpisode> = read { episodeQuery("feedId = ?", arrayOf(feedId)) }

    suspend fun episodeOnce(id: String): RssEpisode? = read { episodeQuery("id = ?", arrayOf(id)).firstOrNull() }

    suspend fun upsertFeed(feed: RssFeed) =
        write {
            insertWithOnConflict("rss_feed", null, feed.toValues(), SQLiteDatabase.CONFLICT_IGNORE).takeIf { it == -1L }?.let {
                update("rss_feed", feed.toValues(), "id = ?", arrayOf(feed.id))
            }
        }

    suspend fun deleteFeed(id: String) = write { delete("rss_feed", "id = ?", arrayOf(id)) }

    /** Inserts new episodes and refreshes the enclosure URL of known ones, keeping their played state. */
    suspend fun syncEpisodes(episodes: List<RssEpisode>) =
        write {
            episodes.forEach { episode ->
                val inserted = insertWithOnConflict("rss_episode", null, episode.toValues(), SQLiteDatabase.CONFLICT_IGNORE)
                if (inserted == -1L) {
                    update(
                        "rss_episode",
                        ContentValues().apply { put("enclosureUrl", episode.enclosureUrl) },
                        "id = ? AND enclosureUrl != ?",
                        arrayOf(episode.id, episode.enclosureUrl),
                    )
                }
            }
        }

    suspend fun setPlayed(
        id: String,
        played: Boolean,
    ) = write { update("rss_episode", ContentValues().apply { put("played", if (played) 1 else 0) }, "id = ?", arrayOf(id)) }

    private fun SQLiteDatabase.feedQuery(
        where: String?,
        args: Array<String>?,
    ): List<RssFeed> =
        query("rss_feed", null, where, args, null, null, "subscribedAt DESC").use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        RssFeed(
                            id = c.str("id")!!,
                            url = c.str("url")!!,
                            title = c.str("title")!!,
                            author = c.str("author"),
                            description = c.str("description"),
                            imageUrl = c.str("imageUrl"),
                            etag = c.str("etag"),
                            lastModified = c.str("lastModified"),
                            lastRefresh = c.long("lastRefresh"),
                            subscribedAt = c.long("subscribedAt"),
                        ),
                    )
                }
            }
        }

    private fun SQLiteDatabase.episodeQuery(
        where: String,
        args: Array<String>,
    ): List<RssEpisode> =
        query("rss_episode", null, where, args, null, null, "publishedAt DESC").use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        RssEpisode(
                            id = c.str("id")!!,
                            feedId = c.str("feedId")!!,
                            title = c.str("title")!!,
                            description = c.str("description"),
                            enclosureUrl = c.str("enclosureUrl")!!,
                            durationSec = c.long("durationSec").toInt(),
                            publishedAt = c.long("publishedAt"),
                            imageUrl = c.str("imageUrl"),
                            played = c.long("played") != 0L,
                        ),
                    )
                }
            }
        }

    private fun Cursor.str(column: String): String? = getColumnIndexOrThrow(column).let { if (isNull(it)) null else getString(it) }

    private fun Cursor.long(column: String): Long = getLong(getColumnIndexOrThrow(column))

    private fun RssFeed.toValues() =
        ContentValues().apply {
            put("id", id)
            put("url", url)
            put("title", title)
            put("author", author)
            put("description", description)
            put("imageUrl", imageUrl)
            put("etag", etag)
            put("lastModified", lastModified)
            put("lastRefresh", lastRefresh)
            put("subscribedAt", subscribedAt)
        }

    private fun RssEpisode.toValues() =
        ContentValues().apply {
            put("id", id)
            put("feedId", feedId)
            put("title", title)
            put("description", description)
            put("enclosureUrl", enclosureUrl)
            put("durationSec", durationSec)
            put("publishedAt", publishedAt)
            put("imageUrl", imageUrl)
            put("played", if (played) 1 else 0)
        }
}
