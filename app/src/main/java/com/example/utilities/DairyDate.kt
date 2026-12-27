package com.example.utilities

import com.example.models.UserSettings
import com.example.models.WeekStartDay
import java.util.Calendar
import java.util.Collections

data class CycleSlot(
    val index: Int, // 1-based within month (Period 1, Period 2, Period 3...)
    val name: String,
    val start: DairyDate,
    val end: DairyDate,
    val periodKey: String,
    val recurringCycleId: String
)

/**
 * Timezone-immune Gregorian calendar date for dairy accounting.
 * Uses pure integer year/month/day & Julian Day Number arithmetic so week/month/custom
 * boundaries NEVER shift across timezones or DST transitions.
 *
 * Performance optimized: zero String.format / regex allocations on hot paths and
 * bounded LRU caches for ISO parsing and display formatting across pure JVM & Android.
 */
data class DairyDate(
    val year: Int,
    val month: Int, // 1..12
    val day: Int    // 1..31
) : Comparable<DairyDate> {

    override fun compareTo(other: DairyDate): Int {
        if (year != other.year) return year.compareTo(other.year)
        if (month != other.month) return month.compareTo(other.month)
        return day.compareTo(other.day)
    }

    /** ISO-8601 date-only key stored in Firestore: yyyy-MM-dd */
    fun toIsoString(): String = buildString(10) {
        append4(year)
        append('-')
        append2(month)
        append('-')
        append2(day)
    }

    /** Default Indian dairy display format: DD MMM YYYY (e.g. 07 Dec 2026) */
    fun toDisplayString(): String = buildString(11) {
        append2(day)
        append(' ')
        append(SHORT_MONTHS[month - 1])
        append(' ')
        append4(year)
    }

    /** Full readable month format: 07 December 2026 */
    fun toFullDisplayString(): String = buildString(20) {
        append2(day)
        append(' ')
        append(FULL_MONTHS[month - 1])
        append(' ')
        append4(year)
    }

    /** Short day + month format: 07 Dec */
    fun toShortDayMonth(): String = buildString(6) {
        append2(day)
        append(' ')
        append(SHORT_MONTHS[month - 1])
    }

    /** Month and Year header: December 2026 */
    fun toMonthYearString(): String = "${FULL_MONTHS[month - 1]} $year"

    /** Short Month and Year: Dec 2026 */
    fun toShortMonthYear(): String = "${SHORT_MONTHS[month - 1]} $year"

    /** Month key: yyyy-MM */
    fun toYearMonthKey(): String = buildString(7) {
        append4(year)
        append('-')
        append2(month)
    }

    /** ISO day of week: 1 = Monday .. 7 = Sunday */
    fun isoDayOfWeek(): Int {
        val jdn = toJulianDayNumber()
        return (jdn % 7) + 1
    }

    fun shortWeekdayName(): String = SHORT_WEEKDAYS[isoDayOfWeek() - 1]

    fun plusDays(days: Int): DairyDate = fromJulianDayNumber(toJulianDayNumber() + days)

    fun minusDays(days: Int): DairyDate = plusDays(-days)

    fun daysUntil(other: DairyDate): Int = other.toJulianDayNumber() - this.toJulianDayNumber()

    fun startOfMonth(): DairyDate = DairyDate(year, month, 1)

    fun endOfMonth(): DairyDate = DairyDate(year, month, daysInMonth(year, month))

    fun plusMonths(monthsToAdd: Int): DairyDate {
        val totalMonths = (year * 12 + (month - 1)) + monthsToAdd
        val newYear = Math.floorDiv(totalMonths, 12)
        val newMonth = Math.floorMod(totalMonths, 12) + 1
        val newDay = day.coerceAtMost(daysInMonth(newYear, newMonth))
        return DairyDate(newYear, newMonth, newDay)
    }

    fun startOfWeek(weekStartDay: WeekStartDay = WeekStartDay.MONDAY): DairyDate {
        val diff = Math.floorMod(isoDayOfWeek() - weekStartDay.isoDayOfWeek, 7)
        return minusDays(diff)
    }

    fun endOfWeek(weekStartDay: WeekStartDay = WeekStartDay.MONDAY): DairyDate =
        startOfWeek(weekStartDay).plusDays(6)

    fun toUtcMidnightMillis(): Long {
        val epochJdn = EPOCH_JDN
        return (toJulianDayNumber() - epochJdn).toLong() * 86_400_000L
    }

    fun toJulianDayNumber(): Int {
        val a = (14 - month) / 12
        val y = year + 4800 - a
        val m = month + 12 * a - 3
        return day + (153 * m + 2) / 5 + 365 * y + y / 4 - y / 100 + y / 400 - 32045
    }

    companion object {
        private val SHORT_MONTHS = arrayOf(
            "Jan", "Feb", "Mar", "Apr", "May", "Jun",
            "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
        )
        private val FULL_MONTHS = arrayOf(
            "January", "February", "March", "April", "May", "June",
            "July", "August", "September", "October", "November", "December"
        )
        private val SHORT_WEEKDAYS = arrayOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        private const val EPOCH_JDN = 2440588 // 1970-01-01
        private const val CACHE_LIMIT = 1024

        private val parsedIsoCache: MutableMap<String, DairyDate> =
            Collections.synchronizedMap(object : LinkedHashMap<String, DairyDate>(256, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DairyDate>?): Boolean =
                    size > CACHE_LIMIT
            })

        private val displayIsoCache: MutableMap<String, String> =
            Collections.synchronizedMap(object : LinkedHashMap<String, String>(256, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
                    size > CACHE_LIMIT
            })

        private val fullDisplayIsoCache: MutableMap<String, String> =
            Collections.synchronizedMap(object : LinkedHashMap<String, String>(256, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
                    size > CACHE_LIMIT
            })

        private val shortDayMonthIsoCache: MutableMap<String, String> =
            Collections.synchronizedMap(object : LinkedHashMap<String, String>(256, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
                    size > CACHE_LIMIT
            })

        private fun StringBuilder.append2(value: Int) {
            if (value < 10) append('0')
            append(value)
        }

        private fun StringBuilder.append4(value: Int) {
            when {
                value < 10 -> append("000")
                value < 100 -> append("00")
                value < 1000 -> append('0')
            }
            append(value)
        }

        private fun parseDigitBlock(s: String, start: Int, len: Int): Int {
            var acc = 0
            for (i in start until start + len) {
                val c = s[i]
                if (c < '0' || c > '9') return -1
                acc = acc * 10 + (c - '0')
            }
            return acc
        }

        fun today(): DairyDate {
            val cal = Calendar.getInstance()
            return DairyDate(
                year = cal.get(Calendar.YEAR),
                month = cal.get(Calendar.MONTH) + 1,
                day = cal.get(Calendar.DAY_OF_MONTH)
            )
        }

        fun fromUtcMillis(millis: Long): DairyDate {
            val days = Math.floorDiv(millis, 86_400_000L).toInt()
            return fromJulianDayNumber(EPOCH_JDN + days)
        }

        /**
         * Fast allocation-minimal parser for yyyy-MM-dd with bounded LRU cache.
         */
        fun parseIso(iso: String): DairyDate? {
            if (iso.isEmpty()) return null
            val key = if (iso.length == 10 && iso[4] == '-' && iso[7] == '-') iso else iso.trim()
            parsedIsoCache[key]?.let { return it }
            if (key.length != 10 || key[4] != '-' || key[7] != '-') return null
            val y = parseDigitBlock(key, 0, 4)
            val m = parseDigitBlock(key, 5, 2)
            val d = parseDigitBlock(key, 8, 2)
            if (y < 0 || m !in 1..12 || d !in 1..daysInMonth(y, m)) return null
            val parsed = DairyDate(y, m, d)
            parsedIsoCache[key] = parsed
            return parsed
        }

        /** Cached DD MMM YYYY formatting directly from ISO yyyy-MM-dd string. */
        fun formatIsoDisplay(iso: String): String {
            displayIsoCache[iso]?.let { return it }
            val parsed = parseIso(iso) ?: return iso
            val formatted = parsed.toDisplayString()
            displayIsoCache[iso] = formatted
            return formatted
        }

        /** Cached DD MMMM YYYY formatting directly from ISO yyyy-MM-dd string. */
        fun formatIsoFullDisplay(iso: String): String {
            fullDisplayIsoCache[iso]?.let { return it }
            val parsed = parseIso(iso) ?: return iso
            val formatted = parsed.toFullDisplayString()
            fullDisplayIsoCache[iso] = formatted
            return formatted
        }

        /** Cached DD MMM formatting directly from ISO yyyy-MM-dd string. */
        fun formatIsoShortDayMonth(iso: String): String {
            shortDayMonthIsoCache[iso]?.let { return it }
            val parsed = parseIso(iso) ?: return iso
            val formatted = parsed.toShortDayMonth()
            shortDayMonthIsoCache[iso] = formatted
            return formatted
        }

        fun isLeapYear(year: Int): Boolean =
            (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)

        fun daysInMonth(year: Int, month: Int): Int = when (month) {
            1, 3, 5, 7, 8, 10, 12 -> 31
            4, 6, 9, 11 -> 30
            2 -> if (isLeapYear(year)) 29 else 28
            else -> 30
        }

        fun fromJulianDayNumber(jdn: Int): DairyDate {
            val a = jdn + 32044
            val b = (4 * a + 3) / 146097
            val c = a - (146097 * b) / 4
            val d = (4 * c + 3) / 1461
            val e = c - (1461 * d) / 4
            val m = (5 * e + 2) / 153
            val day = e - (153 * m + 2) / 5 + 1
            val month = m + 3 - 12 * (m / 10)
            val year = 100 * b + d - 4800 + m / 10
            return DairyDate(year, month, day)
        }

        fun buildCustomPeriodKey(startIso: String, endIso: String): String =
            "CUSTOM:$startIso:$endIso"

        fun formatWeekRange(start: DairyDate, end: DairyDate): String {
            return if (start.month == end.month && start.year == end.year) {
                buildString(18) {
                    append2(start.day)
                    append('–')
                    append2(end.day)
                    append(' ')
                    append(SHORT_MONTHS[start.month - 1])
                    append(' ')
                    append4(start.year)
                }
            } else if (start.year == end.year) {
                "${start.toShortDayMonth()} – ${end.toDisplayString()}"
            } else {
                "${start.toDisplayString()} – ${end.toDisplayString()}"
            }
        }

        fun formatDateRange(start: DairyDate, end: DairyDate): String = formatWeekRange(start, end)

        /**
         * Generates non-overlapping recurring settlement periods for [year]/[month].
         * Default cut-offs [10, 20] produce: 1–10, 11–20, 21–last day of month (28/29/30/31).
         */
        fun generateCyclePeriodsForMonth(
            year: Int,
            month: Int,
            cutOffEndDays: List<Int> = listOf(10, 20),
            recurringCycleId: String = UserSettings.DEFAULT_TEN_DAY_CYCLE_ID
        ): List<CycleSlot> {
            val lastDay = daysInMonth(year, month)
            val cleanCutOffs = cutOffEndDays
                .filter { it in 1 until lastDay }
                .distinct()
                .sorted()
                .ifEmpty { listOf(10, 20).filter { it < lastDay } }

            val boundaries = cleanCutOffs + lastDay
            val slots = ArrayList<CycleSlot>(boundaries.size)
            var currentStartDay = 1
            boundaries.forEachIndexed { idx, endDay ->
                if (currentStartDay <= endDay) {
                    val startDate = DairyDate(year, month, currentStartDay)
                    val endDate = DairyDate(year, month, endDay)
                    val periodIndex = idx + 1
                    slots.add(
                        CycleSlot(
                            index = periodIndex,
                            name = "Period $periodIndex",
                            start = startDate,
                            end = endDate,
                            periodKey = buildCustomPeriodKey(startDate.toIsoString(), endDate.toIsoString()),
                            recurringCycleId = recurringCycleId
                        )
                    )
                    currentStartDay = endDay + 1
                }
            }
            return slots
        }

        /** Finds the recurring cycle slot containing [date]. */
        fun cycleSlotContaining(
            date: DairyDate,
            cutOffEndDays: List<Int> = listOf(10, 20),
            recurringCycleId: String = UserSettings.DEFAULT_TEN_DAY_CYCLE_ID
        ): CycleSlot {
            val slots = generateCyclePeriodsForMonth(date.year, date.month, cutOffEndDays, recurringCycleId)
            return slots.firstOrNull { date >= it.start && date <= it.end } ?: slots.last()
        }

        /** Steps one settlement period backward across month and year boundaries. */
        fun previousCycleSlot(
            current: CycleSlot,
            cutOffEndDays: List<Int> = listOf(10, 20),
            recurringCycleId: String = UserSettings.DEFAULT_TEN_DAY_CYCLE_ID
        ): CycleSlot {
            val prevDay = current.start.minusDays(1)
            return cycleSlotContaining(prevDay, cutOffEndDays, recurringCycleId)
        }

        /** Steps one settlement period forward across month and year boundaries. */
        fun nextCycleSlot(
            current: CycleSlot,
            cutOffEndDays: List<Int> = listOf(10, 20),
            recurringCycleId: String = UserSettings.DEFAULT_TEN_DAY_CYCLE_ID
        ): CycleSlot {
            val nextDay = current.end.plusDays(1)
            return cycleSlotContaining(nextDay, cutOffEndDays, recurringCycleId)
        }
    }
}
