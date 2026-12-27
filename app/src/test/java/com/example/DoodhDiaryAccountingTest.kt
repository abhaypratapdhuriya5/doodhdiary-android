package com.example

import com.example.models.AppLanguage
import com.example.models.MilkEntry
import com.example.models.PaymentAllocation
import com.example.models.PaymentRecord
import com.example.models.PaymentStatus
import com.example.models.PeriodType
import com.example.models.WeekStartDay
import com.example.utilities.AccountingEngine
import com.example.utilities.DairyDate
import com.example.utilities.ExportManager
import com.example.utilities.MoneyMath
import com.example.utilities.stringsFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Comprehensive unit verification suite covering exact dairy accounting arithmetic,
 * weekly/monthly payment allocation separation, date-first receipt behavior,
 * edit recalculation, CSV export accuracy, and localization.
 */
class DoodhDiaryAccountingTest {

    // Test 1: Exact paise & millilitre precision (2.29 L * ₹57.42/L = ₹131.49)
    @Test
    fun test01_exactMilkEntryCalculationAndRounding() {
        val qtyMl = MoneyMath.parseLitresToMl("2.29")!!
        val ratePaise = MoneyMath.parseRupeesToPaise("57.42")!!
        assertEquals(2290L, qtyMl)
        assertEquals(5742L, ratePaise)

        val amountPaise = MoneyMath.calculateAmountPaise(qtyMl, ratePaise)
        assertEquals(13149L, amountPaise)
        assertEquals("₹131.49", MoneyMath.formatRupees(amountPaise))

        // HALF_UP boundary check: 1.005 L * ₹1.00/L = 100.5 paise -> 101 paise
        assertEquals(101L, MoneyMath.calculateAmountPaise(1005L, 100L))
        // Indian number formatting check
        assertEquals("₹1,23,456.78", MoneyMath.formatRupees(12345678L))
    }

    // Test 2: Multiple entries on the same date -> individual amounts & combined daily total
    @Test
    fun test02_multipleEntriesSameDateCombinedDailyTotal() {
        val morning = MilkEntry(
            entryId = "e1",
            date = "2026-12-07",
            quantityMl = 2290L,
            ratePaisePerLitre = 5742L,
            amountPaise = MoneyMath.calculateAmountPaise(2290L, 5742L), // 13149
            notes = "Morning shift"
        )
        val evening = MilkEntry(
            entryId = "e2",
            date = "2026-12-07",
            quantityMl = 1710L,
            ratePaisePerLitre = 5742L,
            amountPaise = MoneyMath.calculateAmountPaise(1710L, 5742L), // 9819
            notes = "Evening shift"
        )

        val groups = AccountingEngine.groupEntriesByDate(listOf(morning, evening))
        assertEquals(1, groups.size)
        val dayGroup = groups.first()
        assertEquals("2026-12-07", dayGroup.date)
        assertEquals(2, dayGroup.entries.size)
        assertEquals(4000L, dayGroup.totalMilkMl)
        assertEquals(22968L, dayGroup.totalEarningsPaise)
        assertEquals("₹229.68", MoneyMath.formatRupees(dayGroup.totalEarningsPaise))
    }

    // Test 3: Weekly total litres & weekly earnings calculation
    @Test
    fun test03_weeklySummaryTotalLitresAndEarnings() {
        // Week: Mon 30 Nov 2026 – Sun 06 Dec 2026
        val entries = listOf(
            MilkEntry("e1", "2026-11-30", 5000L, 6000L, 30000L),
            MilkEntry("e2", "2026-12-02", 10000L, 6000L, 60000L),
            MilkEntry("e3", "2026-12-06", 5000L, 6000L, 30000L),
            // Next week (must NOT be included)
            MilkEntry("e4", "2026-12-07", 8000L, 6000L, 48000L)
        )

        val summary = AccountingEngine.calculatePeriodSummary(
            periodType = PeriodType.WEEKLY,
            anchorDate = DairyDate(2026, 12, 3),
            weekStartDay = WeekStartDay.MONDAY,
            milkEntries = entries,
            payments = emptyList(),
            allocations = emptyList()
        )

        assertEquals("2026-11-30", summary.periodStart.toIsoString())
        assertEquals("2026-12-06", summary.periodEnd.toIsoString())
        assertEquals(20000L, summary.totalMilkMl)
        assertEquals(120000L, summary.totalEarningsPaise)
        assertEquals(3, summary.entriesInPeriod.size)
    }

