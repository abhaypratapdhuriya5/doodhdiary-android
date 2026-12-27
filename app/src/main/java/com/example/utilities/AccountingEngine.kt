package com.example.utilities

import androidx.compose.runtime.Immutable
import com.example.models.CustomPeriod
import com.example.models.MilkEntry
import com.example.models.PaymentAllocation
import com.example.models.PaymentRecord
import com.example.models.PaymentStatus
import com.example.models.PeriodType
import com.example.models.UserSettings
import com.example.models.WeekStartDay
import java.util.Collections

@Immutable
data class DailyMilkGroup(
    val date: String,
    val entries: List<MilkEntry>,
    val totalMilkMl: Long,
    val totalEarningsPaise: Long
)

@Immutable
data class PeriodSummary(
    val periodType: PeriodType,
    val periodStart: DairyDate,
    val periodEnd: DairyDate,
    val label: String,
    val totalMilkMl: Long,
    val totalEarningsPaise: Long,
    /** Payment explicitly allocated to settle THIS period's milk deliveries. */
    val paymentForPeriodPaise: Long,
    /** Physical money received during these calendar dates (regardless of which period it settles). */
    val actualCashReceivedInPeriodPaise: Long,
    /** Never negative: max(0, totalEarnings - paymentForPeriod). */
    val outstandingPaise: Long,
    /** Excess credit if allocated payments > earnings: max(0, paymentForPeriod - totalEarnings). */
    val advanceCreditPaise: Long,
    val status: PaymentStatus,
    val entriesInPeriod: List<MilkEntry>,
    val allocationsForPeriod: List<PaymentAllocation>,
    val cashPaymentsInPeriod: List<PaymentRecord>,
    val periodKey: String = "${periodType.name}:${periodStart.toIsoString()}:${periodEnd.toIsoString()}",
    val periodName: String = label,
    val savedPeriodId: String? = null,
    val recurringCycleId: String = ""
)

@Immutable
data class SuggestedSplit(
    val periodType: PeriodType,
    val periodStart: DairyDate,
    val periodEnd: DairyDate,
    val periodName: String,
    val periodKey: String,
    val recurringCycleId: String,
    val pendingPaise: Long,
    val suggestedAmountPaise: Long
)

@Immutable
data class ChartPoint(
    val label: String,
    val isoKey: String,
    val milkMl: Long,
    val earningsPaise: Long
)

@Immutable
data class ReportAnalytics(
    val startDate: DairyDate,
    val endDate: DairyDate,
    val totalMilkMl: Long,
    val totalEarningsPaise: Long,
    /** Physical cash received whose paymentDate is in [startDate..endDate]. */
    val totalPaymentsReceivedPaise: Long,
    /** Amount explicitly allocated to settle milk deliveries in [startDate..endDate]. */
    val totalAllocatedForRangePaise: Long,
    val totalOutstandingPaise: Long,
    val totalAdvanceCreditPaise: Long,
    val averageMlPerDay: Long,
    val activeDeliveryDays: Int,
    val weightedAverageRatePaise: Long,
    val highestEarningDay: DailyMilkGroup?,
    val highestMilkDay: DailyMilkGroup?,
    val weeklyTrend: List<ChartPoint>,
    val monthlyTrend: List<ChartPoint>,
    val filteredEntries: List<MilkEntry>,
    /** Payments physically received in [startDate..endDate]. */
    val filteredPayments: List<PaymentRecord>,
    /** Deduplicated payments either received in range OR allocated to settle range. */
    val relevantPaymentsForStatement: List<PaymentRecord> = filteredPayments,
    val allocationsForRange: List<PaymentAllocation> = emptyList()
)

/**
 * Bounded, version-invalidated LRU cache for computed PeriodSummary values so tab switching
 * and period toggling reuse already calculated summaries without ever going stale.
 */
class PeriodSummaryCache(private val maxEntries: Int = 64) {
    private var activeDataVersion: Long = -1L
    private val map: MutableMap<String, PeriodSummary> =
        Collections.synchronizedMap(object : LinkedHashMap<String, PeriodSummary>(32, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, PeriodSummary>?): Boolean =
                size > maxEntries
        })

    @Synchronized
    fun getOrCompute(dataVersion: Long, cacheKey: String, compute: () -> PeriodSummary): PeriodSummary {
        if (activeDataVersion != dataVersion) {
            map.clear()
            activeDataVersion = dataVersion
        }
        map[cacheKey]?.let { return it }
        return compute().also { map[cacheKey] = it }
    }

    @Synchronized
    fun clear() {
        map.clear()
        activeDataVersion = -1L
    }
}

/**
 * Pure, deterministic dairy accounting engine.
 * Every daily, weekly, monthly, 10-day, and custom date-to-date total is derived strictly
 * from underlying milk entries, payments, and payment allocations using integer paise/mL.
 *
 * Performance optimized: single-pass accumulators, pre-indexed month/payment lookups,
 * and O(N) chart bucketing so 10,000+ entries compute in milliseconds off the main thread.
 */
object AccountingEngine {

    private val ENTRY_COMPARATOR = compareByDescending<MilkEntry> { it.date }
        .thenByDescending { it.createdAt?.seconds ?: 0L }

