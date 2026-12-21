package jp.nuits.echomuse.ui

import java.time.LocalDateTime

internal data class NightSchedule(
    val start: Int = 23 * 60,
    val end: Int = 7 * 60,
    val enabled: Boolean = true
) {
    init { require(start in 0..1439 && end in 0..1439 && start != end) }

    fun isNight(minute: Int): Boolean = when {
        !enabled -> false
        start < end -> minute in start until end
        else -> minute >= start || minute < end
    }

    // A manual choice lasts until the next boundary, including after the screen resumes.
    fun period(now: LocalDateTime): Long {
        val minute = now.hour * 60 + now.minute
        val day = now.toLocalDate().toEpochDay()
        return day * 2 + when {
            minute < minOf(start, end) -> -1
            minute < maxOf(start, end) -> 0
            else -> 1
        }
    }
}