    // Tests 4, 5, 6: Payment status transitions (NOT_RECEIVED, PARTIALLY_PAID, FULLY_PAID, ADVANCE_CREDIT)
    @Test
    fun test04_05_06_paymentStatusLifecycleFor2000Rupees() {
        val weekStart = "2026-11-30"
        val weekEnd = "2026-12-06"
        val entries = listOf(
            MilkEntry("e1", "2026-12-01", 40000L, 5000L, 200000L) // ₹2,000.00
        )

        // Test 4: ₹0 paid -> NOT_RECEIVED, Pending ₹2,000
        val unpaid = AccountingEngine.calculatePeriodSummary(
            PeriodType.WEEKLY, DairyDate(2026, 12, 1), WeekStartDay.MONDAY,
            entries, emptyList(), emptyList()
        )
        assertEquals(PaymentStatus.NOT_RECEIVED, unpaid.status)
        assertEquals(200000L, unpaid.outstandingPaise)
        assertEquals(0L, unpaid.advanceCreditPaise)

        // Test 5: ₹1,200 paid -> PARTIALLY_PAID, Pending ₹800
        val p1 = PaymentRecord("p1", "2026-12-06", 120000L)
        val a1 = PaymentAllocation("a1", "p1", PeriodType.WEEKLY.name, weekStart, weekEnd, 120000L)
        val partial = AccountingEngine.calculatePeriodSummary(
            PeriodType.WEEKLY, DairyDate(2026, 12, 1), WeekStartDay.MONDAY,
            entries, listOf(p1), listOf(a1)
        )
        assertEquals(PaymentStatus.PARTIALLY_PAID, partial.status)
        assertEquals(120000L, partial.paymentForPeriodPaise)
        assertEquals(80000L, partial.outstandingPaise)
        assertEquals(0L, partial.advanceCreditPaise)

        // Test 6: Remaining ₹800 paid -> FULLY_PAID, Pending ₹0
        val p2 = PaymentRecord("p2", "2026-12-07", 80000L)
        val a2 = PaymentAllocation("a2", "p2", PeriodType.WEEKLY.name, weekStart, weekEnd, 80000L)
        val full = AccountingEngine.calculatePeriodSummary(
            PeriodType.WEEKLY, DairyDate(2026, 12, 1), WeekStartDay.MONDAY,
            entries, listOf(p1, p2), listOf(a1, a2)
        )
        assertEquals(PaymentStatus.FULLY_PAID, full.status)
        assertEquals(200000L, full.paymentForPeriodPaise)
        assertEquals(0L, full.outstandingPaise)
        assertEquals(0L, full.advanceCreditPaise)

        // Overpayment -> ADVANCE_CREDIT (Pending never negative)
        val p3 = PaymentRecord("p3", "2026-12-07", 50000L)
        val a3 = PaymentAllocation("a3", "p3", PeriodType.WEEKLY.name, weekStart, weekEnd, 50000L)
        val advance = AccountingEngine.calculatePeriodSummary(
            PeriodType.WEEKLY, DairyDate(2026, 12, 1), WeekStartDay.MONDAY,
            entries, listOf(p1, p2, p3), listOf(a1, a2, a3)
        )
        assertEquals(PaymentStatus.ADVANCE_CREDIT, advance.status)
        assertEquals(0L, advance.outstandingPaise)
        assertEquals(50000L, advance.advanceCreditPaise)
    }

    // Test 7 (CRITICAL): Payment received on later date for previous week must NOT corrupt current week milk status
    @Test
    fun test07_latePaymentForPreviousWeekKeepsDeliveryAndCashDatesSeparate() {
        val prevWeekStart = "2026-11-30"
        val prevWeekEnd = "2026-12-06"

        val entries = listOf(
            // Previous week: ₹2,000 earnings
            MilkEntry("e_prev", "2026-12-02", 40000L, 5000L, 200000L),
            // Current week (07 Dec – 13 Dec): ₹500 earnings
            MilkEntry("e_curr", "2026-12-07", 10000L, 5000L, 50000L)
        )
        // Payment of ₹2,000 physically received on 08 Dec (inside current week) to settle previous week
        val payment = PaymentRecord("p_late", "2026-12-08", 200000L, "Previous week hisab")
        val allocation = PaymentAllocation(
            allocationId = "a_late",
            paymentId = "p_late",
            periodType = PeriodType.WEEKLY.name,
            periodStart = prevWeekStart,
            periodEnd = prevWeekEnd,
            allocatedAmountPaise = 200000L
        )

        val prevWeekSummary = AccountingEngine.calculatePeriodSummary(
            PeriodType.WEEKLY, DairyDate(2026, 12, 2), WeekStartDay.MONDAY,
            entries, listOf(payment), listOf(allocation)
        )
        val currWeekSummary = AccountingEngine.calculatePeriodSummary(
            PeriodType.WEEKLY, DairyDate(2026, 12, 8), WeekStartDay.MONDAY,
            entries, listOf(payment), listOf(allocation)
        )

        // Previous week is FULLY PAID with ₹0 pending, even though cash arrived later
        assertEquals(PaymentStatus.FULLY_PAID, prevWeekSummary.status)
        assertEquals(200000L, prevWeekSummary.paymentForPeriodPaise)
        assertEquals(0L, prevWeekSummary.outstandingPaise)
        assertEquals(0L, prevWeekSummary.actualCashReceivedInPeriodPaise)

        // Current week milk earnings & status remain untouched (NOT_RECEIVED, ₹500 pending),
        // while actual cash received in current week accurately reflects ₹2,000!
        assertEquals(50000L, currWeekSummary.totalEarningsPaise)
        assertEquals(0L, currWeekSummary.paymentForPeriodPaise)
        assertEquals(PaymentStatus.NOT_RECEIVED, currWeekSummary.status)
        assertEquals(50000L, currWeekSummary.outstandingPaise)
        assertEquals(200000L, currWeekSummary.actualCashReceivedInPeriodPaise)
    }