    fun groupEntriesByDate(entries: List<MilkEntry>): List<DailyMilkGroup> {
        if (entries.isEmpty()) return emptyList()
        val byDate = HashMap<String, MutableList<MilkEntry>>()
        for (i in entries.indices) {
            val e = entries[i]
            byDate.getOrPut(e.date) { ArrayList(2) }.add(e)
        }
        val sortedDates = byDate.keys.sortedDescending()
        val result = ArrayList<DailyMilkGroup>(sortedDates.size)
        for (date in sortedDates) {
            val list = byDate[date]!!
            if (list.size > 1) {
                list.sortByDescending { it.createdAt?.seconds ?: 0L }
            }
            var milkSum = 0L
            var earnSum = 0L
            for (j in list.indices) {
                milkSum += list[j].quantityMl
                earnSum += list[j].amountPaise
            }
            result.add(
                DailyMilkGroup(
                    date = date,
                    entries = list,
                    totalMilkMl = milkSum,
                    totalEarningsPaise = earnSum
                )
            )
        }
        return result
    }

    fun resolvePaymentStatus(
        earningsPaise: Long,
        allocatedPaise: Long,
        entryCount: Int = -1
    ): PaymentStatus {
        return when {
            allocatedPaise > earningsPaise -> PaymentStatus.ADVANCE_CREDIT
            entryCount == 0 && allocatedPaise == 0L -> PaymentStatus.NO_MILK_RECORDS
            earningsPaise == 0L && allocatedPaise == 0L -> PaymentStatus.NO_MILK_RECORDS
            allocatedPaise <= 0L -> PaymentStatus.NOT_RECEIVED
            allocatedPaise < earningsPaise -> PaymentStatus.PARTIALLY_PAID
            else -> PaymentStatus.FULLY_PAID
        }
    }

    /**
     * Calculates complete summary for ANY inclusive date range [startDate..endDate] in CUSTOM mode.
     * Strictly separates delivery dates (earnings), period allocations (paid/pending),
     * and actual payment receipt dates (cash received during the calendar range).
     */
    fun calculateCustomRangeSummary(
        startDate: DairyDate,
        endDate: DairyDate,
        milkEntries: List<MilkEntry>,
        payments: List<PaymentRecord>,
        allocations: List<PaymentAllocation>,
        periodName: String = "",
        savedPeriodId: String? = null,
        recurringCycleId: String = ""
    ): PeriodSummary {
        val validPaymentIds = HashSet<String>(payments.size * 2)
        for (i in payments.indices) validPaymentIds.add(payments[i].paymentId)
        return calculateCustomRangeSummaryIndexed(
            startDate = startDate,
            endDate = endDate,
            milkEntries = milkEntries,
            payments = payments,
            allocations = allocations,
            validPaymentIds = validPaymentIds,
            periodName = periodName,
            savedPeriodId = savedPeriodId,
            recurringCycleId = recurringCycleId
        )
    }

    private fun calculateCustomRangeSummaryIndexed(
        startDate: DairyDate,
        endDate: DairyDate,
        milkEntries: List<MilkEntry>,
        payments: List<PaymentRecord>,
        allocations: List<PaymentAllocation>,
        validPaymentIds: Set<String>,
        periodName: String = "",
        savedPeriodId: String? = null,
        recurringCycleId: String = ""
    ): PeriodSummary {
        val safeStart = minOf(startDate, endDate)
        val safeEnd = maxOf(startDate, endDate)
        val startIso = safeStart.toIsoString()
        val endIso = safeEnd.toIsoString()
        val periodKey = DairyDate.buildCustomPeriodKey(startIso, endIso)
        val rangeLabel = DairyDate.formatDateRange(safeStart, safeEnd)
        val displayLabel = if (periodName.isNotBlank()) periodName else rangeLabel

        val entriesInPeriod = ArrayList<MilkEntry>()
        var totalMilkMl = 0L
        var totalEarningsPaise = 0L
        for (i in milkEntries.indices) {
            val e = milkEntries[i]
            if (e.date >= startIso && e.date <= endIso) {
                entriesInPeriod.add(e)
                totalMilkMl += e.quantityMl
                totalEarningsPaise += e.amountPaise
            }
        }
        if (entriesInPeriod.size > 1) {
            entriesInPeriod.sortWith(ENTRY_COMPARATOR)
        }

        val allocationsForPeriod = ArrayList<PaymentAllocation>()
        var paymentForPeriodPaise = 0L
        for (i in allocations.indices) {
            val alloc = allocations[i]
            if (alloc.paymentId in validPaymentIds &&
                alloc.resolvedPeriodType() == PeriodType.CUSTOM &&
                alloc.periodStart == startIso &&
                alloc.periodEnd == endIso
            ) {
                allocationsForPeriod.add(alloc)
                paymentForPeriodPaise += alloc.allocatedAmountPaise
            }
        }

        val outstandingPaise = (totalEarningsPaise - paymentForPeriodPaise).coerceAtLeast(0L)
        val advanceCreditPaise = (paymentForPeriodPaise - totalEarningsPaise).coerceAtLeast(0L)
        val status = resolvePaymentStatus(totalEarningsPaise, paymentForPeriodPaise, entriesInPeriod.size)

        val cashPaymentsInPeriod = ArrayList<PaymentRecord>()
        var actualCashReceivedInPeriodPaise = 0L
        for (i in payments.indices) {
            val p = payments[i]
            if (p.paymentDate >= startIso && p.paymentDate <= endIso) {
                cashPaymentsInPeriod.add(p)
                actualCashReceivedInPeriodPaise += p.amountPaise
            }
        }
        if (cashPaymentsInPeriod.size > 1) {
            cashPaymentsInPeriod.sortByDescending { it.paymentDate }
        }

        return PeriodSummary(
            periodType = PeriodType.CUSTOM,
            periodStart = safeStart,
            periodEnd = safeEnd,
            label = rangeLabel,
            totalMilkMl = totalMilkMl,
            totalEarningsPaise = totalEarningsPaise,
            paymentForPeriodPaise = paymentForPeriodPaise,
            actualCashReceivedInPeriodPaise = actualCashReceivedInPeriodPaise,
            outstandingPaise = outstandingPaise,
            advanceCreditPaise = advanceCreditPaise,
            status = status,
            entriesInPeriod = entriesInPeriod,
            allocationsForPeriod = allocationsForPeriod,
            cashPaymentsInPeriod = cashPaymentsInPeriod,
            periodKey = periodKey,
            periodName = displayLabel,
            savedPeriodId = savedPeriodId,
            recurringCycleId = recurringCycleId
        )
    }

