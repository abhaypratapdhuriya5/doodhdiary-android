package com.example.models

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class PeriodType {
    WEEKLY,
    MONTHLY,
    CUSTOM;

    companion object {
        fun fromRaw(raw: String?): PeriodType =
            entries.firstOrNull { it.name == raw } ?: WEEKLY
    }
}

enum class PaymentStatus {
    NO_MILK_RECORDS,
    NOT_RECEIVED,
    PARTIALLY_PAID,
    FULLY_PAID,
    ADVANCE_CREDIT
}

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK;

    companion object {
        fun fromRaw(raw: String?): ThemeMode =
            entries.firstOrNull { it.name == raw } ?: SYSTEM
    }
}

enum class AppLanguage {
    HINGLISH,
    HINDI,
    ENGLISH;

    companion object {
        fun fromRaw(raw: String?): AppLanguage =
            entries.firstOrNull { it.name == raw } ?: HINGLISH
    }
}

enum class SyncStatus {
    SYNCED,
    SYNCING,
    OFFLINE,
    SYNC_FAILED
}

enum class WeekStartDay(val isoDayOfWeek: Int) {
    MONDAY(1),
    TUESDAY(2),
    WEDNESDAY(3),
    THURSDAY(4),
    FRIDAY(5),
    SATURDAY(6),
    SUNDAY(7);

    companion object {
        fun fromRaw(raw: String?): WeekStartDay =
            entries.firstOrNull { it.name == raw } ?: MONDAY
    }
}

/**
 * Milk delivery record stored at: users/{uid}/milkEntries/{entryId}
 * Uses integer millilitres and integer paise for exact financial arithmetic.
 */
@Keep
@IgnoreExtraProperties
data class MilkEntry(
    @DocumentId val entryId: String = "",
    val date: String = "", // yyyy-MM-dd (timezone-independent dairy business date)
    val quantityMl: Long = 0L,
    val ratePaisePerLitre: Long = 0L,
    val amountPaise: Long = 0L,
    val notes: String = "",
    val version: Long = 1L,
    val updatedByDeviceId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

/**
 * Payment received from the dairy stored at: users/{uid}/payments/{paymentId}
 * Stores the ACTUAL date money was physically received, separate from settlement periods.
 */
@Keep
@IgnoreExtraProperties
data class PaymentRecord(
    @DocumentId val paymentId: String = "",
    val paymentDate: String = "", // yyyy-MM-dd (actual cash/bank receipt date)
    val amountPaise: Long = 0L,
    val note: String = "",
    val version: Long = 1L,
    val updatedByDeviceId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

/**
 * Links a PaymentRecord (or part of it) to a specific milk delivery period (weekly, monthly, or custom).
 * Stored at: users/{uid}/paymentAllocations/{allocationId}
 */
@Keep
@IgnoreExtraProperties
data class PaymentAllocation(
    @DocumentId val allocationId: String = "",
    val paymentId: String = "",
    val periodType: String = PeriodType.WEEKLY.name,
    val periodStart: String = "", // yyyy-MM-dd
    val periodEnd: String = "",   // yyyy-MM-dd
    val allocatedAmountPaise: Long = 0L,
    val periodKey: String = "",
    val periodName: String = "",
    val recurringCycleId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun resolvedPeriodType(): PeriodType = PeriodType.fromRaw(periodType)

    fun resolvedPeriodKey(): String =
        periodKey.ifBlank { "${resolvedPeriodType().name}:$periodStart:$periodEnd" }
}

/**
 * Saved custom settlement period stored at: users/{uid}/customPeriods/{periodId}
 * Distinct from recurring cycle settings and temporary report inspection filters.
 */
@Keep
@IgnoreExtraProperties
data class CustomPeriod(
    @DocumentId val periodId: String = "",
    val periodName: String = "",
    val periodStart: String = "", // yyyy-MM-dd
    val periodEnd: String = "",   // yyyy-MM-dd
    val periodKey: String = "",   // CUSTOM:yyyy-MM-dd:yyyy-MM-dd
    val recurringCycleId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedPeriodKey(): String =
        periodKey.ifBlank { "CUSTOM:$periodStart:$periodEnd" }
}

/**
 * Synchronized user preferences stored at: users/{uid}/settings/profile
 */
@Keep
@IgnoreExtraProperties
data class UserSettings(
    val paymentSchedule: String = PeriodType.WEEKLY.name,
    val weekStartingDay: String = WeekStartDay.MONDAY.name,
    val language: String = AppLanguage.HINGLISH.name,
    val theme: String = ThemeMode.SYSTEM.name,
    val lastUsedMilkRatePaise: Long = 5742L,
    val currency: String = "INR",
    val customCycleEndDays: List<Long> = DEFAULT_TEN_DAY_CUTOFFS,
    val activeRecurringCycleId: String = DEFAULT_TEN_DAY_CYCLE_ID,
    val customCycleName: String = DEFAULT_TEN_DAY_CYCLE_NAME,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedSchedule(): PeriodType = PeriodType.fromRaw(paymentSchedule)
    fun resolvedWeekStart(): WeekStartDay = WeekStartDay.fromRaw(weekStartingDay)
    fun resolvedLanguage(): AppLanguage = AppLanguage.fromRaw(language)
    fun resolvedTheme(): ThemeMode = ThemeMode.fromRaw(theme)

    fun resolvedCycleEndDays(): List<Int> {
        val cleaned = customCycleEndDays
            .map { it.toInt() }
            .filter { it in 1..28 }
            .distinct()
            .sorted()
        return cleaned.ifEmpty { listOf(10, 20) }
    }

    companion object {
        val DEFAULT_TEN_DAY_CUTOFFS: List<Long> = listOf(10L, 20L)
        const val DEFAULT_TEN_DAY_CYCLE_ID: String = "default_10_day"
        const val DEFAULT_TEN_DAY_CYCLE_NAME: String = "10-Day Payment Cycle"
    }
}

/**
 * Represents a detected concurrent multi-device edit conflict that preserves both versions.
 */
data class SyncConflict(
    val conflictId: String,
    val entityType: String, // "MILK_ENTRY" or "PAYMENT"
    val entityId: String,
    val localSummary: String,
    val cloudSummary: String,
    val localUpdatedMillis: Long,
    val cloudUpdatedMillis: Long,
    val localPayloadJson: String,
    val resolved: Boolean = false
)