    // Test 8: Multiple partial payments (₹500 + ₹700 + ₹800 = ₹2,000) & split payments across periods
    @Test
    fun test08_multiplePartialPaymentsAndSplitAllocations() {
        val entries = listOf(
            MilkEntry("e1", "2026-12-01", 40000L, 5000L, 200000L)
        )
        val payments = listOf(
            PaymentRecord("p1", "2026-12-03", 50000L),
            PaymentRecord("p2", "2026-12-05", 70000L),
            PaymentRecord("p3", "2026-12-07", 80000L)
        )
        val allocations = listOf(
            PaymentAllocation("a1", "p1", PeriodType.WEEKLY.name, "2026-11-30", "2026-12-06", 50000L),
            PaymentAllocation("a2", "p2", PeriodType.WEEKLY.name, "2026-11-30", "2026-12-06", 70000L),
            PaymentAllocation("a3", "p3", PeriodType.WEEKLY.name, "2026-11-30", "2026-12-06", 80000L)
        )

        val summary = AccountingEngine.calculatePeriodSummary(
            PeriodType.WEEKLY, DairyDate(2026, 12, 1), WeekStartDay.MONDAY,
            entries, payments, allocations
        )
        assertEquals(200000L, summary.paymentForPeriodPaise)
        assertEquals(PaymentStatus.FULLY_PAID, summary.status)
        assertEquals(0L, summary.outstandingPaise)
        assertEquals(0L, AccountingEngine.calculateUnallocatedAdvancePaise(payments, allocations))
    }

    // Test 9: Monthly earnings & multiple payments settlement
    @Test
    fun test09_monthlySummaryWithMultiplePayments() {
        val entries = listOf(
            MilkEntry("e1", "2026-12-01", 50000L, 6000L, 300000L), // ₹3,000
            MilkEntry("e2", "2026-12-15", 50000L, 6000L, 300000L)  // ₹3,000 -> Total ₹6,000
        )
        val payments = listOf(
            PaymentRecord("p1", "2026-12-10", 250000L),
            PaymentRecord("p2", "2026-12-28", 150000L)
        )
        val allocations = listOf(
            PaymentAllocation("a1", "p1", PeriodType.MONTHLY.name, "2026-12-01", "2026-12-31", 250000L),
            PaymentAllocation("a2", "p2", PeriodType.MONTHLY.name, "2026-12-01", "2026-12-31", 150000L)
        )

        val monthly = AccountingEngine.calculatePeriodSummary(
            PeriodType.MONTHLY, DairyDate(2026, 12, 15), WeekStartDay.MONDAY,
            entries, payments, allocations
        )
        assertEquals(600000L, monthly.totalEarningsPaise)
        assertEquals(400000L, monthly.paymentForPeriodPaise)
        assertEquals(200000L, monthly.outstandingPaise)
        assertEquals(PaymentStatus.PARTIALLY_PAID, monthly.status)
    }