    /**
     * Calculates complete weekly, monthly, or custom-cycle summary, cleanly separating:
     * 1. paymentForPeriodPaise (allocations assigned to this delivery period)
     * 2. actualCashReceivedInPeriodPaise (payments whose actual paymentDate falls in this range)
     */
    fun calculatePeriodSummary(
        periodType: PeriodType,
        anchorDate: DairyDate,
        weekStartDay: WeekStartDay,
        milkEntries: List<MilkEntry>,
        payments: List<PaymentRecord>,
        allocations: List<PaymentAllocation>,
        cutOffEndDays: List<Int> = listOf(10, 20),
        recurringCycleId: String = UserSettings.DEFAULT_TEN_DAY_CYCLE_ID
    ): PeriodSummary {
        if (periodType == PeriodType.CUSTOM) {
            val slot = DairyDate.cycleSlotContaining(anchorDate, cutOffEndDays, recurringCycleId)
            return calculateCustomRangeSummary(
                startDate = slot.start,
                endDate = slot.end,
                milkEntries = milkEntries,
                payments = payments,
                allocations = allocations,
                periodName = "${slot.name} (${DairyDate.formatDateRange(slot.start, slot.end)})",
                recurringCycleId = recurringCycleId
            )
        }

        val periodStart: DairyDate
        val periodEnd: DairyDate
        val label: String

        if (periodType == PeriodType.WEEKLY) {
            periodStart = anchorDate.startOfWeek(weekStartDay)
            periodEnd = anchorDate.endOfWeek(weekStartDay)
            label = DairyDate.formatWeekRange(periodStart, periodEnd)
        } else {
            periodStart = anchorDate.startOfMonth()
            periodEnd = anchorDate.endOfMonth()
            label = anchorDate.toMonthYearString()
        }

        val startIso = periodStart.toIsoString()
        val endIso = periodEnd.toIsoString()

        val entriesInPeriod = ArrayList<MilkEntry>()
        var totalMilkMl = 0L
        var totalEarningsPaise = 0L
        for (i in milkEntries.indices) {
            val e = milkEntries[i]
            if (e.date >= startIso && e.date <= endIso) {
                entriesInPeriod.add(e)
                totalMilkMl += e.quantityMl
                totalEarningsPaise += e.amountPaise
            }
        }
        if (entriesInPeriod.size > 1) {
            entriesInPeriod.sortByDescending { it.date }
        }

        val validPaymentIds = HashSet<String>(payments.size * 2)
        for (i in payments.indices) validPaymentIds.add(payments[i].paymentId)

        val allocationsForPeriod = ArrayList<PaymentAllocation>()
        var paymentForPeriodPaise = 0L
        for (i in allocations.indices) {
            val alloc = allocations[i]
            if (alloc.paymentId !in validPaymentIds) continue
            val allocType = alloc.resolvedPeriodType()
            val matches = when (periodType) {
                PeriodType.WEEKLY ->
                    allocType == PeriodType.WEEKLY &&
                        alloc.periodStart == startIso &&
                        alloc.periodEnd == endIso
                PeriodType.MONTHLY ->
                    (allocType == PeriodType.MONTHLY &&
                        alloc.periodStart == startIso &&
                        alloc.periodEnd == endIso) ||
                        (allocType == PeriodType.WEEKLY &&
                            alloc.periodStart >= startIso &&
                            alloc.periodStart <= endIso) ||
                        (allocType == PeriodType.CUSTOM &&
                            alloc.periodStart >= startIso &&
                            alloc.periodEnd <= endIso)
                PeriodType.CUSTOM -> false
            }
            if (matches) {
                allocationsForPeriod.add(alloc)
                paymentForPeriodPaise += alloc.allocatedAmountPaise
            }
        }

        val outstandingPaise = (totalEarningsPaise - paymentForPeriodPaise).coerceAtLeast(0L)
        val advanceCreditPaise = (paymentForPeriodPaise - totalEarningsPaise).coerceAtLeast(0L)
        val status = resolvePaymentStatus(totalEarningsPaise, paymentForPeriodPaise, entriesInPeriod.size)

        val cashPaymentsInPeriod = ArrayList<PaymentRecord>()
        var actualCashReceivedInPeriodPaise = 0L
        for (i in payments.indices) {
            val p = payments[i]
            if (p.paymentDate >= startIso && p.paymentDate <= endIso) {
                cashPaymentsInPeriod.add(p)
                actualCashReceivedInPeriodPaise += p.amountPaise
            }
        }
        if (cashPaymentsInPeriod.size > 1) {
            cashPaymentsInPeriod.sortByDescending { it.paymentDate }
        }

        return PeriodSummary(
            periodType = periodType,
            periodStart = periodStart,
            periodEnd = periodEnd,
            label = label,
            totalMilkMl = totalMilkMl,
            totalEarningsPaise = totalEarningsPaise,
            paymentForPeriodPaise = paymentForPeriodPaise,
            actualCashReceivedInPeriodPaise = actualCashReceivedInPeriodPaise,
            outstandingPaise = outstandingPaise,
            advanceCreditPaise = advanceCreditPaise,
            status = status,
            entriesInPeriod = entriesInPeriod,
            allocationsForPeriod = allocationsForPeriod,
            cashPaymentsInPeriod = cashPaymentsInPeriod,
            periodKey = "${periodType.name}:$startIso:$endIso",
            periodName = label
        )
    }

