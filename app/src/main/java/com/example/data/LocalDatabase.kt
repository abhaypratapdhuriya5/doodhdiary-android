package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/**
 * Strictly local-only Room entity preserving recoverable multi-device edit conflict snapshots
 * so important financial edits are never silently discarded.
 */
@Entity(tableName = "sync_conflicts")
data class ConflictRecordEntity(
    @PrimaryKey val conflictId: String,
    val userId: String,
    val entityType: String, // MILK_ENTRY or PAYMENT
    val entityId: String,
    val localSummary: String,
    val cloudSummary: String,
    val localUpdatedMillis: Long,
    val cloudUpdatedMillis: Long,
    val localPayloadJson: String,
    val resolved: Boolean = false
)

@Dao
interface ConflictRecordDao {
    @Query("SELECT * FROM sync_conflicts WHERE userId = :userId AND resolved = 0 ORDER BY cloudUpdatedMillis DESC")
    fun observeUnresolved(userId: String): Flow<List<ConflictRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ConflictRecordEntity)

    @Query("UPDATE sync_conflicts SET resolved = 1 WHERE conflictId = :conflictId")
    suspend fun markResolved(conflictId: String)

    @Query("DELETE FROM sync_conflicts WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: String)
}

@Database(
    entities = [
        ConflictRecordEntity::class,
        CachedMilkEntryEntity::class,
        CachedPaymentEntity::class,
        CachedAllocationEntity::class,
        CachedCustomPeriodEntity::class,
        SyncCheckpointEntity::class,
        CachedDashboardSnapshotEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class DoodhDiaryLocalDatabase : RoomDatabase() {
    abstract fun conflictRecordDao(): ConflictRecordDao
    abstract fun milkCacheDao(): MilkCacheDao
    abstract fun paymentCacheDao(): PaymentCacheDao
    abstract fun allocationCacheDao(): AllocationCacheDao
    abstract fun customPeriodCacheDao(): CustomPeriodCacheDao
    abstract fun syncMetaDao(): SyncMetaDao

    companion object {
        @Volatile
        private var INSTANCE: DoodhDiaryLocalDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS pending_receipt_uploads")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS milk_entries_cache (
                        userId TEXT NOT NULL,
                        entryId TEXT NOT NULL,
                        date TEXT NOT NULL,
                        quantityMl INTEGER NOT NULL,
                        ratePaisePerLitre INTEGER NOT NULL,
                        amountPaise INTEGER NOT NULL,
                        notes TEXT NOT NULL,
                        version INTEGER NOT NULL,
                        updatedByDeviceId TEXT NOT NULL,
                        createdAtSeconds INTEGER NOT NULL,
                        createdAtNanos INTEGER NOT NULL,
                        updatedAtSeconds INTEGER NOT NULL,
                        updatedAtNanos INTEGER NOT NULL,
                        PRIMARY KEY(userId, entryId)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_milk_entries_cache_userId_date ON milk_entries_cache(userId, date)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_milk_entries_cache_userId_updatedAtSeconds ON milk_entries_cache(userId, updatedAtSeconds)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS payments_cache (
                        userId TEXT NOT NULL,
                        paymentId TEXT NOT NULL,
                        paymentDate TEXT NOT NULL,
                        amountPaise INTEGER NOT NULL,
                        note TEXT NOT NULL,
                        version INTEGER NOT NULL,
                        updatedByDeviceId TEXT NOT NULL,
                        createdAtSeconds INTEGER NOT NULL,
                        createdAtNanos INTEGER NOT NULL,
                        updatedAtSeconds INTEGER NOT NULL,
                        updatedAtNanos INTEGER NOT NULL,
                        PRIMARY KEY(userId, paymentId)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_payments_cache_userId_paymentDate ON payments_cache(userId, paymentDate)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_payments_cache_userId_updatedAtSeconds ON payments_cache(userId, updatedAtSeconds)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS allocations_cache (
                        userId TEXT NOT NULL,
                        allocationId TEXT NOT NULL,
                        paymentId TEXT NOT NULL,
                        periodType TEXT NOT NULL,
                        periodStart TEXT NOT NULL,
                        periodEnd TEXT NOT NULL,
                        allocatedAmountPaise INTEGER NOT NULL,
                        periodKey TEXT NOT NULL,
                        periodName TEXT NOT NULL,
                        recurringCycleId TEXT NOT NULL,
                        createdAtSeconds INTEGER NOT NULL,
                        createdAtNanos INTEGER NOT NULL,
                        PRIMARY KEY(userId, allocationId)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_allocations_cache_userId_paymentId ON allocations_cache(userId, paymentId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_allocations_cache_userId_periodStart_periodEnd ON allocations_cache(userId, periodStart, periodEnd)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_allocations_cache_userId_createdAtSeconds ON allocations_cache(userId, createdAtSeconds)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS custom_periods_cache (
                        userId TEXT NOT NULL,
                        periodId TEXT NOT NULL,
                        periodName TEXT NOT NULL,
                        periodStart TEXT NOT NULL,
                        periodEnd TEXT NOT NULL,
                        periodKey TEXT NOT NULL,
                        recurringCycleId TEXT NOT NULL,
                        createdAtSeconds INTEGER NOT NULL,
                        createdAtNanos INTEGER NOT NULL,
                        updatedAtSeconds INTEGER NOT NULL,
                        updatedAtNanos INTEGER NOT NULL,
                        PRIMARY KEY(userId, periodId)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_custom_periods_cache_userId_periodStart_periodEnd ON custom_periods_cache(userId, periodStart, periodEnd)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS sync_checkpoints (
                        userId TEXT NOT NULL PRIMARY KEY,
                        milkUpdatedSeconds INTEGER NOT NULL,
                        milkUpdatedNanos INTEGER NOT NULL,
                        paymentUpdatedSeconds INTEGER NOT NULL,
                        paymentUpdatedNanos INTEGER NOT NULL,
                        allocCreatedSeconds INTEGER NOT NULL,
                        allocCreatedNanos INTEGER NOT NULL,
                        periodUpdatedSeconds INTEGER NOT NULL,
                        periodUpdatedNanos INTEGER NOT NULL,
                        lastFullReconcileMs INTEGER NOT NULL,
                        lastProfileHash TEXT NOT NULL,
                        bootstrapped INTEGER NOT NULL
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS dashboard_snapshots (
                        userId TEXT NOT NULL PRIMARY KEY,
                        todayDateIso TEXT NOT NULL,
                        todayMilkMl INTEGER NOT NULL,
                        todayEarningsPaise INTEGER NOT NULL,
                        thisMonthMilkMl INTEGER NOT NULL,
                        thisMonthEarningsPaise INTEGER NOT NULL,
                        overallMilkEarningsPaise INTEGER NOT NULL,
                        overallPaymentReceivedPaise INTEGER NOT NULL,
                        overallPendingPaise INTEGER NOT NULL,
                        unallocatedAdvancePaise INTEGER NOT NULL,
                        cachedAtMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): DoodhDiaryLocalDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    DoodhDiaryLocalDatabase::class.java,
                    "doodhdiary_local_queue.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