    // Test 17: Editing an old milk entry updates daily, weekly, monthly, and report totals
    @Test
    fun test17_editOldTransactionRecalculatesAllSummaries() {
        val initialEntries = listOf(
            MilkEntry("e1", "2026-12-02", 10000L, 5000L, 50000L) // ₹500
        )
        val payment = PaymentRecord("p1", "2026-12-06", 50000L)
        val allocation = PaymentAllocation("a1", "p1", PeriodType.WEEKLY.name, "2026-11-30", "2026-12-06", 50000L)

        val before = AccountingEngine.calculatePeriodSummary(
            PeriodType.WEEKLY, DairyDate(2026, 12, 2), WeekStartDay.MONDAY,
            initialEntries, listOf(payment), listOf(allocation)
        )
        assertEquals(PaymentStatus.FULLY_PAID, before.status)

        // User edits old milk entry quantity from 10 L -> 15 L (₹750)
        val editedEntries = listOf(
            MilkEntry("e1", "2026-12-02", 15000L, 5000L, 75000L)
        )
        val after = AccountingEngine.calculatePeriodSummary(
            PeriodType.WEEKLY, DairyDate(2026, 12, 2), WeekStartDay.MONDAY,
            editedEntries, listOf(payment), listOf(allocation)
        )
        assertEquals(75000L, after.totalEarningsPaise)
        assertEquals(25000L, after.outstandingPaise)
        assertEquals(PaymentStatus.PARTIALLY_PAID, after.status)
        assertEquals(25000L, AccountingEngine.calculateOverallPendingPaise(editedEntries, listOf(payment)))
    }

    // Test 18: CSV exports match exact values and format cleanly
    @Test
    fun test18_csvExportAccuracyForMilkAndPayments() {
        val entries = listOf(
            MilkEntry("e1", "2026-12-07", 2290L, 5742L, 13149L, "Evening, high fat")
        )
        val milkCsv = ExportManager.generateMilkCsvString(entries)
        assertTrue(milkCsv.contains("07 Dec 2026,2.29,57.42,131.49,\"Evening, high fat\""))

        val payments = listOf(
            PaymentRecord("p1", "2026-12-08", 200000L, "UPI settled")
        )
        val allocations = listOf(
            PaymentAllocation("a1", "p1", PeriodType.WEEKLY.name, "2026-11-30", "2026-12-06", 200000L)
        )
        val paymentsCsv = ExportManager.generatePaymentsCsvString(payments, allocations)
        assertTrue(paymentsCsv.contains("08 Dec 2026,2000.00"))
        assertTrue(paymentsCsv.contains("30 Nov 2026 - 06 Dec 2026"))
        assertTrue(paymentsCsv.contains("UPI settled"))
    }

    // Test 20: Language switching (Hinglish, Hindi, English) & Date week-start consistency
    @Test
    fun test20_languageStringsAndDateCalculations() {
        val hinglish = stringsFor(AppLanguage.HINGLISH)
        val hindi = stringsFor(AppLanguage.HINDI)
        val english = stringsFor(AppLanguage.ENGLISH)

        assertNotEquals(hinglish.todaysMilk, hindi.todaysMilk)
        assertNotEquals(hindi.todaysMilk, english.todaysMilk)
        assertEquals("Aaj ka Doodh", hinglish.todaysMilk)
        assertEquals("Today's Milk", english.todaysMilk)
        assertFalse(hindi.todaysMilk.isBlank())

        // Leap year check (2024 leap, 2026 non-leap)
        assertEquals(29, DairyDate.daysInMonth(2024, 2))
        assertEquals(28, DairyDate.daysInMonth(2026, 2))
        // Sunday week start check
        val mon = DairyDate(2026, 12, 7) // Monday
        assertEquals(1, mon.isoDayOfWeek())
        assertEquals("2026-12-06", mon.startOfWeek(WeekStartDay.SUNDAY).toIsoString())
    }

    // =========================================================================
    // CUSTOM DATE-TO-DATE & 10-DAY PAYMENT CYCLE TESTS (Scenarios 1 - 16)
    // =========================================================================

