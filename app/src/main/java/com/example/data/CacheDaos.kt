package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class MilkAggregateRow(
    val totalMl: Long = 0L,
    val totalPaise: Long = 0L
)

@Dao
interface MilkCacheDao {

    @Query(
        """
        SELECT * FROM milk_entries_cache
        WHERE userId = :userId
        ORDER BY date DESC, createdAtSeconds DESC, entryId DESC
        LIMIT :limit
        """
    )
    fun observePaged(userId: String, limit: Int): Flow<List<CachedMilkEntryEntity>>

    @Query(
        """
        SELECT * FROM milk_entries_cache
        WHERE userId = :userId
          AND (:startDate IS NULL OR date >= :startDate)
          AND (:endDate IS NULL OR date <= :endDate)
          AND (:queryPattern IS NULL OR LOWER(notes) LIKE :queryPattern OR date LIKE :queryPattern)
        ORDER BY date DESC, createdAtSeconds DESC, entryId DESC
        LIMIT :limit
        """
    )
    fun observeFilteredPaged(
        userId: String,
        startDate: String?,
        endDate: String?,
        queryPattern: String?,
        limit: Int
    ): Flow<List<CachedMilkEntryEntity>>

    @Query(
        """
        SELECT COUNT(*) FROM milk_entries_cache
        WHERE userId = :userId
          AND (:startDate IS NULL OR date >= :startDate)
          AND (:endDate IS NULL OR date <= :endDate)
          AND (:queryPattern IS NULL OR LOWER(notes) LIKE :queryPattern OR date LIKE :queryPattern)
        """
    )
    fun observeFilteredCount(
        userId: String,
        startDate: String?,
        endDate: String?,
        queryPattern: String?
    ): Flow<Int>

    @Query(
        """
        SELECT COALESCE(SUM(quantityMl), 0) AS totalMl, COALESCE(SUM(amountPaise), 0) AS totalPaise
        FROM milk_entries_cache
        WHERE userId = :userId
          AND (:startDate IS NULL OR date >= :startDate)
          AND (:endDate IS NULL OR date <= :endDate)
          AND (:queryPattern IS NULL OR LOWER(notes) LIKE :queryPattern OR date LIKE :queryPattern)
        """
    )
    fun observeFilteredAggregate(
        userId: String,
        startDate: String?,
        endDate: String?,
        queryPattern: String?
    ): Flow<MilkAggregateRow>

    @Query(
        """
        SELECT * FROM milk_entries_cache
        WHERE userId = :userId AND date >= :startDate AND date <= :endDate
        ORDER BY date DESC, createdAtSeconds DESC, entryId DESC
        """
    )
    fun observeInRange(userId: String, startDate: String, endDate: String): Flow<List<CachedMilkEntryEntity>>

    @Query(
        """
        SELECT * FROM milk_entries_cache
        WHERE userId = :userId AND date >= :startDate AND date <= :endDate
        ORDER BY date DESC, createdAtSeconds DESC, entryId DESC
        """
    )
    suspend fun getInRange(userId: String, startDate: String, endDate: String): List<CachedMilkEntryEntity>

    @Query(
        """
        SELECT COALESCE(SUM(quantityMl), 0) AS totalMl, COALESCE(SUM(amountPaise), 0) AS totalPaise
        FROM milk_entries_cache
        WHERE userId = :userId AND date >= :startDate AND date <= :endDate
        """
    )
    fun observeRangeAggregate(userId: String, startDate: String, endDate: String): Flow<MilkAggregateRow>

    @Query(
        """
        SELECT COALESCE(SUM(quantityMl), 0) AS totalMl, COALESCE(SUM(amountPaise), 0) AS totalPaise
        FROM milk_entries_cache
        WHERE userId = :userId AND date >= :startDate AND date <= :endDate
        """
    )
    suspend fun getRangeAggregate(userId: String, startDate: String, endDate: String): MilkAggregateRow

    @Query("SELECT COALESCE(SUM(amountPaise), 0) FROM milk_entries_cache WHERE userId = :userId")
    fun observeAllTimeEarningsPaise(userId: String): Flow<Long>

