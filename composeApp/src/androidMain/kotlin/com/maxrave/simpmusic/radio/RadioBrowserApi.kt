package com.maxrave.simpmusic.radio

import com.maxrave.ktorext.network.applyAppNetwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.util.concurrent.TimeUnit

/** Client for the free, community-run Radio Browser directory (radio-browser.info). */
class RadioBrowserApi {
    private val client by lazy {
        OkHttpClient
            .Builder()
            .applyAppNetwork()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    /** Most-listened stations matching every given filter; blank filters are left out, broken stations hidden. */
    suspend fun search(
        name: String? = null,
        countryCode: String? = null,
        tag: String? = null,
        limit: Int = 60,
    ): List<RadioStation> =
        withContext(Dispatchers.IO) {
            val params =
                buildMap {
                    name?.trim()?.takeIf(String::isNotEmpty)?.let { put("name", it) }
                    countryCode?.takeIf(String::isNotEmpty)?.let { put("countrycode", it) }
                    tag?.takeIf(String::isNotEmpty)?.let { put("tag", it) }
                    put("order", "clickcount")
                    put("reverse", "true")
                    put("hidebroken", "true")
                    put("limit", limit.toString())
                }
            parseStations(get("/json/stations/search", params))
        }

    /** Tells the directory a station was played, as its usage guidelines ask. Failures don't matter. */
    suspend fun countClick(stationUuid: String) {
        withContext(Dispatchers.IO) { runCatching { get("/json/url/$stationUuid", emptyMap()) } }
    }

    private fun get(
        path: String,
        params: Map<String, String>,
    ): String {
        var lastError: Exception? = null
        // The directory runs several equal mirrors; try the next one when one is down.
        for (host in HOSTS) {
            try {
                val url =
                    "https://$host$path"
                        .toHttpUrl()
                        .newBuilder()
                        .apply { params.forEach { (key, value) -> addQueryParameter(key, value) } }
                        .build()
                val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) error("HTTP ${response.code}")
                    return response.body?.string() ?: error("Empty response")
                }
            } catch (error: Exception) {
                lastError = error
            }
        }
        throw lastError ?: IllegalStateException("No Radio Browser server reachable")
    }

    private fun parseStations(json: String): List<RadioStation> {
        val array = JSONArray(json)
        return (0 until array.length())
            .mapNotNull { index ->
                val item = array.getJSONObject(index)
                val url = item.optString("url_resolved").ifBlank { item.optString("url") }.trim()
                val uuid = item.optString("stationuuid")
                if (url.isEmpty() || uuid.isEmpty()) return@mapNotNull null
                RadioStation(
                    id = uuid,
                    name = item.optString("name").trim().ifEmpty { url },
                    streamUrl = url,
                    favicon = item.optString("favicon").takeIf { it.startsWith("http") },
                    tags = item.optString("tags").takeIf(String::isNotBlank),
                    countryCode = item.optString("countrycode").takeIf(String::isNotBlank),
                    codec = item.optString("codec").takeIf(String::isNotBlank),
                    bitrate = item.optInt("bitrate"),
                    hls = item.optInt("hls") == 1,
                    homepage = item.optString("homepage").takeIf(String::isNotBlank),
                )
            }.distinctBy { it.streamUrl }
    }

    private companion object {
        val HOSTS = listOf("de1.api.radio-browser.info", "de2.api.radio-browser.info", "fi1.api.radio-browser.info")
        const val USER_AGENT = "SimpMusic (Android)"
    }
}
