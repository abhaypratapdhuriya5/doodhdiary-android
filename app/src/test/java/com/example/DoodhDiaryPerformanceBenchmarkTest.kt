package com.example

import com.example.models.MilkEntry
import com.example.models.PaymentAllocation
import com.example.models.PaymentRecord
import com.example.models.PeriodType
import com.example.models.WeekStartDay
import com.example.utilities.AccountingEngine
import com.example.utilities.DairyDate
import com.example.utilities.ExportManager
import com.example.utilities.MoneyMath
import com.example.utilities.PeriodSummaryCache
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.system.measureTimeMillis

/**
 * Isolated JVM scale benchmark suite testing 100, 500, 1,000, 5,000, and 10,000 simulated
 * milk entries without touching any Firebase project or user data.
 */
class DoodhDiaryPerformanceBenchmarkTest {

    private data class Dataset(
        val milk: List<MilkEntry>,
        val payments: List<PaymentRecord>,
        val allocations: List<PaymentAllocation>,
        val expectedMilkPaise: Long,
        val expectedPaidPaise: Long
    )

    private fun generateDataset(entryCount: Int): Dataset {
        val anchor = DairyDate(2026, 12, 25)
        val milk = ArrayList<MilkEntry>(entryCount)
        var expectedMilkPaise = 0L

        // 2 entries per day going backwards to mirror realistic morning/evening dairy records
        for (i in 0 until entryCount) {
            val dayOffset = i / 2
            val date = anchor.minusDays(dayOffset).toIsoString()
            val qtyMl = if (i % 2 == 0) 3500L else 2250L
            val ratePaise = 5742L
            val amount = MoneyMath.calculateAmountPaise(qtyMl, ratePaise)
            expectedMilkPaise += amount
            milk.add(
                MilkEntry(
                    entryId = "bench_m_$i",
                    date = date,
                    quantityMl = qtyMl,
                    ratePaisePerLitre = ratePaise,
                    amountPaise = amount,
                    notes = if (i % 2 == 0) "Morning" else "Evening"
                )
            )
        }

        val paymentCount = (entryCount / 20).coerceAtLeast(1)
        val payments = ArrayList<PaymentRecord>(paymentCount)
        val allocations = ArrayList<PaymentAllocation>(paymentCount)
        var expectedPaidPaise = 0L

        for (p in 0 until paymentCount) {
            val periodEnd = anchor.minusDays(p * 10)
            val periodStart = periodEnd.minusDays(9)
            val amt = 250000L // ₹2,500.00
            expectedPaidPaise += amt
            val payId = "bench_p_$p"
            payments.add(
                PaymentRecord(
                    paymentId = payId,
                    paymentDate = periodEnd.toIsoString(),
                    amountPaise = amt,
                    note = "10-day settlement"
                )
            )
            allocations.add(
                PaymentAllocation(
                    allocationId = "bench_a_$p",
                    paymentId = payId,
                    periodType = PeriodType.CUSTOM.name,
                    periodStart = periodStart.toIsoString(),
                    periodEnd = periodEnd.toIsoString(),
                    allocatedAmountPaise = amt,
                    periodKey = DairyDate.buildCustomPeriodKey(periodStart.toIsoString(), periodEnd.toIsoString()),
                    periodName = "Cycle #$p"
                )
            )
        }

        return Dataset(milk, payments, allocations, expectedMilkPaise, expectedPaidPaise)
    }