    @Query("SELECT COALESCE(SUM(amountPaise), 0) FROM milk_entries_cache WHERE userId = :userId")
    suspend fun getAllTimeEarningsPaise(userId: String): Long

    @Query("SELECT COUNT(*) FROM milk_entries_cache WHERE userId = :userId")
    suspend fun getCount(userId: String): Int

    @Query("SELECT entryId FROM milk_entries_cache WHERE userId = :userId")
    suspend fun getAllIds(userId: String): List<String>

    @Query("SELECT * FROM milk_entries_cache WHERE userId = :userId AND entryId = :entryId LIMIT 1")
    suspend fun getById(userId: String, entryId: String): CachedMilkEntryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: CachedMilkEntryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<CachedMilkEntryEntity>)

    @Query("DELETE FROM milk_entries_cache WHERE userId = :userId AND entryId = :entryId")
    suspend fun deleteById(userId: String, entryId: String)

    @Query("DELETE FROM milk_entries_cache WHERE userId = :userId AND entryId IN (:ids)")
    suspend fun deleteByIds(userId: String, ids: List<String>)

    @Query("DELETE FROM milk_entries_cache WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: String)
}

@Dao
interface PaymentCacheDao {

    @Query(
        """
        SELECT * FROM payments_cache
        WHERE userId = :userId
        ORDER BY paymentDate DESC, createdAtSeconds DESC, paymentId DESC
        LIMIT :limit
        """
    )
    fun observePaged(userId: String, limit: Int): Flow<List<CachedPaymentEntity>>

    @Query("SELECT COUNT(*) FROM payments_cache WHERE userId = :userId")
    fun observeCount(userId: String): Flow<Int>

    @Query(
        """
        SELECT * FROM payments_cache
        WHERE userId = :userId AND paymentDate >= :startDate AND paymentDate <= :endDate
        ORDER BY paymentDate DESC, createdAtSeconds DESC, paymentId DESC
        """
    )
    fun observeInRange(userId: String, startDate: String, endDate: String): Flow<List<CachedPaymentEntity>>

    @Query(
        """
        SELECT * FROM payments_cache
        WHERE userId = :userId AND paymentDate >= :startDate AND paymentDate <= :endDate
        ORDER BY paymentDate DESC, createdAtSeconds DESC, paymentId DESC
        """
    )
    suspend fun getInRange(userId: String, startDate: String, endDate: String): List<CachedPaymentEntity>

    @Query("SELECT COALESCE(SUM(amountPaise), 0) FROM payments_cache WHERE userId = :userId")
    fun observeAllTimeReceivedPaise(userId: String): Flow<Long>

    @Query("SELECT COALESCE(SUM(amountPaise), 0) FROM payments_cache WHERE userId = :userId")
    suspend fun getAllTimeReceivedPaise(userId: String): Long

    @Query("SELECT paymentId FROM payments_cache WHERE userId = :userId")
    suspend fun getAllIds(userId: String): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: CachedPaymentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<CachedPaymentEntity>)

    @Query("DELETE FROM payments_cache WHERE userId = :userId AND paymentId = :paymentId")
    suspend fun deleteById(userId: String, paymentId: String)

    @Query("DELETE FROM payments_cache WHERE userId = :userId AND paymentId IN (:ids)")
    suspend fun deleteByIds(userId: String, ids: List<String>)

    @Query("DELETE FROM payments_cache WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: String)
}

@Dao
interface AllocationCacheDao {

    @Query(
        """
        SELECT * FROM allocations_cache
        WHERE userId = :userId AND paymentId IN (:paymentIds)
        ORDER BY periodStart DESC
        """
    )
    fun observeForPaymentIds(userId: String, paymentIds: List<String>): Flow<List<CachedAllocationEntity>>

    @Query(
        """
        SELECT * FROM allocations_cache
        WHERE userId = :userId AND periodStart <= :endDate AND periodEnd >= :startDate
        ORDER BY periodStart DESC
        """
    )
    fun observeCoveringRange(userId: String, startDate: String, endDate: String): Flow<List<CachedAllocationEntity>>

