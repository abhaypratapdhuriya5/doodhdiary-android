package com.example.repositories

import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.CachedAllocationEntity
import com.example.data.CachedCustomPeriodEntity
import com.example.data.CachedDashboardSnapshotEntity
import com.example.data.CachedMilkEntryEntity
import com.example.data.CachedPaymentEntity
import com.example.data.ConflictRecordEntity
import com.example.data.DoodhDiaryLocalDatabase
import com.example.data.LocalPreferencesManager
import com.example.data.MilkAggregateRow
import com.example.data.SyncCheckpointEntity
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.example.models.CustomPeriod
import com.example.models.MilkEntry
import com.example.models.PaymentAllocation
import com.example.models.PaymentRecord
import com.example.models.PeriodType
import com.example.models.SyncConflict
import com.example.models.UserSettings
import com.example.utilities.DairyDate
import com.example.utilities.MoneyMath
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.UUID

data class SyncSnapshotMetadata(
    val hasPendingWrites: Boolean = false,
    val isFromCache: Boolean = false
)

data class AllocationDraft(
    val periodType: PeriodType,
    val periodStart: String,
    val periodEnd: String,
    val allocatedAmountPaise: Long,
    val periodKey: String = "",
    val periodName: String = "",
    val recurringCycleId: String = ""
)

data class ReportRangeData(
    val milkEntries: List<MilkEntry>,
    val payments: List<PaymentRecord>,
    val allocations: List<PaymentAllocation>
)

/**
 * Single authoritative repository bridging Cloud Firestore (UID-isolated, persistent offline cache),
 * incremental delta sync via DairySyncEngine, and the indexed local Room cache for instant UI/paging.
 * Always connects to the provisioned named database ID from R.string.firestore_database_id.
 */
