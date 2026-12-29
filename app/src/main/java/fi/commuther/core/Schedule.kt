package fi.commuther.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** The next day and time window on which this commute is ridden, including one still open now. */
fun nextWindow(commute: Commute, now: ZonedDateTime): DatedWindow? {
    val today = now.toLocalDate()
    val minute = now.hour * 60 + now.minute
    val candidates = if (commute.recurring) {
        (0L..7L).map { today.plusDays(it) }
            .filter { it.dayOfWeek.value in commute.days }
            .map { DatedWindow(it, commute.windowStart, commute.windowEnd) }
    } else {
        commute.dates.sortedWith(compareBy<DatedWindow> { it.date }.thenBy { it.start })
    }
    return candidates.firstOrNull { it.date > today || (it.date == today && it.end >= minute) }
}

fun toInstant(date: LocalDate, minute: Int, zone: ZoneId): Instant =
    ZonedDateTime.of(date, LocalTime.of(minute / 60, minute % 60), zone).toInstant()

/** Departure times every [stepMin] minutes; times already passed today are left out. */
fun departures(window: DatedWindow, now: ZonedDateTime, stepMin: Int = 10): List<Instant> {
    val all = (window.start..window.end step stepMin).map { toInstant(window.date, it, now.zone) }
    val earliest = now.toInstant().minusSeconds(stepMin * 60L - 1)
    return all.filter { it >= earliest }.ifEmpty { all.takeLast(1) }
}

fun formatMinutes(minute: Int): String = "%d:%02d".format(minute / 60, minute % 60)
