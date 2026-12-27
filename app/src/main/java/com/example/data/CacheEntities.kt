package com.example.data

import androidx.room.Entity
import androidx.room.Index
import com.example.models.CustomPeriod
import com.example.models.MilkEntry
import com.example.models.PaymentAllocation
import com.example.models.PaymentRecord
import com.google.firebase.Timestamp

@Entity(
    tableName = "milk_entries_cache",
    primaryKeys = ["userId", "entryId"],
    indices = [
        Index(value = ["userId", "date"]),
        Index(value = ["userId", "updatedAtSeconds"])
    ]
)
data class CachedMilkEntryEntity(
    val userId: String,
    val entryId: String,
    val date: String,
    val quantityMl: Long,
    val ratePaisePerLitre: Long,
    val amountPaise: Long,
    val notes: String,
    val version: Long,
    val updatedByDeviceId: String,
    val createdAtSeconds: Long,
    val createdAtNanos: Int,
    val updatedAtSeconds: Long,
    val updatedAtNanos: Int
) {
    fun toModel(): MilkEntry = MilkEntry(
        entryId = entryId,
        date = date,
        quantityMl = quantityMl,
        ratePaisePerLitre = ratePaisePerLitre,
        amountPaise = amountPaise,
        notes = notes,
        version = version,
        updatedByDeviceId = updatedByDeviceId,
        createdAt = if (createdAtSeconds > 0L) Timestamp(createdAtSeconds, createdAtNanos) else null,
        updatedAt = if (updatedAtSeconds > 0L) Timestamp(updatedAtSeconds, updatedAtNanos) else null
    )

    companion object {
        fun fromModel(userId: String, entry: MilkEntry): CachedMilkEntryEntity = CachedMilkEntryEntity(
            userId = userId,
            entryId = entry.entryId,
            date = entry.date,
            quantityMl = entry.quantityMl,
            ratePaisePerLitre = entry.ratePaisePerLitre,
            amountPaise = entry.amountPaise,
            notes = entry.notes,
            version = entry.version,
            updatedByDeviceId = entry.updatedByDeviceId,
            createdAtSeconds = entry.createdAt?.seconds ?: 0L,
            createdAtNanos = entry.createdAt?.nanoseconds ?: 0,
            updatedAtSeconds = entry.updatedAt?.seconds ?: 0L,
            updatedAtNanos = entry.updatedAt?.nanoseconds ?: 0
        )
    }
}

@Entity(
    tableName = "payments_cache",
    primaryKeys = ["userId", "paymentId"],
    indices = [
        Index(value = ["userId", "paymentDate"]),
        Index(value = ["userId", "updatedAtSeconds"])
    ]
)
data class CachedPaymentEntity(
    val userId: String,
    val paymentId: String,
    val paymentDate: String,
    val amountPaise: Long,
    val note: String,
    val version: Long,
    val updatedByDeviceId: String,
    val createdAtSeconds: Long,
    val createdAtNanos: Int,
    val updatedAtSeconds: Long,
    val updatedAtNanos: Int
) {
    fun toModel(): PaymentRecord = PaymentRecord(
        paymentId = paymentId,
        paymentDate = paymentDate,
        amountPaise = amountPaise,
        note = note,
        version = version,
        updatedByDeviceId = updatedByDeviceId,
        createdAt = if (createdAtSeconds > 0L) Timestamp(createdAtSeconds, createdAtNanos) else null,
        updatedAt = if (updatedAtSeconds > 0L) Timestamp(updatedAtSeconds, updatedAtNanos) else null
    )

    companion object {
        fun fromModel(userId: String, payment: PaymentRecord): CachedPaymentEntity = CachedPaymentEntity(
            userId = userId,
            paymentId = payment.paymentId,
            paymentDate = payment.paymentDate,
            amountPaise = payment.amountPaise,
            note = payment.note,
            version = payment.version,
            updatedByDeviceId = payment.updatedByDeviceId,
            createdAtSeconds = payment.createdAt?.seconds ?: 0L,
            createdAtNanos = payment.createdAt?.nanoseconds ?: 0,
            updatedAtSeconds = payment.updatedAt?.seconds ?: 0L,
            updatedAtNanos = payment.updatedAt?.nanoseconds ?: 0
        )
    }
}

