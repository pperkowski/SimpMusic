package com.maxrave.simpmusic.rss

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.InputStream
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

data class ParsedFeed(
    val title: String,
    val author: String?,
    val description: String?,
    val imageUrl: String?,
    val episodes: List<ParsedEpisode>,
)

data class ParsedEpisode(
    val guid: String,
    val title: String,
    val description: String?,
    val enclosureUrl: String,
    val durationSec: Int,
    val publishedAt: Long,
    val imageUrl: String?,
)

/** Parses RSS 2.0 podcast feeds (with iTunes tags). Items without an audio enclosure are skipped. */
object RssFeedParser {
    fun parse(input: InputStream): ParsedFeed {
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setInput(input, null)

        var title: String? = null
        var author: String? = null
        var description: String? = null
        var imageUrl: String? = null
        val episodes = mutableListOf<ParsedEpisode>()

        var item: ItemBuilder? = null
        var inChannelImage = false
        var sawChannel = false

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                val cur = item
                when (parser.name) {
                    "channel" -> sawChannel = true
                    "item" -> item = ItemBuilder()
                    "image" -> if (cur == null) inChannelImage = true
                    "enclosure" -> cur?.let { b ->
                        val type = parser.getAttributeValue(null, "type").orEmpty()
                        val url = parser.getAttributeValue(null, "url")
                        if (url != null && (type.isEmpty() || type.startsWith("audio") || type.startsWith("video"))) {
                            b.enclosureUrl = url.trim()
                        }
                    }
                    "itunes:image" -> parser.getAttributeValue(null, "href")?.let {
                        if (cur != null) cur.imageUrl = it else imageUrl = it
                    }
                    "title" -> parser.readText().let { if (cur != null) cur.title = it else if (!inChannelImage && title == null) title = it }
                    "description", "content:encoded", "itunes:summary" -> parser.readText().let { text ->
                        if (cur != null) {
                            if (cur.description == null || parser.name != "description") cur.description = text
                        } else if (description == null && !inChannelImage) {
                            description = text
                        }
                    }
                    "itunes:author" -> if (cur == null) author = parser.readText()
                    "url" -> if (inChannelImage && imageUrl == null) imageUrl = parser.readText()
                    "guid" -> cur?.guid = parser.readText()
                    "pubDate" -> cur?.publishedAt = parsePubDate(parser.readText())
                    "itunes:duration" -> cur?.durationSec = parseDuration(parser.readText())
                }
            } else if (event == XmlPullParser.END_TAG) {
                when (parser.name) {
                    "image" -> inChannelImage = false
                    "item" -> {
                        item?.build()?.let(episodes::add)
                        item = null
                    }
                }
            }
            event = parser.next()
        }

        require(sawChannel) { "Not an RSS feed" }
        return ParsedFeed(
            title = title?.takeIf { it.isNotBlank() } ?: "Untitled",
            author = author?.takeIf { it.isNotBlank() },
            description = description?.let(::stripHtml)?.takeIf { it.isNotBlank() },
            imageUrl = imageUrl,
            episodes = episodes,
        )
    }

    private class ItemBuilder {
        var guid: String? = null
        var title: String? = null
        var description: String? = null
        var enclosureUrl: String? = null
        var durationSec: Int = -1
        var publishedAt: Long = 0L
        var imageUrl: String? = null

        fun build(): ParsedEpisode? {
            val url = enclosureUrl ?: return null
            return ParsedEpisode(
                guid = guid?.takeIf { it.isNotBlank() } ?: url,
                title = title?.takeIf { it.isNotBlank() } ?: "Untitled",
                description = description?.let(::stripHtml)?.takeIf { it.isNotBlank() },
                enclosureUrl = url,
                durationSec = durationSec,
                publishedAt = publishedAt,
                imageUrl = imageUrl,
            )
        }
    }

    // nextText() on a START_TAG consumes through the matching END_TAG, leaving the parser on it.
    private fun XmlPullParser.readText(): String = nextText().trim()

    internal fun parseDuration(raw: String): Int {
        val parts = raw.trim().split(":").map { it.toDoubleOrNull() ?: return -1 }
        return when (parts.size) {
            1 -> parts[0].toInt()
            2 -> (parts[0] * 60 + parts[1]).toInt()
            3 -> (parts[0] * 3600 + parts[1] * 60 + parts[2]).toInt()
            else -> -1
        }
    }

    internal fun parsePubDate(raw: String): Long =
        runCatching {
            ZonedDateTime.parse(raw.trim(), DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
        }.getOrDefault(0L)

    private val tagRegex = Regex("<[^>]*>")

    internal fun stripHtml(html: String): String =
        html.replace(Regex("(?i)<br\\s*/?>|</p>"), "\n")
            .replace(tagRegex, "")
            .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
            .replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
}