    // Custom Test 1 & 2 & 3: 10-Day Cycle (1-10, 11-20, 21-31 Dec) inclusive boundary checks
    @Test
    fun customTest01_02_03_tenDayCycleDecemberInclusiveBoundaries() {
        val slots = DairyDate.generateCyclePeriodsForMonth(2026, 12)
        assertEquals(3, slots.size)
        assertEquals("2026-12-01", slots[0].start.toIsoString())
        assertEquals("2026-12-10", slots[0].end.toIsoString())
        assertEquals("2026-12-11", slots[1].start.toIsoString())
        assertEquals("2026-12-20", slots[1].end.toIsoString())
        assertEquals("2026-12-21", slots[2].start.toIsoString())
        assertEquals("2026-12-31", slots[2].end.toIsoString())

        val entries = listOf(
            MilkEntry("d01", "2026-12-01", 10000L, 6000L, 60000L), // ₹600
            MilkEntry("d05", "2026-12-05", 10000L, 6000L, 60000L), // ₹600
            MilkEntry("d10", "2026-12-10", 10000L, 6000L, 60000L), // ₹600 -> Slot 1 = ₹1,800
            MilkEntry("d11", "2026-12-11", 5000L, 6000L, 30000L),  // ₹300 -> Slot 2
            MilkEntry("d20", "2026-12-20", 5000L, 6000L, 30000L),  // ₹300 -> Slot 2 = ₹600
            MilkEntry("d21", "2026-12-21", 8000L, 6000L, 48000L),  // ₹480 -> Slot 3
            MilkEntry("d31", "2026-12-31", 7000L, 6000L, 42000L)   // ₹420 -> Slot 3 = ₹900
        )

        val s1 = AccountingEngine.calculateCustomRangeSummary(
            DairyDate(2026, 12, 1), DairyDate(2026, 12, 10), entries, emptyList(), emptyList()
        )
        assertEquals(3, s1.entriesInPeriod.size)
        assertEquals(30000L, s1.totalMilkMl)
        assertEquals(180000L, s1.totalEarningsPaise)

        val s2 = AccountingEngine.calculateCustomRangeSummary(
            DairyDate(2026, 12, 11), DairyDate(2026, 12, 20), entries, emptyList(), emptyList()
        )
        assertEquals(2, s2.entriesInPeriod.size)
        assertEquals(10000L, s2.totalMilkMl)
        assertEquals(60000L, s2.totalEarningsPaise)

        val s3 = AccountingEngine.calculateCustomRangeSummary(
            DairyDate(2026, 12, 21), DairyDate(2026, 12, 31), entries, emptyList(), emptyList()
        )
        assertEquals(2, s3.entriesInPeriod.size)
        assertEquals(15000L, s3.totalMilkMl)
        assertEquals(90000L, s3.totalEarningsPaise)
    }

    // Custom Test 4: February non-leap (21-28 Feb 2027) & leap year (21-29 Feb 2028)
    @Test
    fun customTest04_februaryNonLeapAndLeapYearAutoEndDays() {
        val feb2027 = DairyDate.generateCyclePeriodsForMonth(2027, 2)
        assertEquals(3, feb2027.size)
        assertEquals("2027-02-21", feb2027[2].start.toIsoString())
        assertEquals("2027-02-28", feb2027[2].end.toIsoString())

        val feb2028 = DairyDate.generateCyclePeriodsForMonth(2028, 2)
        assertEquals(3, feb2028.size)
        assertEquals("2028-02-21", feb2028[2].start.toIsoString())
        assertEquals("2028-02-29", feb2028[2].end.toIsoString())
    }

    // Custom Test 5 & 6: Cross-month/cross-year (25 Dec 2026 - 05 Jan 2027) & arbitrary range (05-17 Dec)
    @Test
    fun customTest05_06_crossYearAndArbitraryCustomDateRanges() {
        val entries = listOf(
            MilkEntry("e1", "2026-12-05", 5000L, 6000L, 30000L),
            MilkEntry("e2", "2026-12-17", 5000L, 6000L, 30000L),
            MilkEntry("e3", "2026-12-25", 10000L, 6000L, 60000L),
            MilkEntry("e4", "2026-12-31", 10000L, 6000L, 60000L),
            MilkEntry("e5", "2027-01-01", 10000L, 6000L, 60000L),
            MilkEntry("e6", "2027-01-05", 10000L, 6000L, 60000L),
            MilkEntry("e7", "2027-01-06", 10000L, 6000L, 60000L) // outside cross-year range
        )

        val crossYear = AccountingEngine.calculateCustomRangeSummary(
            DairyDate(2026, 12, 25), DairyDate(2027, 1, 5), entries, emptyList(), emptyList()
        )
        assertEquals(4, crossYear.entriesInPeriod.size)
        assertEquals(40000L, crossYear.totalMilkMl)
        assertEquals(240000L, crossYear.totalEarningsPaise)

        val arbitrary = AccountingEngine.calculateCustomRangeSummary(
            DairyDate(2026, 12, 5), DairyDate(2026, 12, 17), entries, emptyList(), emptyList()
        )
        assertEquals(2, arbitrary.entriesInPeriod.size)
        assertEquals(10000L, arbitrary.totalMilkMl)
        assertEquals(60000L, arbitrary.totalEarningsPaise)
    }