class DairyRepository(
    private val context: Context,
    private val db: FirebaseFirestore,
    private val localDb: DoodhDiaryLocalDatabase,
    private val localPrefs: LocalPreferencesManager,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        context = context.applicationContext,
        db = createConfiguredFirestore(context.applicationContext),
        localDb = DoodhDiaryLocalDatabase.getInstance(context.applicationContext),
        localPrefs = LocalPreferencesManager(context.applicationContext)
    )

    private val syncEngine = DairySyncEngine(
        db = db,
        localDb = localDb,
        auth = auth,
        onFirestoreError = { error, op, path -> handleFirestoreError(error, op, path) }
    )

    private fun requireUserId(expectedUserId: String? = null): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing cloud data.")
        if (expectedUserId != null) {
            check(uid == expectedUserId) { "Signed-in user changed; refusing cross-user operation." }
        }
        return uid
    }

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    // --- INCREMENTAL DELTA SYNC & BOUNDED LIVE TAIL LISTENERS ---

    suspend fun syncDeltaFromCloud(
        userId: String,
        forceReconcileDeletes: Boolean = false
    ): Result<SyncDeltaResult> = syncEngine.syncDeltaFromCloud(userId, forceReconcileDeletes)

    suspend fun refreshDashboardSnapshot(userId: String): CachedDashboardSnapshotEntity =
        syncEngine.refreshDashboardSnapshot(userId)

    /**
     * Bounded real-time listener on the 30 most recently updated milk entries (MetadataChanges.EXCLUDE).
     * Upserts changes into Room so local lists, SQL totals, and charts refresh without downloading history.
     */
    fun observeRecentMilkUpdates(userId: String): Flow<SyncSnapshotMetadata> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/milkEntries"
        emitAll(
            userDoc(uid).collection("milkEntries")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .limit(MILK_TAIL_LIMIT)
                .snapshots(MetadataChanges.EXCLUDE)
                .map { snap ->
                    val entities = snap.documents.mapNotNull { doc ->
                        doc.toObject(
                            MilkEntry::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )?.let { CachedMilkEntryEntity.fromModel(uid, it) }
                    }
                    if (entities.isNotEmpty()) {
                        localDb.milkCacheDao().upsertAll(entities)
                        val maxTs = entities.maxWithOrNull(
                            compareBy<CachedMilkEntryEntity> { it.updatedAtSeconds }
                                .thenBy { it.updatedAtNanos }
                        )
                        if (maxTs != null && !snap.metadata.hasPendingWrites()) {
                            syncEngine.updateCheckpointTimestamp(
                                uid, "milkEntries", maxTs.updatedAtSeconds, maxTs.updatedAtNanos
                            )
                        }
                    }
                    SyncSnapshotMetadata(
                        hasPendingWrites = snap.metadata.hasPendingWrites(),
                        isFromCache = snap.metadata.isFromCache
                    )
                }
                .catch { error ->
                    logStreamErrorIfSignedIn(error, uid, path)
                    throw error
                }
        )
    }.flowOn(Dispatchers.IO)

    fun observeRecentPaymentUpdates(userId: String): Flow<SyncSnapshotMetadata> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/payments"
        emitAll(
            userDoc(uid).collection("payments")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .limit(PAYMENT_TAIL_LIMIT)
                .snapshots(MetadataChanges.EXCLUDE)
                .map { snap ->
                    val entities = snap.documents.mapNotNull { doc ->
                        doc.toObject(
                            PaymentRecord::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )?.let { CachedPaymentEntity.fromModel(uid, it) }
                    }
                    if (entities.isNotEmpty()) {
                        localDb.paymentCacheDao().upsertAll(entities)
                        val maxTs = entities.maxWithOrNull(
                            compareBy<CachedPaymentEntity> { it.updatedAtSeconds }
                                .thenBy { it.updatedAtNanos }
                        )
                        if (maxTs != null && !snap.metadata.hasPendingWrites()) {
                            syncEngine.updateCheckpointTimestamp(
                                uid, "payments", maxTs.updatedAtSeconds, maxTs.updatedAtNanos
                            )
                        }
                    }
                    SyncSnapshotMetadata(
                        hasPendingWrites = snap.metadata.hasPendingWrites(),
                        isFromCache = snap.metadata.isFromCache
                    )
                }
                .catch { error ->
                    logStreamErrorIfSignedIn(error, uid, path)
                    throw error
                }
        )
    }.flowOn(Dispatchers.IO)

    fun observeRecentAllocationUpdates(userId: String): Flow<Unit> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/paymentAllocations"
        emitAll(
            userDoc(uid).collection("paymentAllocations")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(ALLOCATION_TAIL_LIMIT)
                .snapshots(MetadataChanges.EXCLUDE)
                .map { snap ->
                    val entities = snap.documents.mapNotNull { doc ->
                        doc.toObject(
                            PaymentAllocation::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )?.let { CachedAllocationEntity.fromModel(uid, it) }
                    }
                    if (entities.isNotEmpty()) {
                        localDb.allocationCacheDao().upsertAll(entities)
                        val maxTs = entities.maxWithOrNull(
                            compareBy<CachedAllocationEntity> { it.createdAtSeconds }
                                .thenBy { it.createdAtNanos }
                        )
                        if (maxTs != null && !snap.metadata.hasPendingWrites()) {
                            syncEngine.updateCheckpointTimestamp(
                                uid, "paymentAllocations", maxTs.createdAtSeconds, maxTs.createdAtNanos
                            )
                        }
                    }
                }
                .catch { error ->
                    logStreamErrorIfSignedIn(error, uid, path)
                    throw error
                }
        )
    }.flowOn(Dispatchers.IO)

    fun observeCustomPeriodUpdatesFromCloud(userId: String): Flow<Unit> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/customPeriods"
        emitAll(
            userDoc(uid).collection("customPeriods")
                .limit(CUSTOM_PERIOD_LIMIT)
                .snapshots(MetadataChanges.EXCLUDE)
                .map { snap ->
                    val entities = snap.documents.mapNotNull { doc ->
                        doc.toObject(
                            CustomPeriod::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )?.let { CachedCustomPeriodEntity.fromModel(uid, it) }
                    }
                    if (entities.isNotEmpty()) {
                        localDb.customPeriodCacheDao().upsertAll(entities)
                    }
                }
                .catch { error ->
                    logStreamErrorIfSignedIn(error, uid, path)
                    throw error
                }
        )
    }.flowOn(Dispatchers.IO)

    fun observeSettings(userId: String): Flow<UserSettings> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/settings/profile"
        emitAll(
            userDoc(uid).collection("settings").document("profile")
                .snapshots(MetadataChanges.EXCLUDE)
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(
                            UserSettings::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ) ?: UserSettings()
                    } else {
                        UserSettings()
                    }
                }
                .catch { error ->
                    logStreamErrorIfSignedIn(error, uid, path)
                    throw error
                }
        )
    }

    // --- INDEXED LOCAL ROOM QUERIES (INSTANT STARTUP, PAGING, EXACT SQL TOTALS) ---

    suspend fun getCachedDashboardSnapshot(userId: String): CachedDashboardSnapshotEntity? =
        withContext(Dispatchers.IO) { localDb.syncMetaDao().getSnapshot(userId) }

    fun observeAllTimeEarningsPaise(userId: String): Flow<Long> =
        localDb.milkCacheDao().observeAllTimeEarningsPaise(userId)

    fun observeAllTimeReceivedPaise(userId: String): Flow<Long> =
        localDb.paymentCacheDao().observeAllTimeReceivedPaise(userId)

    fun observeAllTimeAllocatedPaise(userId: String): Flow<Long> =
        localDb.allocationCacheDao().observeTotalAllocatedForValidPayments(userId)

    fun observeMilkRangeAggregate(userId: String, startIso: String, endIso: String): Flow<MilkAggregateRow> =
        localDb.milkCacheDao().observeRangeAggregate(userId, startIso, endIso)

    fun observeMilkEntriesInRange(userId: String, startIso: String, endIso: String): Flow<List<MilkEntry>> =
        localDb.milkCacheDao().observeInRange(userId, startIso, endIso)
            .map { rows -> rows.map { it.toModel() } }
            .flowOn(Dispatchers.IO)

    fun observePaymentsInRange(userId: String, startIso: String, endIso: String): Flow<List<PaymentRecord>> =
        localDb.paymentCacheDao().observeInRange(userId, startIso, endIso)
            .map { rows -> rows.map { it.toModel() } }
            .flowOn(Dispatchers.IO)

    fun observeAllocationsCoveringRange(userId: String, startIso: String, endIso: String): Flow<List<PaymentAllocation>> =
        localDb.allocationCacheDao().observeCoveringRange(userId, startIso, endIso)
            .map { rows -> rows.map { it.toModel() } }
            .flowOn(Dispatchers.IO)

    fun observeAllocationsSince(userId: String, sinceIso: String): Flow<List<PaymentAllocation>> =
        localDb.allocationCacheDao().observeSince(userId, sinceIso)
            .map { rows -> rows.map { it.toModel() } }
            .flowOn(Dispatchers.IO)

    fun observeCustomPeriodsFromCache(userId: String): Flow<List<CustomPeriod>> =
        localDb.customPeriodCacheDao().observeAll(userId)
            .map { rows -> rows.map { it.toModel() } }
            .flowOn(Dispatchers.IO)

    fun observeRecentMilkEntries(userId: String, limit: Int): Flow<List<MilkEntry>> =
        localDb.milkCacheDao().observePaged(userId, limit)
            .map { rows -> rows.map { it.toModel() } }
            .flowOn(Dispatchers.IO)

    fun observePagedMilkEntries(
        userId: String,
        startDate: String?,
        endDate: String?,
        searchQuery: String,
        limit: Int
    ): Flow<List<MilkEntry>> {
        val pattern = searchQuery.trim().lowercase().takeIf { it.isNotEmpty() }?.let { "%$it%" }
        return localDb.milkCacheDao().observeFilteredPaged(userId, startDate, endDate, pattern, limit)
            .map { rows -> rows.map { it.toModel() } }
            .flowOn(Dispatchers.IO)
    }

    fun observeFilteredMilkCount(
        userId: String,
        startDate: String?,
        endDate: String?,
        searchQuery: String
    ): Flow<Int> {
        val pattern = searchQuery.trim().lowercase().takeIf { it.isNotEmpty() }?.let { "%$it%" }
        return localDb.milkCacheDao().observeFilteredCount(userId, startDate, endDate, pattern)
    }

    fun observeFilteredMilkAggregate(
        userId: String,
        startDate: String?,
        endDate: String?,
        searchQuery: String
    ): Flow<MilkAggregateRow> {
        val pattern = searchQuery.trim().lowercase().takeIf { it.isNotEmpty() }?.let { "%$it%" }
        return localDb.milkCacheDao().observeFilteredAggregate(userId, startDate, endDate, pattern)
    }

    fun observePagedPayments(userId: String, limit: Int): Flow<List<PaymentRecord>> =
        localDb.paymentCacheDao().observePaged(userId, limit)
            .map { rows -> rows.map { it.toModel() } }
            .flowOn(Dispatchers.IO)

    fun observePaymentsCount(userId: String): Flow<Int> =
        localDb.paymentCacheDao().observeCount(userId)

    fun observeAllocationsForPaymentIds(userId: String, paymentIds: List<String>): Flow<List<PaymentAllocation>> {
        if (paymentIds.isEmpty()) return kotlinx.coroutines.flow.flowOf(emptyList())
        return localDb.allocationCacheDao().observeForPaymentIds(userId, paymentIds.take(500))
            .map { rows -> rows.map { it.toModel() } }
            .flowOn(Dispatchers.IO)
    }

    suspend fun getAllocationsForPayment(userId: String, paymentId: String): List<PaymentAllocation> =
        withContext(Dispatchers.IO) {
            localDb.allocationCacheDao().getForPaymentId(userId, paymentId).map { it.toModel() }
        }

    /**
     * Queries exact [startIso..endIso] data for Reports & PDF/CSV exports off the main thread.
     * Refreshes that date window from Firestore if online (timeout-guarded) so historical ranges stay fresh.
     */
    suspend fun fetchRangeForReportOrExport(
        userId: String,
        startIso: String,
        endIso: String
    ): ReportRangeData = withContext(Dispatchers.IO) {
        val uid = requireUserId(userId)
        withTimeoutOrNull(REPORT_CLOUD_TIMEOUT_MS) {
            runCatching {
                val milkSnap = userDoc(uid).collection("milkEntries")
                    .whereGreaterThanOrEqualTo("date", startIso)
                    .whereLessThanOrEqualTo("date", endIso)
                    .get()
                    .await()
                val milkEntities = milkSnap.documents.mapNotNull { doc ->
                    doc.toObject(MilkEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?.let { CachedMilkEntryEntity.fromModel(uid, it) }
                }
                if (milkEntities.isNotEmpty()) localDb.milkCacheDao().upsertAll(milkEntities)

                val paySnap = userDoc(uid).collection("payments")
                    .whereGreaterThanOrEqualTo("paymentDate", startIso)
                    .whereLessThanOrEqualTo("paymentDate", endIso)
                    .get()
                    .await()
                val payEntities = paySnap.documents.mapNotNull { doc ->
                    doc.toObject(PaymentRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?.let { CachedPaymentEntity.fromModel(uid, it) }
                }
                if (payEntities.isNotEmpty()) localDb.paymentCacheDao().upsertAll(payEntities)
            }
        }

        val milkEntries = localDb.milkCacheDao().getInRange(uid, startIso, endIso).map { it.toModel() }
        val payments = localDb.paymentCacheDao().getInRange(uid, startIso, endIso).map { it.toModel() }
        val allocations = localDb.allocationCacheDao().getCoveringRange(uid, startIso, endIso).map { it.toModel() }
        ReportRangeData(
            milkEntries = milkEntries,
            payments = payments,
            allocations = allocations
        )
    }

    fun observeConflicts(userId: String): Flow<List<SyncConflict>> =
        localDb.conflictRecordDao().observeUnresolved(userId).map { list ->
            list.map { e ->
                SyncConflict(
                    conflictId = e.conflictId,
                    entityType = e.entityType,
                    entityId = e.entityId,
                    localSummary = e.localSummary,
                    cloudSummary = e.cloudSummary,
                    localUpdatedMillis = e.localUpdatedMillis,
                    cloudUpdatedMillis = e.cloudUpdatedMillis,
                    localPayloadJson = e.localPayloadJson,
                    resolved = e.resolved
                )
            }
        }

    // --- USER PROFILE & SETTINGS ---

    suspend fun ensureUserProfileExists(userId: String, displayName: String?, email: String?): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val safeName = displayName?.take(80) ?: ""
            val safeEmail = email?.take(120) ?: ""
            val profileHash = "$safeName|$safeEmail"

            // Skip redundant cloud read/write when profile already synced on this device
            val checkpoint = localDb.syncMetaDao().getCheckpoint(uid)
            if (checkpoint != null && checkpoint.lastProfileHash == profileHash) {
                return Result.success(Unit)
            }

            val userRef = userDoc(uid)
            val snap = runCatching { userRef.get().await() }.getOrNull()
            if (snap == null || !snap.exists()) {
                userRef.set(
                    mapOf(
                        "displayName" to safeName,
                        "email" to safeEmail,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    ),
                    SetOptions.merge()
                ).await()
            } else {
                userRef.update(
                    mapOf(
                        "displayName" to safeName,
                        "email" to safeEmail,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val updatedCheckpoint = (checkpoint ?: SyncCheckpointEntity(userId = uid))
                .copy(lastProfileHash = profileHash)
            localDb.syncMetaDao().upsertCheckpoint(updatedCheckpoint)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateSettings(userId: String, settings: UserSettings): Result<Unit> {
        val path = "users/$userId/settings/profile"
        return try {
            val uid = requireUserId(userId)
            require(settings.lastUsedMilkRatePaise in 0L..10_000_000L) { "Invalid default milk rate" }
            val cleanCycleDays = settings.resolvedCycleEndDays().map { it.toLong() }
            localPrefs.cacheAppearance(settings.resolvedTheme(), settings.resolvedLanguage())
            val payload = mapOf(
                "paymentSchedule" to settings.paymentSchedule,
                "weekStartingDay" to settings.weekStartingDay,
                "customCycleEndDays" to cleanCycleDays,
                "activeRecurringCycleId" to settings.activeRecurringCycleId.take(64),
                "customCycleName" to settings.customCycleName.take(64),
                "language" to settings.language,
                "theme" to settings.theme,
                "lastUsedMilkRatePaise" to settings.lastUsedMilkRatePaise,
                "currency" to "INR",
                "updatedAt" to FieldValue.serverTimestamp()
            )
            userDoc(uid).collection("settings").document("profile")
                .set(payload, SetOptions.merge())
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- SAVED CUSTOM SETTLEMENT PERIODS ---

    suspend fun saveCustomPeriod(
        userId: String,
        existingPeriodId: String? = null,
        periodName: String,
        periodStart: String,
        periodEnd: String,
        recurringCycleId: String = ""
    ): Result<String> {
        val periodId = existingPeriodId ?: "cp_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val path = "users/$userId/customPeriods/$periodId"
        return try {
            val uid = requireUserId(userId)
            val trimmedName = periodName.trim().take(80)
            require(trimmedName.isNotEmpty()) { "Period name is required" }
            require(DairyDate.parseIso(periodStart) != null) { "Invalid start date" }
            require(DairyDate.parseIso(periodEnd) != null) { "Invalid end date" }
            require(periodStart <= periodEnd) { "Start date cannot be after end date" }

            val periodKey = DairyDate.buildCustomPeriodKey(periodStart, periodEnd)
            val cleanCycleId = recurringCycleId.trim().take(64)
            val nowTs = Timestamp.now()

            localDb.customPeriodCacheDao().upsert(
                CachedCustomPeriodEntity.fromModel(
                    uid,
                    CustomPeriod(
                        periodId = periodId,
                        periodName = trimmedName,
                        periodStart = periodStart,
                        periodEnd = periodEnd,
                        periodKey = periodKey,
                        recurringCycleId = cleanCycleId,
                        createdAt = nowTs,
                        updatedAt = nowTs
                    )
                )
            )

            val docRef = userDoc(uid).collection("customPeriods").document(periodId)
            if (existingPeriodId == null) {
                docRef.set(
                    mapOf(
                        "periodName" to trimmedName,
                        "periodStart" to periodStart,
                        "periodEnd" to periodEnd,
                        "periodKey" to periodKey,
                        "recurringCycleId" to cleanCycleId,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.update(
                    mapOf(
                        "periodName" to trimmedName,
                        "periodStart" to periodStart,
                        "periodEnd" to periodEnd,
                        "periodKey" to periodKey,
                        "recurringCycleId" to cleanCycleId,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(periodId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteCustomPeriod(userId: String, periodId: String): Result<Unit> {
        val path = "users/$userId/customPeriods/$periodId"
        return try {
            val uid = requireUserId(userId)
            localDb.customPeriodCacheDao().deleteById(uid, periodId)
            userDoc(uid).collection("customPeriods").document(periodId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- MILK ENTRIES (EXACT PAISE & MILLILITRES) ---

    suspend fun addMilkEntry(
        userId: String,
        date: String,
        quantityMl: Long,
        ratePaisePerLitre: Long,
        notes: String
    ): Result<String> {
        val entryId = "milk_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val path = "users/$userId/milkEntries/$entryId"
        return try {
            val uid = requireUserId(userId)
            require(DairyDate.parseIso(date) != null) { "Invalid date format" }
            require(quantityMl in 1L..50_000_000L) { "Quantity must be greater than zero" }
            require(ratePaisePerLitre in 0L..10_000_000L) { "Rate must not be negative" }
            val trimmedNotes = notes.trim().take(300)
            val amountPaise = MoneyMath.calculateAmountPaise(quantityMl, ratePaisePerLitre)
            val deviceId = localPrefs.getOrCreateDeviceId()
            val nowTs = Timestamp.now()

            // Immediate local cache write for instant UI responsiveness (online & offline)
            localDb.milkCacheDao().upsert(
                CachedMilkEntryEntity.fromModel(
                    uid,
                    MilkEntry(
                        entryId = entryId,
                        date = date,
                        quantityMl = quantityMl,
                        ratePaisePerLitre = ratePaisePerLitre,
                        amountPaise = amountPaise,
                        notes = trimmedNotes,
                        version = 1L,
                        updatedByDeviceId = deviceId,
                        createdAt = nowTs,
                        updatedAt = nowTs
                    )
                )
            )
            syncEngine.refreshDashboardSnapshot(uid)

            val payload = mapOf(
                "date" to date,
                "quantityMl" to quantityMl,
                "ratePaisePerLitre" to ratePaisePerLitre,
                "amountPaise" to amountPaise,
                "notes" to trimmedNotes,
                "version" to 1L,
                "updatedByDeviceId" to deviceId,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            userDoc(uid).collection("milkEntries").document(entryId).set(payload).await()

            runCatching {
                userDoc(uid).collection("settings").document("profile")
                    .set(
                        mapOf(
                            "lastUsedMilkRatePaise" to ratePaisePerLitre,
                            "updatedAt" to FieldValue.serverTimestamp()
                        ),
                        SetOptions.merge()
                    )
            }
            Result.success(entryId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateMilkEntry(
        userId: String,
        existingEntry: MilkEntry,
        newDate: String,
        newQuantityMl: Long,
        newRatePaisePerLitre: Long,
        newNotes: String,
        forceOverwrite: Boolean = false
    ): Result<Boolean> {
        val path = "users/$userId/milkEntries/${existingEntry.entryId}"
        return try {
            val uid = requireUserId(userId)
            require(existingEntry.entryId.isNotBlank()) { "Entry ID required" }
            require(DairyDate.parseIso(newDate) != null) { "Invalid date format" }
            require(newQuantityMl in 1L..50_000_000L) { "Quantity must be greater than zero" }
            require(newRatePaisePerLitre in 0L..10_000_000L) { "Rate must not be negative" }

            val newAmountPaise = MoneyMath.calculateAmountPaise(newQuantityMl, newRatePaisePerLitre)
            val trimmedNotes = newNotes.trim().take(300)
            val deviceId = localPrefs.getOrCreateDeviceId()
            val docRef = userDoc(uid).collection("milkEntries").document(existingEntry.entryId)

            if (!forceOverwrite) {
                val cachedEntry = localDb.milkCacheDao().getById(uid, existingEntry.entryId)?.toModel()
                val latestEntry = if (cachedEntry != null &&
                    cachedEntry.version > existingEntry.version &&
                    cachedEntry.updatedByDeviceId != deviceId
                ) {
                    cachedEntry
                } else {
                    withTimeoutOrNull(CONFLICT_CHECK_TIMEOUT_MS) {
                        runCatching {
                            docRef.get(Source.SERVER).await().toObject(
                                MilkEntry::class.java,
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                            )
                        }.getOrNull()
                    }
                }

                if (latestEntry != null &&
                    latestEntry.version > existingEntry.version &&
                    latestEntry.updatedByDeviceId != deviceId
                ) {
                    val localJson = JSONObject().apply {
                        put("date", newDate)
                        put("quantityMl", newQuantityMl)
                        put("ratePaisePerLitre", newRatePaisePerLitre)
                        put("notes", trimmedNotes)
                        put("nextVersion", latestEntry.version + 1L)
                    }.toString()

                    localDb.conflictRecordDao().upsert(
                        ConflictRecordEntity(
                            conflictId = "conflict_${existingEntry.entryId}_${System.currentTimeMillis()}",
                            userId = uid,
                            entityType = "MILK_ENTRY",
                            entityId = existingEntry.entryId,
                            localSummary = "${DairyDate.formatIsoDisplay(newDate)} • ${MoneyMath.formatLitres(newQuantityMl)} @ ${MoneyMath.formatRupees(newRatePaisePerLitre)} = ${MoneyMath.formatRupees(newAmountPaise)}",
                            cloudSummary = "${DairyDate.formatIsoDisplay(latestEntry.date)} • ${MoneyMath.formatLitres(latestEntry.quantityMl)} @ ${MoneyMath.formatRupees(latestEntry.ratePaisePerLitre)} = ${MoneyMath.formatRupees(latestEntry.amountPaise)}",
                            localUpdatedMillis = System.currentTimeMillis(),
                            cloudUpdatedMillis = latestEntry.updatedAt?.toDate()?.time ?: System.currentTimeMillis(),
                            localPayloadJson = localJson,
                            resolved = false
                        )
                    )
                    return Result.success(false)
                }
            }

            val nextVersion = existingEntry.version + 1L
            localDb.milkCacheDao().upsert(
                CachedMilkEntryEntity.fromModel(
                    uid,
                    existingEntry.copy(
                        date = newDate,
                        quantityMl = newQuantityMl,
                        ratePaisePerLitre = newRatePaisePerLitre,
                        amountPaise = newAmountPaise,
                        notes = trimmedNotes,
                        version = nextVersion,
                        updatedByDeviceId = deviceId,
                        updatedAt = Timestamp.now()
                    )
                )
            )
            syncEngine.refreshDashboardSnapshot(uid)

            docRef.update(
                mapOf(
                    "date" to newDate,
                    "quantityMl" to newQuantityMl,
                    "ratePaisePerLitre" to newRatePaisePerLitre,
                    "amountPaise" to newAmountPaise,
                    "notes" to trimmedNotes,
                    "version" to nextVersion,
                    "updatedByDeviceId" to deviceId,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMilkEntry(userId: String, entry: MilkEntry): Result<Unit> {
        val path = "users/$userId/milkEntries/${entry.entryId}"
        return try {
            val uid = requireUserId(userId)
            localDb.milkCacheDao().deleteById(uid, entry.entryId)
            syncEngine.refreshDashboardSnapshot(uid)
            userDoc(uid).collection("milkEntries").document(entry.entryId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- PAYMENTS & PERIOD ALLOCATIONS ---

    suspend fun savePaymentWithAllocations(
        userId: String,
        existingPaymentId: String? = null,
        existingVersion: Long = 0L,
        paymentDate: String,
        amountPaise: Long,
        note: String,
        allocations: List<AllocationDraft>,
        previousAllocationIds: List<String> = emptyList()
    ): Result<String> {
        val paymentId = existingPaymentId ?: "pay_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val path = "users/$userId/payments/$paymentId"
        return try {
            val uid = requireUserId(userId)
            require(DairyDate.parseIso(paymentDate) != null) { "Invalid payment date" }
            require(amountPaise in 1L..500_000_000L) { "Payment amount must be greater than zero" }
            val validAllocs = allocations.filter { it.allocatedAmountPaise > 0L }
            validAllocs.forEach { draft ->
                require(DairyDate.parseIso(draft.periodStart) != null && DairyDate.parseIso(draft.periodEnd) != null) {
                    "Invalid allocation period dates"
                }
                require(draft.periodStart <= draft.periodEnd) {
                    "Allocation period start cannot be after end"
                }
            }
            val totalAllocated = validAllocs.sumOf { it.allocatedAmountPaise }
            require(totalAllocated <= amountPaise) {
                "Total allocated amount cannot exceed actual payment received"
            }

            val trimmedNote = note.trim().take(300)
            val deviceId = localPrefs.getOrCreateDeviceId()
            val nextVersion = if (existingPaymentId == null) 1L else existingVersion + 1L
            val nowTs = Timestamp.now()

            val generatedAllocs = validAllocs.map { draft ->
                val allocId = "alloc_${UUID.randomUUID().toString().replace("-", "").take(16)}"
                val stableKey = draft.periodKey.ifBlank {
                    "${draft.periodType.name}:${draft.periodStart}:${draft.periodEnd}"
                }.take(64)
                draft to PaymentAllocation(
                    allocationId = allocId,
                    paymentId = paymentId,
                    periodType = draft.periodType.name,
                    periodStart = draft.periodStart,
                    periodEnd = draft.periodEnd,
                    allocatedAmountPaise = draft.allocatedAmountPaise,
                    periodKey = stableKey,
                    periodName = draft.periodName.trim().take(80),
                    recurringCycleId = draft.recurringCycleId.trim().take(64),
                    createdAt = nowTs
                )
            }

            // Update Room immediately for zero-latency feedback
            localDb.paymentCacheDao().upsert(
                CachedPaymentEntity.fromModel(
                    uid,
                    PaymentRecord(
                        paymentId = paymentId,
                        paymentDate = paymentDate,
                        amountPaise = amountPaise,
                        note = trimmedNote,
                        version = nextVersion,
                        updatedByDeviceId = deviceId,
                        createdAt = nowTs,
                        updatedAt = nowTs
                    )
                )
            )
            if (existingPaymentId != null) {
                localDb.allocationCacheDao().deleteByPaymentId(uid, paymentId)
            }
            if (generatedAllocs.isNotEmpty()) {
                localDb.allocationCacheDao().upsertAll(
                    generatedAllocs.map { (_, model) -> CachedAllocationEntity.fromModel(uid, model) }
                )
            }
            syncEngine.refreshDashboardSnapshot(uid)

            val batch = db.batch()
            val paymentRef = userDoc(uid).collection("payments").document(paymentId)
            if (existingPaymentId == null) {
                batch.set(
                    paymentRef,
                    mapOf(
                        "paymentDate" to paymentDate,
                        "amountPaise" to amountPaise,
                        "note" to trimmedNote,
                        "version" to 1L,
                        "updatedByDeviceId" to deviceId,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.update(
                    paymentRef,
                    mapOf(
                        "paymentDate" to paymentDate,
                        "amountPaise" to amountPaise,
                        "note" to trimmedNote,
                        "version" to nextVersion,
                        "updatedByDeviceId" to deviceId,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                previousAllocationIds.forEach { oldAllocId ->
                    batch.delete(userDoc(uid).collection("paymentAllocations").document(oldAllocId))
                }
            }

            generatedAllocs.forEach { (_, model) ->
                val allocRef = userDoc(uid).collection("paymentAllocations").document(model.allocationId)
                batch.set(
                    allocRef,
                    mapOf(
                        "paymentId" to paymentId,
                        "periodType" to model.periodType,
                        "periodStart" to model.periodStart,
                        "periodEnd" to model.periodEnd,
                        "periodKey" to model.periodKey,
                        "periodName" to model.periodName,
                        "recurringCycleId" to model.recurringCycleId,
                        "allocatedAmountPaise" to model.allocatedAmountPaise,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            batch.commit().await()
            Result.success(paymentId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deletePayment(
        userId: String,
        paymentId: String,
        allocationIds: List<String>
    ): Result<Unit> {
        val path = "users/$userId/payments/$paymentId"
        return try {
            val uid = requireUserId(userId)
            localDb.paymentCacheDao().deleteById(uid, paymentId)
            localDb.allocationCacheDao().deleteByPaymentId(uid, paymentId)
            syncEngine.refreshDashboardSnapshot(uid)

            val batch = db.batch()
            batch.delete(userDoc(uid).collection("payments").document(paymentId))
            allocationIds.forEach { allocId ->
                batch.delete(userDoc(uid).collection("paymentAllocations").document(allocId))
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- CONFLICT RESOLUTION ---

    suspend fun resolveConflictKeepCloud(conflictId: String) {
        localDb.conflictRecordDao().markResolved(conflictId)
    }

    suspend fun resolveConflictApplyLocal(userId: String, conflict: SyncConflict): Result<Unit> {
        return try {
            val uid = requireUserId(userId)
            val json = JSONObject(conflict.localPayloadJson)
            if (conflict.entityType == "MILK_ENTRY") {
                val date = json.getString("date")
                val qty = json.getLong("quantityMl")
                val rate = json.getLong("ratePaisePerLitre")
                val notes = json.optString("notes", "")
                val nextVersion = json.optLong("nextVersion", 2L)
                val amount = MoneyMath.calculateAmountPaise(qty, rate)
                val deviceId = localPrefs.getOrCreateDeviceId()

                localDb.milkCacheDao().upsert(
                    CachedMilkEntryEntity.fromModel(
                        uid,
                        MilkEntry(
                            entryId = conflict.entityId,
                            date = date,
                            quantityMl = qty,
                            ratePaisePerLitre = rate,
                            amountPaise = amount,
                            notes = notes,
                            version = nextVersion,
                            updatedByDeviceId = deviceId,
                            updatedAt = Timestamp.now()
                        )
                    )
                )
                syncEngine.refreshDashboardSnapshot(uid)

                userDoc(uid).collection("milkEntries").document(conflict.entityId).update(
                    mapOf(
                        "date" to date,
                        "quantityMl" to qty,
                        "ratePaisePerLitre" to rate,
                        "amountPaise" to amount,
                        "notes" to notes,
                        "version" to nextVersion,
                        "updatedByDeviceId" to deviceId,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            localDb.conflictRecordDao().markResolved(conflict.conflictId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$userId/milkEntries/${conflict.entityId}")
            Result.failure(e)
        }
    }

    // --- MANUAL SYNC & PERMANENT ACCOUNT DATA DELETION ---

    suspend fun triggerManualSync(userId: String): Result<Unit> {
        return try {
            requireUserId(userId)
            withTimeoutOrNull(8_000L) {
                db.waitForPendingWrites().await()
            }
            syncEngine.syncDeltaFromCloud(userId, forceReconcileDeletes = true).getOrThrow()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$userId")
            Result.failure(e)
        }
    }

    suspend fun deleteAllUserCloudData(userId: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val subCollections = listOf("milkEntries", "payments", "paymentAllocations", "customPeriods", "settings")
            for (col in subCollections) {
                val docs = userDoc(uid).collection(col).get().await().documents
                docs.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { batch.delete(it.reference) }
                    batch.commit().await()
                }
            }
            userDoc(uid).delete().await()
            localDb.conflictRecordDao().deleteAllForUser(uid)
            localDb.milkCacheDao().deleteAllForUser(uid)
            localDb.paymentCacheDao().deleteAllForUser(uid)
            localDb.allocationCacheDao().deleteAllForUser(uid)
            localDb.customPeriodCacheDao().deleteAllForUser(uid)
            localDb.syncMetaDao().deleteCheckpoint(uid)
            localDb.syncMetaDao().deleteSnapshot(uid)

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun logStreamErrorIfSignedIn(error: Throwable, uid: String, path: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, OperationType.LIST, path)
        }
    }

    companion object {
        private const val TAG = "DairyRepository"
        private const val MILK_TAIL_LIMIT = 30L
        private const val PAYMENT_TAIL_LIMIT = 20L
        private const val ALLOCATION_TAIL_LIMIT = 30L
        private const val CUSTOM_PERIOD_LIMIT = 100L
        private const val CONFLICT_CHECK_TIMEOUT_MS = 2_500L
        private const val REPORT_CLOUD_TIMEOUT_MS = 4_000L

        fun createConfiguredFirestore(context: Context): FirebaseFirestore {
            val databaseId = context.getString(R.string.firestore_database_id)
            val firestore = FirebaseFirestore.getInstance(databaseId)
            try {
                val settings = FirebaseFirestoreSettings.Builder()
                    .setLocalCacheSettings(PersistentCacheSettings.newBuilder().build())
                    .build()
                firestore.firestoreSettings = settings
            } catch (e: IllegalStateException) {
                Log.d(TAG, "Firestore settings already initialized: ${e.message}")
            }
            return firestore
        }
    }
}
