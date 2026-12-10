package com.classroom32.app.domain.school

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** The user's own attendance register: the days they checked in at morning assembly. */
object Attendance {
    fun parse(csv: String): Set<LocalDate> =
        csv.split(',').mapNotNull { runCatching { LocalDate.parse(it.trim()) }.getOrNull() }.toSet()

    fun serialize(days: Set<LocalDate>, keep: Int = 400): String = days.sorted().takeLast(keep).joinToString(",")

    /** Consecutive days present, ending today, or ending yesterday if today is not marked yet. */
    fun streak(days: Set<LocalDate>, today: LocalDate): Int {
        var d = if (today in days) today else today.minusDays(1)
        var n = 0
        while (d in days) {
            n++
            d = d.minusDays(1)
        }
        return n
    }

    /** Share of days present since [from], or null when there is nothing to divide by. */
    fun percent(days: Set<LocalDate>, from: LocalDate, today: LocalDate): Double? {
        val total = ChronoUnit.DAYS.between(from, today) + 1
        if (total <= 0) return null
        val present = days.count { !it.isBefore(from) && !it.isAfter(today) }
        return present.toDouble() / total
    }
}

/** Minutes per ISO weekday (1 Monday to 7 Sunday) that are already taken by school, work or other duties. */
object BusyTime {
    fun parse(s: String): Map<Int, Int> =
        s.split(',').mapNotNull {
            val parts = it.split(':')
            val day = parts.getOrNull(0)?.trim()?.toIntOrNull()
            val min = parts.getOrNull(1)?.trim()?.toIntOrNull()
            if (day != null && min != null && day in 1..7 && min > 0) day to min.coerceAtMost(1440) else null
        }.toMap()

    fun serialize(m: Map<Int, Int>): String =
        m.filter { it.value > 0 }.toSortedMap().entries.joinToString(",") { it.key.toString() + ":" + it.value }
}
