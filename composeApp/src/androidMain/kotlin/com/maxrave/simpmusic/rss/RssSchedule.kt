package com.maxrave.simpmusic.rss

import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/** [days] holds [Calendar.DAY_OF_WEEK] values; hours are 0-23, end exclusive, start > end wraps past midnight. */
data class RssRule(
    val days: Set<Int>,
    val startHour: Int,
    val endHour: Int,
) {
    fun contains(now: Calendar): Boolean {
        val hour = now.get(Calendar.HOUR_OF_DAY)
        val day = now.get(Calendar.DAY_OF_WEEK)
        return if (startHour <= endHour) {
            day in days && hour in startHour until endHour
        } else {
            // The after-midnight part belongs to the previous day's rule.
            val previousDay = if (day == Calendar.SUNDAY) Calendar.SATURDAY else day - 1
            (day in days && hour >= startHour) || (previousDay in days && hour < endHour)
        }
    }
}

/** [intervalHours] 0 means auto-check is off; no [rules] means any time. */
data class RssSchedule(
    val intervalHours: Int = 0,
    val rules: List<RssRule> = emptyList(),
    val notify: Boolean = true,
) {
    fun allows(now: Calendar) = rules.isEmpty() || rules.any { it.contains(now) }

    fun toJson(): String =
        JSONObject()
            .put("interval", intervalHours)
            .put("notify", notify)
            .put(
                "rules",
                JSONArray(
                    rules.map {
                        JSONObject().put("days", JSONArray(it.days.sorted())).put("start", it.startHour).put("end", it.endHour)
                    },
                ),
            ).toString()

    companion object {
        fun fromJson(raw: String?): RssSchedule? =
            raw?.let {
                runCatching {
                    val o = JSONObject(it)
                    val rules = o.optJSONArray("rules") ?: JSONArray()
                    RssSchedule(
                        intervalHours = o.optInt("interval", 0),
                        notify = o.optBoolean("notify", true),
                        rules =
                            (0 until rules.length()).map { i ->
                                val r = rules.getJSONObject(i)
                                val days = r.getJSONArray("days")
                                RssRule((0 until days.length()).map { d -> days.getInt(d) }.toSet(), r.getInt("start"), r.getInt("end"))
                            },
                    )
                }.getOrNull()
            }
    }
}