    /** Calculates all recurring cycle period summaries for a given month using a single indexed month slice. */
    fun calculateCycleMonthSummaries(
        year: Int,
        month: Int,
        cutOffEndDays: List<Int>,
        recurringCycleId: String,
        savedPeriods: List<CustomPeriod>,
        milkEntries: List<MilkEntry>,
        payments: List<PaymentRecord>,
        allocations: List<PaymentAllocation>
    ): List<PeriodSummary> {
        val monthPrefix = DairyDate(year, month, 1).toYearMonthKey()
        val monthMilk = milkEntries.filter { it.date.startsWith(monthPrefix) }
        val monthPayments = payments.filter { it.paymentDate.startsWith(monthPrefix) }
        val validPaymentIds = HashSet<String>(payments.size * 2)
        for (i in payments.indices) validPaymentIds.add(payments[i].paymentId)

        val savedByKey = savedPeriods.associateBy { it.resolvedPeriodKey() }
        val slots = DairyDate.generateCyclePeriodsForMonth(year, month, cutOffEndDays, recurringCycleId)
        return slots.map { slot ->
            val saved = savedByKey[slot.periodKey]
            val title = saved?.periodName?.takeIf { it.isNotBlank() } ?: slot.name
            calculateCustomRangeSummaryIndexed(
                startDate = slot.start,
                endDate = slot.end,
                milkEntries = monthMilk,
                payments = monthPayments,
                allocations = allocations,
                validPaymentIds = validPaymentIds,
                periodName = title,
                savedPeriodId = saved?.periodId,
                recurringCycleId = recurringCycleId
            )
        }
    }