    // Custom Test 7 & 8: Partial payment, Full payment, Advance credit, and No Milk Records empty state
    @Test
    fun customTest07_08_partialFullAdvanceAndEmptyRangeStatuses() {
        val start = DairyDate(2026, 12, 1)
        val end = DairyDate(2026, 12, 10)
        val entries = listOf(
            MilkEntry("e1", "2026-12-03", 50000L, 6000L, 300000L) // ₹3,000
        )

        // Empty range -> NO_MILK_RECORDS
        val empty = AccountingEngine.calculateCustomRangeSummary(
            DairyDate(2026, 11, 1), DairyDate(2026, 11, 10), entries, emptyList(), emptyList()
        )
        assertEquals(PaymentStatus.NO_MILK_RECORDS, empty.status)
        assertEquals(0L, empty.outstandingPaise)

        // Partial ₹1,200 of ₹3,000 -> ₹1,800 pending, PARTIALLY_PAID
        val p1 = PaymentRecord("p1", "2026-12-08", 120000L)
        val a1 = PaymentAllocation("a1", "p1", PeriodType.CUSTOM.name, "2026-12-01", "2026-12-10", 120000L)
        val partial = AccountingEngine.calculateCustomRangeSummary(start, end, entries, listOf(p1), listOf(a1))
        assertEquals(PaymentStatus.PARTIALLY_PAID, partial.status)
        assertEquals(120000L, partial.paymentForPeriodPaise)
        assertEquals(180000L, partial.outstandingPaise)

        // Full ₹3,000 -> ₹0 pending, FULLY_PAID
        val p2 = PaymentRecord("p2", "2026-12-10", 180000L)
        val a2 = PaymentAllocation("a2", "p2", PeriodType.CUSTOM.name, "2026-12-01", "2026-12-10", 180000L)
        val full = AccountingEngine.calculateCustomRangeSummary(start, end, entries, listOf(p1, p2), listOf(a1, a2))
        assertEquals(PaymentStatus.FULLY_PAID, full.status)
        assertEquals(300000L, full.paymentForPeriodPaise)
        assertEquals(0L, full.outstandingPaise)

        // Overpayment -> ADVANCE_CREDIT
        val p3 = PaymentRecord("p3", "2026-12-10", 50000L)
        val a3 = PaymentAllocation("a3", "p3", PeriodType.CUSTOM.name, "2026-12-01", "2026-12-10", 50000L)
        val adv = AccountingEngine.calculateCustomRangeSummary(start, end, entries, listOf(p1, p2, p3), listOf(a1, a2, a3))
        assertEquals(PaymentStatus.ADVANCE_CREDIT, adv.status)
        assertEquals(0L, adv.outstandingPaise)
        assertEquals(50000L, adv.advanceCreditPaise)
    }

    // Custom Test 9: Late payment on 12 Dec settling 01-10 Dec separates delivery earnings from cash received date
    @Test
    fun customTest09_latePaymentOn12DecSettles01To10DecWithoutCorrupting11To20Dec() {
        val entries = listOf(
            MilkEntry("e1", "2026-12-04", 50000L, 6000L, 300000L), // ₹3,000 in 01-10 Dec
            MilkEntry("e2", "2026-12-14", 25000L, 6000L, 150000L)  // ₹1,500 in 11-20 Dec
        )
        val latePayment = PaymentRecord("p_late", "2026-12-12", 300000L, "Settled 1-10 Dec")
        val lateAlloc = PaymentAllocation(
            "a_late", "p_late", PeriodType.CUSTOM.name, "2026-12-01", "2026-12-10", 300000L
        )

        val p1Summary = AccountingEngine.calculateCustomRangeSummary(
            DairyDate(2026, 12, 1), DairyDate(2026, 12, 10), entries, listOf(latePayment), listOf(lateAlloc)
        )
        val p2Summary = AccountingEngine.calculateCustomRangeSummary(
            DairyDate(2026, 12, 11), DairyDate(2026, 12, 20), entries, listOf(latePayment), listOf(lateAlloc)
        )

        assertEquals(PaymentStatus.FULLY_PAID, p1Summary.status)
        assertEquals(300000L, p1Summary.paymentForPeriodPaise)
        assertEquals(0L, p1Summary.outstandingPaise)
        assertEquals(0L, p1Summary.actualCashReceivedInPeriodPaise)

        // 11-20 Dec keeps its ₹1,500 pending earnings intact while accurately showing ₹3,000 cash arrived on 12 Dec
        assertEquals(150000L, p2Summary.totalEarningsPaise)
        assertEquals(0L, p2Summary.paymentForPeriodPaise)
        assertEquals(150000L, p2Summary.outstandingPaise)
        assertEquals(PaymentStatus.NOT_RECEIVED, p2Summary.status)
        assertEquals(300000L, p2Summary.actualCashReceivedInPeriodPaise)
    }