    @Query(
        """
        SELECT * FROM allocations_cache
        WHERE userId = :userId AND periodStart <= :endDate AND periodEnd >= :startDate
        ORDER BY periodStart DESC
        """
    )
    suspend fun getCoveringRange(userId: String, startDate: String, endDate: String): List<CachedAllocationEntity>

    @Query(
        """
        SELECT * FROM allocations_cache
        WHERE userId = :userId AND periodEnd >= :sinceDate
        ORDER BY periodStart DESC
        """
    )
    fun observeSince(userId: String, sinceDate: String): Flow<List<CachedAllocationEntity>>

    @Query(
        """
        SELECT * FROM allocations_cache
        WHERE userId = :userId AND paymentId = :paymentId
        """
    )
    suspend fun getForPaymentId(userId: String, paymentId: String): List<CachedAllocationEntity>

    @Query(
        """
        SELECT COALESCE(SUM(allocatedAmountPaise), 0)
        FROM allocations_cache
        WHERE userId = :userId
          AND paymentId IN (SELECT paymentId FROM payments_cache WHERE userId = :userId)
        """
    )
    fun observeTotalAllocatedForValidPayments(userId: String): Flow<Long>

    @Query(
        """
        SELECT COALESCE(SUM(allocatedAmountPaise), 0)
        FROM allocations_cache
        WHERE userId = :userId
          AND paymentId IN (SELECT paymentId FROM payments_cache WHERE userId = :userId)
        """
    )
    suspend fun getTotalAllocatedForValidPayments(userId: String): Long

    @Query("SELECT allocationId FROM allocations_cache WHERE userId = :userId")
    suspend fun getAllIds(userId: String): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<CachedAllocationEntity>)

    @Query("DELETE FROM allocations_cache WHERE userId = :userId AND paymentId = :paymentId")
    suspend fun deleteByPaymentId(userId: String, paymentId: String)

    @Query("DELETE FROM allocations_cache WHERE userId = :userId AND allocationId IN (:ids)")
    suspend fun deleteByIds(userId: String, ids: List<String>)

    @Query("DELETE FROM allocations_cache WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: String)
}

@Dao
interface CustomPeriodCacheDao {

    @Query(
        """
        SELECT * FROM custom_periods_cache
        WHERE userId = :userId
        ORDER BY periodStart DESC, periodEnd DESC
        """
    )
    fun observeAll(userId: String): Flow<List<CachedCustomPeriodEntity>>

    @Query("SELECT periodId FROM custom_periods_cache WHERE userId = :userId")
    suspend fun getAllIds(userId: String): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: CachedCustomPeriodEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<CachedCustomPeriodEntity>)

    @Query("DELETE FROM custom_periods_cache WHERE userId = :userId AND periodId = :periodId")
    suspend fun deleteById(userId: String, periodId: String)

    @Query("DELETE FROM custom_periods_cache WHERE userId = :userId AND periodId IN (:ids)")
    suspend fun deleteByIds(userId: String, ids: List<String>)

    @Query("DELETE FROM custom_periods_cache WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: String)
}

@Dao
interface SyncMetaDao {

    @Query("SELECT * FROM sync_checkpoints WHERE userId = :userId LIMIT 1")
    suspend fun getCheckpoint(userId: String): SyncCheckpointEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCheckpoint(checkpoint: SyncCheckpointEntity)

    @Query("DELETE FROM sync_checkpoints WHERE userId = :userId")
    suspend fun deleteCheckpoint(userId: String)

    @Query("SELECT * FROM dashboard_snapshots WHERE userId = :userId LIMIT 1")
    suspend fun getSnapshot(userId: String): CachedDashboardSnapshotEntity?

    @Query("SELECT * FROM dashboard_snapshots WHERE userId = :userId LIMIT 1")
    fun observeSnapshot(userId: String): Flow<CachedDashboardSnapshotEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSnapshot(snapshot: CachedDashboardSnapshotEntity)

    @Query("DELETE FROM dashboard_snapshots WHERE userId = :userId")
    suspend fun deleteSnapshot(userId: String)
}