    /**
     * Builds the unified period-wise custom payment history in O(N + M) using pre-indexed
     * month buckets so 10,000+ milk entries spanning multiple years never trigger O(months * N) scans.
     */
    fun buildCustomPeriodHistory(
        selectedMonthAnchor: DairyDate,
        cutOffEndDays: List<Int>,
        recurringCycleId: String,
        savedPeriods: List<CustomPeriod>,
        milkEntries: List<MilkEntry>,
        payments: List<PaymentRecord>,
        allocations: List<PaymentAllocation>,
        maxMonthsBack: Int = 24
    ): List<PeriodSummary> {
        val byKey = LinkedHashMap<String, PeriodSummary>()
        val validPaymentIds = HashSet<String>(payments.size * 2)
        for (i in payments.indices) validPaymentIds.add(payments[i].paymentId)

        // Pre-index milk & payments by yyyy-MM once
        val milkByMonth = HashMap<String, MutableList<MilkEntry>>()
        for (i in milkEntries.indices) {
            val e = milkEntries[i]
            if (e.date.length >= 7) {
                milkByMonth.getOrPut(e.date.substring(0, 7)) { ArrayList() }.add(e)
            }
        }
        val paymentsByMonth = HashMap<String, MutableList<PaymentRecord>>()
        for (i in payments.indices) {
            val p = payments[i]
            if (p.paymentDate.length >= 7) {
                paymentsByMonth.getOrPut(p.paymentDate.substring(0, 7)) { ArrayList() }.add(p)
            }
        }
        val customAllocsByKey = HashMap<String, MutableList<PaymentAllocation>>()
        for (i in allocations.indices) {
            val a = allocations[i]
            if (a.paymentId in validPaymentIds && a.resolvedPeriodType() == PeriodType.CUSTOM) {
                val key = DairyDate.buildCustomPeriodKey(a.periodStart, a.periodEnd)
                customAllocsByKey.getOrPut(key) { ArrayList() }.add(a)
            }
        }

        // 1. Saved custom settlement periods first (user's custom names take precedence)
        savedPeriods.forEach { saved ->
            val start = DairyDate.parseIso(saved.periodStart) ?: return@forEach
            val end = DairyDate.parseIso(saved.periodEnd) ?: return@forEach
            val rangeAllocs = customAllocsByKey[DairyDate.buildCustomPeriodKey(saved.periodStart, saved.periodEnd)].orEmpty()
            val summary = calculateCustomRangeSummaryIndexed(
                startDate = start,
                endDate = end,
                milkEntries = collectMonthsMilk(start, end, milkByMonth),
                payments = collectMonthsPayments(start, end, paymentsByMonth),
                allocations = rangeAllocs,
                validPaymentIds = validPaymentIds,
                periodName = saved.periodName,
                savedPeriodId = saved.periodId,
                recurringCycleId = saved.recurringCycleId
            )
            byKey[summary.periodKey] = summary
        }

        // 2. Standalone CUSTOM allocations not already covered by a saved period
        customAllocsByKey.forEach { (key, allocList) ->
            if (key !in byKey && allocList.isNotEmpty()) {
                val alloc = allocList.first()
                val start = DairyDate.parseIso(alloc.periodStart) ?: return@forEach
                val end = DairyDate.parseIso(alloc.periodEnd) ?: return@forEach
                val summary = calculateCustomRangeSummaryIndexed(
                    startDate = start,
                    endDate = end,
                    milkEntries = collectMonthsMilk(start, end, milkByMonth),
                    payments = collectMonthsPayments(start, end, paymentsByMonth),
                    allocations = allocList,
                    validPaymentIds = validPaymentIds,
                    periodName = alloc.periodName.ifBlank { DairyDate.formatDateRange(start, end) },
                    recurringCycleId = alloc.recurringCycleId
                )
                byKey[key] = summary
            }
        }

        // 3. Generated recurring cycle slots for selected month + previous month + recent active months (bounded)
        val monthsToInclude = linkedSetOf(
            selectedMonthAnchor.year to selectedMonthAnchor.month,
            selectedMonthAnchor.startOfMonth().plusMonths(-1).let { it.year to it.month }
        )
        milkByMonth.keys.sortedDescending().take(maxMonthsBack).forEach { ym ->
            if (ym.length == 7 && ym[4] == '-') {
                val y = ym.substring(0, 4).toIntOrNull()
                val m = ym.substring(5, 7).toIntOrNull()
                if (y != null && m != null && m in 1..12) {
                    monthsToInclude.add(y to m)
                }
            }
        }

        monthsToInclude.forEach { (y, m) ->
            val ymKey = DairyDate(y, m, 1).toYearMonthKey()
            val monthMilk = milkByMonth[ymKey].orEmpty()
            val monthPayments = paymentsByMonth[ymKey].orEmpty()
            val isSelectedMonth = y == selectedMonthAnchor.year && m == selectedMonthAnchor.month
            val slots = DairyDate.generateCyclePeriodsForMonth(y, m, cutOffEndDays, recurringCycleId)
            slots.forEach { slot ->
                if (slot.periodKey !in byKey) {
                    val slotAllocs = customAllocsByKey[slot.periodKey].orEmpty()
                    if (!isSelectedMonth && monthMilk.isEmpty() && slotAllocs.isEmpty()) return@forEach
                    val summary = calculateCustomRangeSummaryIndexed(
                        startDate = slot.start,
                        endDate = slot.end,
                        milkEntries = monthMilk,
                        payments = monthPayments,
                        allocations = slotAllocs,
                        validPaymentIds = validPaymentIds,
                        periodName = "${slot.name} • ${slot.start.toShortMonthYear()}",
                        recurringCycleId = recurringCycleId
                    )
                    if (isSelectedMonth || summary.entriesInPeriod.isNotEmpty() || summary.allocationsForPeriod.isNotEmpty()) {
                        byKey[slot.periodKey] = summary
                    }
                }
            }
        }

        return byKey.values.sortedWith(
            compareByDescending<PeriodSummary> { it.periodStart }
                .thenByDescending { it.periodEnd }
        )
    }

    private fun collectMonthsMilk(
        start: DairyDate,
        end: DairyDate,
        byMonth: Map<String, List<MilkEntry>>
    ): List<MilkEntry> {
        val startYm = start.startOfMonth()
        val endYm = end.startOfMonth()
        if (startYm == endYm) return byMonth[startYm.toYearMonthKey()].orEmpty()
        val out = ArrayList<MilkEntry>()
        var cursor = startYm
        var safety = 0
        while (cursor <= endYm && safety < 120) {
            byMonth[cursor.toYearMonthKey()]?.let { out.addAll(it) }
            cursor = cursor.plusMonths(1)
            safety++
        }
        return out
    }

    private fun collectMonthsPayments(
        start: DairyDate,
        end: DairyDate,
        byMonth: Map<String, List<PaymentRecord>>
    ): List<PaymentRecord> {
        val startYm = start.startOfMonth()
        val endYm = end.startOfMonth()
        if (startYm == endYm) return byMonth[startYm.toYearMonthKey()].orEmpty()
        val out = ArrayList<PaymentRecord>()
        var cursor = startYm
        var safety = 0
        while (cursor <= endYm && safety < 120) {
            byMonth[cursor.toYearMonthKey()]?.let { out.addAll(it) }
            cursor = cursor.plusMonths(1)
            safety++
        }
        return out
    }