    // Custom Test 10: Three partial payments (₹1,000 x 3) on one custom period -> FULLY_PAID, zero duplicates
    @Test
    fun customTest10_threePartialPaymentsOnOneCustomPeriod() {
        val entries = listOf(MilkEntry("e1", "2026-12-05", 50000L, 6000L, 300000L))
        val payments = listOf(
            PaymentRecord("p1", "2026-12-04", 100000L),
            PaymentRecord("p2", "2026-12-08", 100000L),
            PaymentRecord("p3", "2026-12-11", 100000L)
        )
        val allocations = listOf(
            PaymentAllocation("a1", "p1", PeriodType.CUSTOM.name, "2026-12-01", "2026-12-10", 100000L),
            PaymentAllocation("a2", "p2", PeriodType.CUSTOM.name, "2026-12-01", "2026-12-10", 100000L),
            PaymentAllocation("a3", "p3", PeriodType.CUSTOM.name, "2026-12-01", "2026-12-10", 100000L)
        )

        val summary = AccountingEngine.calculateCustomRangeSummary(
            DairyDate(2026, 12, 1), DairyDate(2026, 12, 10), entries, payments, allocations
        )
        assertEquals(3, summary.allocationsForPeriod.size)
        assertEquals(300000L, summary.paymentForPeriodPaise)
        assertEquals(0L, summary.outstandingPaise)
        assertEquals(PaymentStatus.FULLY_PAID, summary.status)
    }

    // Custom Test 11 & 12: Editing milk entry & reallocating payment between custom periods
    @Test
    fun customTest11_12_editMilkAndReallocatePaymentBetweenCustomPeriods() {
        val entriesBefore = listOf(
            MilkEntry("e1", "2026-12-02", 20000L, 6000L, 120000L), // ₹1,200 in P1
            MilkEntry("e2", "2026-12-12", 20000L, 6000L, 120000L)  // ₹1,200 in P2
        )
        val payment = PaymentRecord("p1", "2026-12-13", 120000L)
        val allocP1 = PaymentAllocation("a1", "p1", PeriodType.CUSTOM.name, "2026-12-01", "2026-12-10", 120000L)

        // Edit milk entry e1 from 20L (₹1,200) -> 30L (₹1,800)
        val entriesAfterEdit = listOf(
            MilkEntry("e1", "2026-12-02", 30000L, 6000L, 180000L),
            entriesBefore[1]
        )
        val p1AfterMilkEdit = AccountingEngine.calculateCustomRangeSummary(
            DairyDate(2026, 12, 1), DairyDate(2026, 12, 10), entriesAfterEdit, listOf(payment), listOf(allocP1)
        )
        assertEquals(180000L, p1AfterMilkEdit.totalEarningsPaise)
        assertEquals(60000L, p1AfterMilkEdit.outstandingPaise)
        assertEquals(PaymentStatus.PARTIALLY_PAID, p1AfterMilkEdit.status)

        // Reallocate payment p1 from Period 1 -> Period 2
        val allocP2 = PaymentAllocation("a1_new", "p1", PeriodType.CUSTOM.name, "2026-12-11", "2026-12-20", 120000L)
        val p1AfterRealloc = AccountingEngine.calculateCustomRangeSummary(
            DairyDate(2026, 12, 1), DairyDate(2026, 12, 10), entriesAfterEdit, listOf(payment), listOf(allocP2)
        )
        val p2AfterRealloc = AccountingEngine.calculateCustomRangeSummary(
            DairyDate(2026, 12, 11), DairyDate(2026, 12, 20), entriesAfterEdit, listOf(payment), listOf(allocP2)
        )
        assertEquals(PaymentStatus.NOT_RECEIVED, p1AfterRealloc.status)
        assertEquals(180000L, p1AfterRealloc.outstandingPaise)
        assertEquals(PaymentStatus.FULLY_PAID, p2AfterRealloc.status)
        assertEquals(0L, p2AfterRealloc.outstandingPaise)
    }

    // Custom Test 13: Overlap detection & configurable recurring cycle validation
    @Test
    fun customTest13_overlapDetectionAndCycleBoundaryValidation() {
        val existing = listOf(
            com.example.models.CustomPeriod(
                periodId = "cp1",
                periodName = "Dec 1-10",
                periodStart = "2026-12-01",
                periodEnd = "2026-12-10"
            )
        )
        val overlapping = AccountingEngine.findOverlappingPeriods("2026-12-05", "2026-12-15", existing)
        assertEquals(1, overlapping.size)
        val nonOverlapping = AccountingEngine.findOverlappingPeriods("2026-12-11", "2026-12-20", existing)
        assertTrue(nonOverlapping.isEmpty())

        // Valid custom cycle [7, 14, 21] -> 4 periods
        assertEquals(null, AccountingEngine.validateCycleBoundaries(listOf(7, 14, 21)))
        val fourSlots = DairyDate.generateCyclePeriodsForMonth(2026, 12, listOf(7, 14, 21))
        assertEquals(4, fourSlots.size)
        assertEquals("2026-12-22", fourSlots[3].start.toIsoString())
        assertEquals("2026-12-31", fourSlots[3].end.toIsoString())

        // Invalid overlapping / unsorted boundaries rejected
        assertTrue(AccountingEngine.validateCycleBoundaries(listOf(10, 10)) != null)
        assertTrue(AccountingEngine.validateCycleBoundaries(listOf(20, 10)) != null)
        assertTrue(AccountingEngine.validateCycleBoundaries(listOf(10, 30)) != null)
    }

