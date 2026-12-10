package com.example.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class DailyDnsStat(
    val dateKey: String,
    val dayLabelAr: String,
    val shortDateLabel: String,
    val totalQueries: Long,
    val blockedQueries: Long,
) {
    val allowedQueries: Long
        get() = (totalQueries - blockedQueries).coerceAtLeast(0L)
}

object DailyDnsStatsHelper {

    private const val MAX_RETAINED_DAYS = 14

    fun formatDateKey(timeMs: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return sdf.format(Date(timeMs))
    }

    fun parseRawStats(rawWire: String): Map<String, Pair<Long, Long>> {
        if (rawWire.isBlank()) return emptyMap()
        val result = linkedMapOf<String, Pair<Long, Long>>()
        rawWire.split(";").forEach { entry ->
            val parts = entry.split(":")
            if (parts.size == 3) {
                val dateKey = parts[0].trim()
                val total = parts[1].toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                val blocked = parts[2].toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                if (dateKey.length == 10) {
                    result[dateKey] = maxOf(total, blocked) to blocked
                }
            }
        }
        return result
    }

    fun serializeStats(map: Map<String, Pair<Long, Long>>): String {
        return map.entries
            .sortedBy { it.key }
            .joinToString(";") { (date, counts) ->
                "${date}:${counts.first}:${counts.second}"
            }
    }

    fun mergeDailyDelta(
        rawWire: String,
        dateKey: String,
        totalDelta: Long,
        blockedDelta: Long,
        referenceTimeMs: Long = System.currentTimeMillis(),
    ): String {
        val currentMap = parseRawStats(rawWire).toMutableMap()
        val existing = currentMap[dateKey] ?: (0L to 0L)
        val safeBlockedDelta = blockedDelta.coerceAtLeast(0L)
        val safeTotalDelta = maxOf(totalDelta.coerceAtLeast(0L), safeBlockedDelta)
        val nextBlocked = existing.second + safeBlockedDelta
        val nextTotal = maxOf(existing.first + safeTotalDelta, nextBlocked)
        currentMap[dateKey] = nextTotal to nextBlocked

        // Prune entries older than MAX_RETAINED_DAYS to keep DataStore compact
        val cutoffCal = Calendar.getInstance().apply {
            timeInMillis = referenceTimeMs
            add(Calendar.DAY_OF_YEAR, -MAX_RETAINED_DAYS)
        }
        val cutoffKey = formatDateKey(cutoffCal.timeInMillis)
        val pruned = currentMap.filterKeys { it >= cutoffKey }
        return serializeStats(pruned)
    }

    fun buildLast7Days(
        rawWire: String,
        referenceTimeMs: Long = System.currentTimeMillis(),
    ): List<DailyDnsStat> {
        val parsed = parseRawStats(rawWire)
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val shortFormat = SimpleDateFormat("d/M", Locale.US)

        return (6 downTo 0).map { daysAgo ->
            val cal = Calendar.getInstance().apply {
                timeInMillis = referenceTimeMs
                add(Calendar.DAY_OF_YEAR, -daysAgo)
            }
            val key = dateFormat.format(cal.time)
            val shortDate = shortFormat.format(cal.time)
            val counts = parsed[key] ?: (0L to 0L)
            val label = when (daysAgo) {
                0 -> "اليوم"
                1 -> "أمس"
                else -> arabicWeekdayName(cal.get(Calendar.DAY_OF_WEEK))
            }
            DailyDnsStat(
                dateKey = key,
                dayLabelAr = label,
                shortDateLabel = shortDate,
                totalQueries = counts.first,
                blockedQueries = counts.second,
            )
        }
    }

    private fun arabicWeekdayName(dayOfWeek: Int): String = when (dayOfWeek) {
        Calendar.SATURDAY -> "السبت"
        Calendar.SUNDAY -> "الأحد"
        Calendar.MONDAY -> "الإثنين"
        Calendar.TUESDAY -> "الثلاثاء"
        Calendar.WEDNESDAY -> "الأربعاء"
        Calendar.THURSDAY -> "الخميس"
        Calendar.FRIDAY -> "الجمعة"
        else -> ""
    }
}
