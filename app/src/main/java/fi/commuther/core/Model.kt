package fi.commuther.core

import java.time.LocalDate

data class GeoPoint(val lat: Double, val lon: Double)

/** A saved commute. Times of day are minutes after midnight in the phone's time zone. */
data class Commute(
    val id: String,
    val name: String,
    val points: List<GeoPoint>,
    val durationMin: Int = 30,
    val recurring: Boolean = true,
    /** ISO weekdays, 1 = Monday. Used when [recurring]. */
    val days: Set<Int> = setOf(1, 2, 3, 4, 5),
    val windowStart: Int = 7 * 60,
    val windowEnd: Int = 9 * 60,
    /** One-off commutes, used when not [recurring]. */
    val dates: List<DatedWindow> = emptyList(),
    val pairedId: String? = null,
)

data class DatedWindow(val date: LocalDate, val start: Int, val end: Int)

/** Links two commutes both ways and releases any earlier partners. A null [otherId] unpairs. */
fun pair(commutes: List<Commute>, id: String, otherId: String?): List<Commute> {
    if (id == otherId) return commutes
    return commutes.map { c ->
        when {
            c.id == id -> c.copy(pairedId = otherId)
            c.id == otherId -> c.copy(pairedId = id)
            c.pairedId == id || (otherId != null && c.pairedId == otherId) -> c.copy(pairedId = null)
            else -> c
        }
    }
}