    /**
     * Checks whether [startIso..endIso] overlaps any saved settlement period in the same schedule.
     * Inclusive overlap condition: startA <= endB && startB <= endA.
     */
    fun findOverlappingPeriods(
        startIso: String,
        endIso: String,
        existingPeriods: List<CustomPeriod>,
        excludePeriodId: String = ""
    ): List<CustomPeriod> {
        return existingPeriods.filter { existing ->
            existing.periodId != excludePeriodId &&
                startIso <= existing.periodEnd &&
                existing.periodStart <= endIso
        }
    }

    /**
     * Validates recurring cycle boundary cut-off days (e.g. [10, 20] or [7, 14, 21]).
     * Returns null when valid, or an explanatory error message when invalid/overlapping.
     */
    fun validateCycleBoundaries(cutOffEndDays: List<Int>): String? {
        if (cutOffEndDays.isEmpty()) return "Enter at least one boundary day (e.g., 10, 20)."
        if (cutOffEndDays.size > 6) return "Maximum 6 boundary cut-offs are supported per month."
        if (cutOffEndDays.any { it !in 1..28 }) return "Boundary days must be between 1 and 28 so February works cleanly."
        for (i in 1 until cutOffEndDays.size) {
            if (cutOffEndDays[i] <= cutOffEndDays[i - 1]) {
                return "Boundary days must be strictly ascending without overlap (e.g., 10, 20)."
            }
        }
        return null
    }

    /**
     * Suggests splitting [amountPaise] across the oldest unpaid periods first.
     * Excludes allocations belonging to [excludePaymentId] when editing an existing payment.
     */
    fun suggestOldestUnpaidSplits(
        amountPaise: Long,
        targetPeriodType: PeriodType,
        anchorDate: DairyDate,
        weekStartDay: WeekStartDay,
        cutOffEndDays: List<Int>,
        recurringCycleId: String,
        savedPeriods: List<CustomPeriod>,
        milkEntries: List<MilkEntry>,
        payments: List<PaymentRecord>,
        allocations: List<PaymentAllocation>,
        excludePaymentId: String? = null
    ): List<SuggestedSplit> {
        val effectiveAllocations = if (excludePaymentId != null) {
            allocations.filter { it.paymentId != excludePaymentId }
        } else {
            allocations
        }

        val candidates: List<PeriodSummary> = when (targetPeriodType) {
            PeriodType.CUSTOM -> {
                buildCustomPeriodHistory(
                    selectedMonthAnchor = anchorDate,
                    cutOffEndDays = cutOffEndDays,
                    recurringCycleId = recurringCycleId,
                    savedPeriods = savedPeriods,
                    milkEntries = milkEntries,
                    payments = payments,
                    allocations = effectiveAllocations
                ).filter { it.outstandingPaise > 0L }
                    .sortedBy { it.periodStart }
            }
            PeriodType.WEEKLY -> {
                val weekStarts = milkEntries
                    .mapNotNull { DairyDate.parseIso(it.date)?.startOfWeek(weekStartDay) }
                    .distinct()
                    .sorted()
                weekStarts.map { ws ->
                    calculatePeriodSummary(
                        periodType = PeriodType.WEEKLY,
                        anchorDate = ws,
                        weekStartDay = weekStartDay,
                        milkEntries = milkEntries,
                        payments = payments,
                        allocations = effectiveAllocations
                    )
                }.filter { it.outstandingPaise > 0L }
            }
            PeriodType.MONTHLY -> {
                val monthStarts = milkEntries
                    .mapNotNull { DairyDate.parseIso(it.date)?.startOfMonth() }
                    .distinct()
                    .sorted()
                monthStarts.map { ms ->
                    calculatePeriodSummary(
                        periodType = PeriodType.MONTHLY,
                        anchorDate = ms,
                        weekStartDay = weekStartDay,
                        milkEntries = milkEntries,
                        payments = payments,
                        allocations = effectiveAllocations
                    )
                }.filter { it.outstandingPaise > 0L }
            }
        }

        if (candidates.isEmpty()) return emptyList()

        var remaining = amountPaise.coerceAtLeast(0L)
        return candidates.map { period ->
            val suggested = if (remaining > 0L) {
                minOf(remaining, period.outstandingPaise).also { remaining -= it }
            } else {
                0L
            }
            SuggestedSplit(
                periodType = period.periodType,
                periodStart = period.periodStart,
                periodEnd = period.periodEnd,
                periodName = period.periodName,
                periodKey = period.periodKey,
                recurringCycleId = period.recurringCycleId,
                pendingPaise = period.outstandingPaise,
                suggestedAmountPaise = suggested
            )
        }
    }

    /** Calculates total unallocated advance balance across all payments. */
    fun calculateUnallocatedAdvancePaise(
        payments: List<PaymentRecord>,
        allocations: List<PaymentAllocation>
    ): Long {
        if (payments.isEmpty()) return 0L
        val allocatedByPayment = HashMap<String, Long>(payments.size * 2)
        for (i in allocations.indices) {
            val a = allocations[i]
            allocatedByPayment[a.paymentId] = (allocatedByPayment[a.paymentId] ?: 0L) + a.allocatedAmountPaise
        }
        var total = 0L
        for (i in payments.indices) {
            val p = payments[i]
            val allocated = allocatedByPayment[p.paymentId] ?: 0L
            val diff = p.amountPaise - allocated
            if (diff > 0L) total += diff
        }
        return total
    }