@Entity(
    tableName = "allocations_cache",
    primaryKeys = ["userId", "allocationId"],
    indices = [
        Index(value = ["userId", "paymentId"]),
        Index(value = ["userId", "periodStart", "periodEnd"]),
        Index(value = ["userId", "createdAtSeconds"])
    ]
)
data class CachedAllocationEntity(
    val userId: String,
    val allocationId: String,
    val paymentId: String,
    val periodType: String,
    val periodStart: String,
    val periodEnd: String,
    val allocatedAmountPaise: Long,
    val periodKey: String,
    val periodName: String,
    val recurringCycleId: String,
    val createdAtSeconds: Long,
    val createdAtNanos: Int
) {
    fun toModel(): PaymentAllocation = PaymentAllocation(
        allocationId = allocationId,
        paymentId = paymentId,
        periodType = periodType,
        periodStart = periodStart,
        periodEnd = periodEnd,
        allocatedAmountPaise = allocatedAmountPaise,
        periodKey = periodKey,
        periodName = periodName,
        recurringCycleId = recurringCycleId,
        createdAt = if (createdAtSeconds > 0L) Timestamp(createdAtSeconds, createdAtNanos) else null
    )

    companion object {
        fun fromModel(userId: String, alloc: PaymentAllocation): CachedAllocationEntity = CachedAllocationEntity(
            userId = userId,
            allocationId = alloc.allocationId,
            paymentId = alloc.paymentId,
            periodType = alloc.periodType,
            periodStart = alloc.periodStart,
            periodEnd = alloc.periodEnd,
            allocatedAmountPaise = alloc.allocatedAmountPaise,
            periodKey = alloc.periodKey,
            periodName = alloc.periodName,
            recurringCycleId = alloc.recurringCycleId,
            createdAtSeconds = alloc.createdAt?.seconds ?: 0L,
            createdAtNanos = alloc.createdAt?.nanoseconds ?: 0
        )
    }
}

@Entity(
    tableName = "custom_periods_cache",
    primaryKeys = ["userId", "periodId"],
    indices = [
        Index(value = ["userId", "periodStart", "periodEnd"])
    ]
)
data class CachedCustomPeriodEntity(
    val userId: String,
    val periodId: String,
    val periodName: String,
    val periodStart: String,
    val periodEnd: String,
    val periodKey: String,
    val recurringCycleId: String,
    val createdAtSeconds: Long,
    val createdAtNanos: Int,
    val updatedAtSeconds: Long,
    val updatedAtNanos: Int
) {
    fun toModel(): CustomPeriod = CustomPeriod(
        periodId = periodId,
        periodName = periodName,
        periodStart = periodStart,
        periodEnd = periodEnd,
        periodKey = periodKey,
        recurringCycleId = recurringCycleId,
        createdAt = if (createdAtSeconds > 0L) Timestamp(createdAtSeconds, createdAtNanos) else null,
        updatedAt = if (updatedAtSeconds > 0L) Timestamp(updatedAtSeconds, updatedAtNanos) else null
    )

    companion object {
        fun fromModel(userId: String, period: CustomPeriod): CachedCustomPeriodEntity = CachedCustomPeriodEntity(
            userId = userId,
            periodId = period.periodId,
            periodName = period.periodName,
            periodStart = period.periodStart,
            periodEnd = period.periodEnd,
            periodKey = period.periodKey,
            recurringCycleId = period.recurringCycleId,
            createdAtSeconds = period.createdAt?.seconds ?: 0L,
            createdAtNanos = period.createdAt?.nanoseconds ?: 0,
            updatedAtSeconds = period.updatedAt?.seconds ?: 0L,
            updatedAtNanos = period.updatedAt?.nanoseconds ?: 0
        )
    }
}

@Entity(tableName = "sync_checkpoints")
data class SyncCheckpointEntity(
    @androidx.room.PrimaryKey val userId: String,
    val milkUpdatedSeconds: Long = 0L,
    val milkUpdatedNanos: Int = 0,
    val paymentUpdatedSeconds: Long = 0L,
    val paymentUpdatedNanos: Int = 0,
    val allocCreatedSeconds: Long = 0L,
    val allocCreatedNanos: Int = 0,
    val periodUpdatedSeconds: Long = 0L,
    val periodUpdatedNanos: Int = 0,
    val lastFullReconcileMs: Long = 0L,
    val lastProfileHash: String = "",
    val bootstrapped: Boolean = false
)

@Entity(tableName = "dashboard_snapshots")
data class CachedDashboardSnapshotEntity(
    @androidx.room.PrimaryKey val userId: String,
    val todayDateIso: String = "",
    val todayMilkMl: Long = 0L,
    val todayEarningsPaise: Long = 0L,
    val thisMonthMilkMl: Long = 0L,
    val thisMonthEarningsPaise: Long = 0L,
    val overallMilkEarningsPaise: Long = 0L,
    val overallPaymentReceivedPaise: Long = 0L,
    val overallPendingPaise: Long = 0L,
    val unallocatedAdvancePaise: Long = 0L,
    val cachedAtMs: Long = 0L
)
