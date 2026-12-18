package com.maxrave.simpmusic.radio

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

/** [id] is the Radio Browser station uuid, or `url-<hash>` for a stream added by hand. */
data class RadioStation(
    val id: String,
    val name: String,
    val streamUrl: String,
    val favicon: String? = null,
    val tags: String? = null,
    val countryCode: String? = null,
    val codec: String? = null,
    val bitrate: Int = 0,
    val hls: Boolean = false,
    val homepage: String? = null,
    val addedAt: Long = System.currentTimeMillis(),
)

/** Own database, like rss.db, so upstream schema bumps never touch saved stations. */
class RadioDatabase(
    context: Context,
) : SQLiteOpenHelper(context, "radio.db", null, 1) {
    private val changes = MutableStateFlow(0)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE radio_station (
                id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL, streamUrl TEXT NOT NULL, favicon TEXT, tags TEXT,
                countryCode TEXT, codec TEXT, bitrate INTEGER NOT NULL, hls INTEGER NOT NULL, homepage TEXT,
                addedAt INTEGER NOT NULL
            )
            """.trimIndent(),
        )
    }

    override fun onUpgrade(
        db: SQLiteDatabase,
        oldVersion: Int,
        newVersion: Int,
    ) = Unit

    fun stations(): Flow<List<RadioStation>> = changes.map { readableDatabase.query(null, null) }.flowOn(Dispatchers.IO)

    fun savedIds(): Flow<Set<String>> = stations().map { list -> list.mapTo(HashSet()) { it.id } }

    suspend fun stationsOnce(): List<RadioStation> = withContext(Dispatchers.IO) { readableDatabase.query(null, null) }

    suspend fun stationOnce(id: String): RadioStation? = withContext(Dispatchers.IO) { readableDatabase.query("id = ?", arrayOf(id)).firstOrNull() }

    suspend fun upsert(station: RadioStation) =
        write { insertWithOnConflict("radio_station", null, station.toValues(), SQLiteDatabase.CONFLICT_REPLACE) }

    suspend fun delete(id: String) = write { delete("radio_station", "id = ?", arrayOf(id)) }

    private suspend fun write(block: SQLiteDatabase.() -> Unit) =
        withContext(Dispatchers.IO) {
            writableDatabase.block()
            changes.value++
        }

    private fun SQLiteDatabase.query(
        selection: String?,
        args: Array<String>?,
    ): List<RadioStation> =
        query("radio_station", null, selection, args, null, null, "addedAt ASC").use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        RadioStation(
                            id = c.str("id")!!,
                            name = c.str("name")!!,
                            streamUrl = c.str("streamUrl")!!,
                            favicon = c.str("favicon"),
                            tags = c.str("tags"),
                            countryCode = c.str("countryCode"),
                            codec = c.str("codec"),
                            bitrate = c.getInt(c.getColumnIndexOrThrow("bitrate")),
                            hls = c.getInt(c.getColumnIndexOrThrow("hls")) == 1,
                            homepage = c.str("homepage"),
                            addedAt = c.getLong(c.getColumnIndexOrThrow("addedAt")),
                        ),
                    )
                }
            }
        }

    private fun Cursor.str(column: String): String? = getColumnIndexOrThrow(column).let { if (isNull(it)) null else getString(it) }

    private fun RadioStation.toValues() =
        ContentValues().apply {
            put("id", id)
            put("name", name)
            put("streamUrl", streamUrl)
            put("favicon", favicon)
            put("tags", tags)
            put("countryCode", countryCode)
            put("codec", codec)
            put("bitrate", bitrate)
            put("hls", if (hls) 1 else 0)
            put("homepage", homepage)
            put("addedAt", addedAt)
        }
}