    @Test
    fun benchmarkAllScaleTiersAndVerifyExactAccountingParity() {
        val tiers = listOf(100, 500, 1_000, 5_000, 10_000)
        val anchor = DairyDate(2026, 12, 25)
        val rangeStart = DairyDate(2026, 12, 1)
        val rangeEnd = DairyDate(2026, 12, 31)

        println("=== DoodhDiary Performance Benchmark (Isolated JVM) ===")
        for (count in tiers) {
            val data = generateDataset(count)

            val pendingMs = measureTimeMillis {
                val pending = AccountingEngine.calculateOverallPendingPaise(data.milk, data.payments)
                assertEquals(data.expectedMilkPaise - data.expectedPaidPaise, pending)
            }

            val advanceMs = measureTimeMillis {
                val adv = AccountingEngine.calculateUnallocatedAdvancePaise(data.payments, data.allocations)
                assertEquals(0L, adv)
            }

            val groupMs = measureTimeMillis {
                val groups = AccountingEngine.groupEntriesByDate(data.milk)
                assertTrue(groups.isNotEmpty())
            }

            val periodMs = measureTimeMillis {
                val weekly = AccountingEngine.calculatePeriodSummary(
                    periodType = PeriodType.WEEKLY,
                    anchorDate = anchor,
                    weekStartDay = WeekStartDay.MONDAY,
                    milkEntries = data.milk,
                    payments = data.payments,
                    allocations = data.allocations
                )
                assertTrue(weekly.totalEarningsPaise > 0L)
            }

            val customMs = measureTimeMillis {
                val custom = AccountingEngine.calculateCustomRangeSummary(
                    startDate = rangeStart,
                    endDate = rangeEnd,
                    milkEntries = data.milk,
                    payments = data.payments,
                    allocations = data.allocations,
                    periodName = "Dec 2026"
                )
                assertTrue(custom.totalEarningsPaise > 0L)
            }

            val historyMs = measureTimeMillis {
                val history = AccountingEngine.buildCustomPeriodHistory(
                    selectedMonthAnchor = anchor.startOfMonth(),
                    cutOffEndDays = listOf(10, 20),
                    recurringCycleId = "default_10_day",
                    savedPeriods = emptyList(),
                    milkEntries = data.milk,
                    payments = data.payments,
                    allocations = data.allocations,
                    maxMonthsBack = 12
                )
                assertTrue(history.isNotEmpty())
            }

            val chartsMs = measureTimeMillis {
                val daily = AccountingEngine.buildDailyChartPoints(rangeStart, rangeEnd, data.milk)
                val monthly = AccountingEngine.buildMonthlyTrendPoints(anchor, 6, data.milk)
                assertEquals(31, daily.size)
                assertEquals(6, monthly.size)
            }

            val reportMs = measureTimeMillis {
                val report = AccountingEngine.buildReportAnalytics(
                    startDate = rangeStart,
                    endDate = rangeEnd,
                    weekStartDay = WeekStartDay.MONDAY,
                    milkEntries = data.milk,
                    payments = data.payments,
                    allocations = data.allocations
                )
                assertTrue(report.filteredEntries.isNotEmpty())
            }

            val csvMs = measureTimeMillis {
                val csv = ExportManager.generateMilkCsvString(data.milk)
                assertTrue(csv.startsWith("Date,Quantity (L),Rate (INR/L),Amount (INR),Notes"))
            }

            val dateCacheMs = measureTimeMillis {
                for (entry in data.milk) {
                    DairyDate.parseIso(entry.date)
                    DairyDate.formatIsoDisplay(entry.date)
                    DairyDate.formatIsoShortDayMonth(entry.date)
                }
            }

            println(
                "Entries=$count | pending=${pendingMs}ms | adv=${advanceMs}ms | group=${groupMs}ms | " +
                    "period=${periodMs}ms | custom=${customMs}ms | history=${historyMs}ms | " +
                    "charts=${chartsMs}ms | report=${reportMs}ms | csv=${csvMs}ms | dateCache=${dateCacheMs}ms"
            )

            // Guardrails against accidental O(N^2) regressions even at 10,000 entries
            assertTrue("history took too long at $count entries: ${historyMs}ms", historyMs < 2000L)
            assertTrue("charts took too long at $count entries: ${chartsMs}ms", chartsMs < 1000L)
            assertTrue("report took too long at $count entries: ${reportMs}ms", reportMs < 1500L)
            assertTrue("csv took too long at $count entries: ${csvMs}ms", csvMs < 2000L)
        }
    }

    @Test
    fun periodSummaryCacheHitsAndInvalidatesOnVersionBump() {
        val cache = PeriodSummaryCache(maxEntries = 8)
        val anchor = DairyDate(2026, 12, 10)
        var computeCount = 0

        val first = cache.getOrCompute(dataVersion = 1L, cacheKey = "WEEKLY:2026-12-10") {
            computeCount++
            AccountingEngine.calculatePeriodSummary(
                periodType = PeriodType.WEEKLY,
                anchorDate = anchor,
                weekStartDay = WeekStartDay.MONDAY,
                milkEntries = emptyList(),
                payments = emptyList(),
                allocations = emptyList()
            )
        }
        val second = cache.getOrCompute(dataVersion = 1L, cacheKey = "WEEKLY:2026-12-10") {
            computeCount++
            AccountingEngine.calculatePeriodSummary(
                periodType = PeriodType.WEEKLY,
                anchorDate = anchor,
                weekStartDay = WeekStartDay.MONDAY,
                milkEntries = emptyList(),
                payments = emptyList(),
                allocations = emptyList()
            )
        }
        assertSame(first, second)
        assertEquals(1, computeCount)

        // Incrementing data version MUST invalidate stale entries
        cache.getOrCompute(dataVersion = 2L, cacheKey = "WEEKLY:2026-12-10") {
            computeCount++
            AccountingEngine.calculatePeriodSummary(
                periodType = PeriodType.WEEKLY,
                anchorDate = anchor,
                weekStartDay = WeekStartDay.MONDAY,
                milkEntries = emptyList(),
                payments = emptyList(),
                allocations = emptyList()
            )
        }
        assertEquals(2, computeCount)
    }
}