    // Custom Test 14: Smart auto-suggest oldest unpaid split & deterministic periodKey
    @Test
    fun customTest14_smartAutoSuggestOldestUnpaidSplitsAndDeterministicKeys() {
        val entries = listOf(
            MilkEntry("e1", "2026-12-03", 20000L, 6000L, 120000L), // P1 (1-10 Dec): ₹1,200 pending
            MilkEntry("e2", "2026-12-15", 20000L, 6000L, 120000L)  // P2 (11-20 Dec): ₹1,200 pending
        )
        // User enters ₹1,800 payment -> should suggest ₹1,200 to oldest (1-10 Dec) and ₹600 to next (11-20 Dec)
        val splits = AccountingEngine.suggestOldestUnpaidSplits(
            amountPaise = 180000L,
            targetPeriodType = PeriodType.CUSTOM,
            anchorDate = DairyDate(2026, 12, 16),
            weekStartDay = WeekStartDay.MONDAY,
            cutOffEndDays = listOf(10, 20),
            recurringCycleId = "cycle_10_day_default",
            savedPeriods = emptyList(),
            milkEntries = entries,
            payments = emptyList(),
            allocations = emptyList()
        )
        assertEquals(2, splits.size)
        assertEquals("2026-12-01", splits[0].periodStart.toIsoString())
        assertEquals(120000L, splits[0].suggestedAmountPaise)
        assertEquals("2026-12-11", splits[1].periodStart.toIsoString())
        assertEquals(60000L, splits[1].suggestedAmountPaise)
        assertEquals("CUSTOM:2026-12-01:2026-12-10", splits[0].periodKey)
    }

    // Custom Test 15 & 16: Monthly reconciliation with CUSTOM allocations & ReportAnalytics/CSV zero double counting
    @Test
    fun customTest15_16_monthlyReconciliationAndCustomRangeReportAnalytics() {
        val entries = listOf(
            MilkEntry("e1", "2026-12-05", 50000L, 6000L, 300000L), // ₹3,000 in 1-10 Dec
            MilkEntry("e2", "2026-12-15", 20000L, 6000L, 120000L)  // ₹1,200 in 11-20 Dec
        )
        // Paid on 12 Dec to settle 1-10 Dec
        val payment = PaymentRecord("p1", "2026-12-12", 300000L, "10-day settlement")
        val alloc = PaymentAllocation(
            allocationId = "a1",
            paymentId = "p1",
            periodType = PeriodType.CUSTOM.name,
            periodStart = "2026-12-01",
            periodEnd = "2026-12-10",
            allocatedAmountPaise = 300000L,
            periodKey = "CUSTOM:2026-12-01:2026-12-10",
            periodName = "1 – 10 Dec"
        )

        // Monthly view reconciles contained CUSTOM allocation without double counting
        val decMonthly = AccountingEngine.calculatePeriodSummary(
            PeriodType.MONTHLY, DairyDate(2026, 12, 15), WeekStartDay.MONDAY,
            entries, listOf(payment), listOf(alloc)
        )
        assertEquals(420000L, decMonthly.totalEarningsPaise)
        assertEquals(300000L, decMonthly.paymentForPeriodPaise)
        assertEquals(120000L, decMonthly.outstandingPaise)
        assertEquals(PaymentStatus.PARTIALLY_PAID, decMonthly.status)

        // Custom range report for 1-10 Dec shows ₹3,000 allocated, ₹0 cash inside 1-10 Dec, ₹0 pending,
        // and includes payment p1 exactly ONCE in relevantPaymentsForStatement
        val analytics = AccountingEngine.buildReportAnalytics(
            startDate = DairyDate(2026, 12, 1),
            endDate = DairyDate(2026, 12, 10),
            weekStartDay = WeekStartDay.MONDAY,
            milkEntries = entries,
            payments = listOf(payment),
            allocations = listOf(alloc)
        )
        assertEquals(300000L, analytics.totalEarningsPaise)
        assertEquals(300000L, analytics.totalAllocatedForRangePaise)
        assertEquals(0L, analytics.totalPaymentsReceivedPaise)
        assertEquals(0L, analytics.totalOutstandingPaise)
        assertEquals(1, analytics.relevantPaymentsForStatement.size)

        val csv = ExportManager.generatePaymentsCsvString(analytics.relevantPaymentsForStatement, listOf(alloc))
        assertTrue(csv.contains("1 – 10 Dec (01 Dec 2026 - 10 Dec 2026): INR 3000.00"))
    }
}