    /** Overall pending payment across all recorded milk vs all payments received. */
    fun calculateOverallPendingPaise(
        milkEntries: List<MilkEntry>,
        payments: List<PaymentRecord>
    ): Long {
        var totalEarned = 0L
        for (i in milkEntries.indices) totalEarned += milkEntries[i].amountPaise
        var totalReceived = 0L
        for (i in payments.indices) totalReceived += payments[i].amountPaise
        return (totalEarned - totalReceived).coerceAtLeast(0L)
    }

    /** Single-pass O(N) daily chart points for a selected period (up to 62 points). */
    fun buildDailyChartPoints(
        periodStart: DairyDate,
        periodEnd: DairyDate,
        milkEntries: List<MilkEntry>
    ): List<ChartPoint> {
        val safeStart = minOf(periodStart, periodEnd)
        val safeEnd = maxOf(periodStart, periodEnd)
        val startIso = safeStart.toIsoString()
        val endIso = safeEnd.toIsoString()
        val totalDays = (safeStart.daysUntil(safeEnd) + 1).coerceIn(1, 62)

        val milkTotals = LongArray(totalDays)
        val earnTotals = LongArray(totalDays)
        for (i in milkEntries.indices) {
            val e = milkEntries[i]
            if (e.date >= startIso && e.date <= endIso) {
                val parsed = DairyDate.parseIso(e.date) ?: continue
                val idx = safeStart.daysUntil(parsed)
                if (idx in 0 until totalDays) {
                    milkTotals[idx] += e.quantityMl
                    earnTotals[idx] += e.amountPaise
                }
            }
        }

        val points = ArrayList<ChartPoint>(totalDays)
        for (offset in 0 until totalDays) {
            val d = safeStart.plusDays(offset)
            val label = when {
                totalDays <= 7 -> d.shortWeekdayName()
                else -> d.day.toString()
            }
            points.add(
                ChartPoint(
                    label = label,
                    isoKey = d.toIsoString(),
                    milkMl = milkTotals[offset],
                    earningsPaise = earnTotals[offset]
                )
            )
        }
        return points
    }

    /** Single-pass O(N) last N months trend chart points ending at anchorDate's month. */
    fun buildMonthlyTrendPoints(
        anchorDate: DairyDate,
        monthCount: Int,
        milkEntries: List<MilkEntry>
    ): List<ChartPoint> {
        val anchorMonth = anchorDate.startOfMonth()
        val monthDates = ArrayList<DairyDate>(monthCount)
        val monthIndexByKey = HashMap<String, Int>(monthCount * 2)
        for (i in 0 until monthCount) {
            val m = anchorMonth.plusMonths(-(monthCount - 1 - i))
            monthDates.add(m)
            monthIndexByKey[m.toYearMonthKey()] = i
        }
        val milkTotals = LongArray(monthCount)
        val earnTotals = LongArray(monthCount)
        for (i in milkEntries.indices) {
            val e = milkEntries[i]
            if (e.date.length >= 7) {
                val idx = monthIndexByKey[e.date.substring(0, 7)] ?: continue
                milkTotals[idx] += e.quantityMl
                earnTotals[idx] += e.amountPaise
            }
        }
        val points = ArrayList<ChartPoint>(monthCount)
        for (i in 0 until monthCount) {
            val m = monthDates[i]
            points.add(
                ChartPoint(
                    label = m.toShortMonthYear().substringBefore(' '),
                    isoKey = m.toYearMonthKey(),
                    milkMl = milkTotals[i],
                    earningsPaise = earnTotals[i]
                )
            )
        }
        return points
    }

    /** Single-pass O(N) last N weeks trend chart points ending at anchorDate's week. */
    fun buildWeeklyTrendPoints(
        anchorDate: DairyDate,
        weekStartDay: WeekStartDay,
        weekCount: Int,
        milkEntries: List<MilkEntry>
    ): List<ChartPoint> {
        val currentStart = anchorDate.startOfWeek(weekStartDay)
        val earliestStart = currentStart.minusDays((weekCount - 1) * 7)
        val earliestIso = earliestStart.toIsoString()
        val latestIso = currentStart.plusDays(6).toIsoString()

        val milkTotals = LongArray(weekCount)
        val earnTotals = LongArray(weekCount)
        for (i in milkEntries.indices) {
            val e = milkEntries[i]
            if (e.date >= earliestIso && e.date <= latestIso) {
                val parsed = DairyDate.parseIso(e.date) ?: continue
                val bucket = earliestStart.daysUntil(parsed) / 7
                if (bucket in 0 until weekCount) {
                    milkTotals[bucket] += e.quantityMl
                    earnTotals[bucket] += e.amountPaise
                }
            }
        }

        val points = ArrayList<ChartPoint>(weekCount)
        for (i in 0 until weekCount) {
            val wStart = earliestStart.plusDays(i * 7)
            points.add(
                ChartPoint(
                    label = wStart.toShortDayMonth(),
                    isoKey = wStart.toIsoString(),
                    milkMl = milkTotals[i],
                    earningsPaise = earnTotals[i]
                )
            )
        }
        return points
    }

