package com.example.viewmodels

import androidx.compose.runtime.Immutable
import com.example.models.CustomPeriod
import com.example.models.MilkEntry
import com.example.models.PaymentAllocation
import com.example.models.PaymentRecord
import com.example.models.PeriodType
import com.example.models.SyncConflict
import com.example.models.SyncStatus
import com.example.models.UserSettings
import com.example.models.WeekStartDay
import com.example.utilities.AccountingEngine
import com.example.utilities.ChartPoint
import com.example.utilities.DairyDate
import com.example.utilities.PeriodSummary
import com.example.utilities.ReportAnalytics

enum class CustomRangePreset {
    CURRENT_TEN_DAY,
    PREVIOUS_TEN_DAY,
    THIS_MONTH,
    PREVIOUS_MONTH
}

@Immutable
data class RecordsFilterState(
    val startDate: String? = null,
    val endDate: String? = null,
    val searchQuery: String = ""
)

@Immutable
data class ReportUiState(
    val isLoading: Boolean = false,
    val isExporting: Boolean = false,
    val analytics: ReportAnalytics? = null,
    val allocations: List<PaymentAllocation> = emptyList(),
    val rangeStart: String = "",
    val rangeEnd: String = "",
    val error: String? = null
)

@Immutable
data class DairyUiState(
    val isLoading: Boolean = true,
    val isUsingCachedSnapshot: Boolean = false,
    val userId: String = "",
    val userDisplayName: String = "",
    val userEmail: String = "",
    val userPhotoUrl: String? = null,
    // Bounded working window for active charts, summaries & recent duplicate-date checks
    val milkEntries: List<MilkEntry> = emptyList(),
    val payments: List<PaymentRecord> = emptyList(),
    val allocations: List<PaymentAllocation> = emptyList(),
    // Paginated slices (20 records/page) for Records & Payment History screens
    val pagedMilkEntries: List<MilkEntry> = emptyList(),
    val totalFilteredMilkCount: Int = 0,
    val filteredMilkMl: Long = 0L,
    val filteredEarningsPaise: Long = 0L,
    val hasMoreMilkEntries: Boolean = false,
    val pagedPayments: List<PaymentRecord> = emptyList(),
    val totalPaymentsCount: Int = 0,
    val hasMorePayments: Boolean = false,
    val customPeriods: List<CustomPeriod> = emptyList(),
    val settings: UserSettings = UserSettings(),
    val conflicts: List<SyncConflict> = emptyList(),
    val selectedPeriodType: PeriodType = PeriodType.WEEKLY,
    val anchorDate: DairyDate = DairyDate.today(),
    val customCycleMonth: DairyDate = DairyDate.today().startOfMonth(),
    val customRangeStart: DairyDate = DairyDate.cycleSlotContaining(DairyDate.today()).start,
    val customRangeEnd: DairyDate = DairyDate.cycleSlotContaining(DairyDate.today()).end,
    val isTemporaryCustomRange: Boolean = false,
    val cycleMonthSummaries: List<PeriodSummary> = emptyList(),
    val customPeriodHistory: List<PeriodSummary> = emptyList(),
    val syncStatus: SyncStatus = SyncStatus.SYNCED,
    val isOnline: Boolean = true,
    val todayMilkMl: Long = 0L,
    val todayEarningsPaise: Long = 0L,
    val thisMonthMilkMl: Long = 0L,
    val thisMonthEarningsPaise: Long = 0L,
    val overallPaymentReceivedPaise: Long = 0L,
    val overallPendingPaise: Long = 0L,
    val unallocatedAdvancePaise: Long = 0L,
    val selectedPeriodSummary: PeriodSummary = AccountingEngine.calculatePeriodSummary(
        periodType = PeriodType.WEEKLY,
        anchorDate = DairyDate.today(),
        weekStartDay = WeekStartDay.MONDAY,
        milkEntries = emptyList(),
        payments = emptyList(),
        allocations = emptyList()
    ),
    val dailyChartPoints: List<ChartPoint> = emptyList(),
    val monthlyTrendPoints: List<ChartPoint> = emptyList(),
    val recentEntries: List<MilkEntry> = emptyList(),
    val reportState: ReportUiState = ReportUiState(),
    val errorMessage: String? = null,
    val feedbackMessage: String? = null
)