    /** Generates full analytics for Reports screen and custom date-range PDF/CSV exports without double-counting. */
    fun buildReportAnalytics(
        startDate: DairyDate,
        endDate: DairyDate,
        weekStartDay: WeekStartDay,
        milkEntries: List<MilkEntry>,
        payments: List<PaymentRecord>,
        allocations: List<PaymentAllocation>
    ): ReportAnalytics {
        val safeStart = minOf(startDate, endDate)
        val safeEnd = maxOf(startDate, endDate)
        val startIso = safeStart.toIsoString()
        val endIso = safeEnd.toIsoString()

        val filteredEntries = ArrayList<MilkEntry>()
        var totalMilkMl = 0L
        var totalEarningsPaise = 0L
        for (i in milkEntries.indices) {
            val e = milkEntries[i]
            if (e.date >= startIso && e.date <= endIso) {
                filteredEntries.add(e)
                totalMilkMl += e.quantityMl
                totalEarningsPaise += e.amountPaise
            }
        }
        if (filteredEntries.size > 1) {
            filteredEntries.sortByDescending { it.date }
        }

        val filteredPayments = ArrayList<PaymentRecord>()
        var totalPaymentsReceivedPaise = 0L
        val validPaymentsById = HashMap<String, PaymentRecord>(payments.size * 2)
        for (i in payments.indices) {
            val p = payments[i]
            validPaymentsById[p.paymentId] = p
            if (p.paymentDate >= startIso && p.paymentDate <= endIso) {
                filteredPayments.add(p)
                totalPaymentsReceivedPaise += p.amountPaise
            }
        }
        if (filteredPayments.size > 1) {
            filteredPayments.sortByDescending { it.paymentDate }
        }

        val seenAllocKeys = HashSet<String>()
        val allocationsForRange = ArrayList<PaymentAllocation>()
        var allocatedForRange = 0L
        for (i in allocations.indices) {
            val alloc = allocations[i]
            if (alloc.paymentId in validPaymentsById &&
                alloc.periodStart >= startIso &&
                alloc.periodEnd <= endIso
            ) {
                val dedupKey = alloc.allocationId.ifBlank {
                    "${alloc.paymentId}:${alloc.periodStart}:${alloc.periodEnd}:${alloc.allocatedAmountPaise}"
                }
                if (seenAllocKeys.add(dedupKey)) {
                    allocationsForRange.add(alloc)
                    allocatedForRange += alloc.allocatedAmountPaise
                }
            }
        }

        val totalOutstandingPaise = (totalEarningsPaise - allocatedForRange).coerceAtLeast(0L)
        val totalAdvanceCreditPaise = (allocatedForRange - totalEarningsPaise).coerceAtLeast(0L)

        val relevantPaymentIds = LinkedHashSet<String>()
        for (i in filteredPayments.indices) relevantPaymentIds.add(filteredPayments[i].paymentId)
        for (i in allocationsForRange.indices) relevantPaymentIds.add(allocationsForRange[i].paymentId)
        val relevantPaymentsForStatement = relevantPaymentIds
            .mapNotNull { validPaymentsById[it] }
            .sortedBy { it.paymentDate }

        val dailyGroups = groupEntriesByDate(filteredEntries)
        val activeDays = dailyGroups.size
        val averageMlPerDay = MoneyMath.calculateAverageMlPerDay(totalMilkMl, activeDays)
        val weightedAvgRate = MoneyMath.calculateWeightedAverageRatePaise(totalEarningsPaise, totalMilkMl)

        val highestEarningDay = dailyGroups.maxByOrNull { it.totalEarningsPaise }
        val highestMilkDay = dailyGroups.maxByOrNull { it.totalMilkMl }

        return ReportAnalytics(
            startDate = safeStart,
            endDate = safeEnd,
            totalMilkMl = totalMilkMl,
            totalEarningsPaise = totalEarningsPaise,
            totalPaymentsReceivedPaise = totalPaymentsReceivedPaise,
            totalAllocatedForRangePaise = allocatedForRange,
            totalOutstandingPaise = totalOutstandingPaise,
            totalAdvanceCreditPaise = totalAdvanceCreditPaise,
            averageMlPerDay = averageMlPerDay,
            activeDeliveryDays = activeDays,
            weightedAverageRatePaise = weightedAvgRate,
            highestEarningDay = highestEarningDay,
            highestMilkDay = highestMilkDay,
            weeklyTrend = buildWeeklyTrendPoints(safeEnd, weekStartDay, 6, milkEntries),
            monthlyTrend = buildMonthlyTrendPoints(safeEnd, 6, milkEntries),
            filteredEntries = filteredEntries,
            filteredPayments = filteredPayments,
            relevantPaymentsForStatement = relevantPaymentsForStatement,
            allocationsForRange = allocationsForRange
        )
    }

    /** Checks if adding a milk entry on [date] might duplicate an existing entry. */
    fun hasEntriesOnDate(date: String, milkEntries: List<MilkEntry>, excludeEntryId: String = ""): Boolean {
        for (i in milkEntries.indices) {
            val e = milkEntries[i]
            if (e.date == date && e.entryId != excludeEntryId) return true
        }
        return false
    }
}
