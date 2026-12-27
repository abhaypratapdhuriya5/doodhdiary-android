package com.example.repositories

import com.example.data.CachedAllocationEntity
import com.example.data.CachedCustomPeriodEntity
import com.example.data.CachedDashboardSnapshotEntity
import com.example.data.CachedMilkEntryEntity
import com.example.data.CachedPaymentEntity
import com.example.data.DoodhDiaryLocalDatabase
import com.example.data.SyncCheckpointEntity
import com.example.firebase.OperationType
import com.example.models.CustomPeriod
import com.example.models.MilkEntry
import com.example.models.PaymentAllocation
import com.example.models.PaymentRecord
import com.example.utilities.DairyDate
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

data class SyncDeltaResult(
    val changesCount: Int,
    val reconciledDeletes: Boolean,
    val bootstrappedNow: Boolean
)

/**
 * Coordinates paginated initial bootstrap, incremental Firestore delta sync (updatedAt/createdAt),
 * safe server-verified delete reconciliation, and instant cold-start dashboard snapshot updates.
 */
class DairySyncEngine(
    private val db: FirebaseFirestore,
    private val localDb: DoodhDiaryLocalDatabase,
    private val auth: FirebaseAuth,
    private val onFirestoreError: (Exception, OperationType, String) -> Unit
) {
    private val syncMutex = Mutex()

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    suspend fun syncDeltaFromCloud(
        userId: String,
        forceReconcileDeletes: Boolean = false
    ): Result<SyncDeltaResult> = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            try {
                val activeUid = auth.currentUser?.uid
                    ?: throw IllegalStateException("User not signed in.")
                check(activeUid == userId) { "Signed-in user changed." }

                val metaDao = localDb.syncMetaDao()
                var checkpoint = metaDao.getCheckpoint(userId) ?: SyncCheckpointEntity(userId = userId)
                val nowMs = System.currentTimeMillis()
                var totalChanges = 0
                var bootstrappedNow = false
                var reconciledDeletes = false

                if (!checkpoint.bootstrapped) {
                    val milkResult = bootstrapCollection(
                        userId = userId,
                        collectionName = "milkEntries",
                        mapAndSave = { docs ->
                            val entities = docs.mapNotNull { doc ->
                                doc.toObject(
                                    MilkEntry::class.java,
                                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                                )?.let { CachedMilkEntryEntity.fromModel(userId, it) }
                            }
                            if (entities.isNotEmpty()) localDb.milkCacheDao().upsertAll(entities)
                            entities.fold(0L to 0) { best, e -> maxTs(best, e.updatedAtSeconds, e.updatedAtNanos) }
                        }
                    )
                    val payResult = bootstrapCollection(
                        userId = userId,
                        collectionName = "payments",
                        mapAndSave = { docs ->
                            val entities = docs.mapNotNull { doc ->
                                doc.toObject(
                                    PaymentRecord::class.java,
                                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                                )?.let { CachedPaymentEntity.fromModel(userId, it) }
                            }
                            if (entities.isNotEmpty()) localDb.paymentCacheDao().upsertAll(entities)
                            entities.fold(0L to 0) { best, e -> maxTs(best, e.updatedAtSeconds, e.updatedAtNanos) }
                        }
                    )
                    val allocResult = bootstrapCollection(
                        userId = userId,
                        collectionName = "paymentAllocations",
                        mapAndSave = { docs ->
                            val entities = docs.mapNotNull { doc ->
                                doc.toObject(
                                    PaymentAllocation::class.java,
                                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                                )?.let { CachedAllocationEntity.fromModel(userId, it) }
                            }
                            if (entities.isNotEmpty()) localDb.allocationCacheDao().upsertAll(entities)
                            entities.fold(0L to 0) { best, e -> maxTs(best, e.createdAtSeconds, e.createdAtNanos) }
                        }
                    )
                    val periodResult = bootstrapCollection(
                        userId = userId,
                        collectionName = "customPeriods",
                        mapAndSave = { docs ->
                            val entities = docs.mapNotNull { doc ->
                                doc.toObject(
                                    CustomPeriod::class.java,
                                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                                )?.let { CachedCustomPeriodEntity.fromModel(userId, it) }
                            }
                            if (entities.isNotEmpty()) localDb.customPeriodCacheDao().upsertAll(entities)
                            entities.fold(0L to 0) { best, e -> maxTs(best, e.updatedAtSeconds, e.updatedAtNanos) }
                        }
                    )

                    totalChanges = milkResult.count + payResult.count + allocResult.count + periodResult.count
                    checkpoint = checkpoint.copy(
                        milkUpdatedSeconds = milkResult.maxSeconds,
                        milkUpdatedNanos = milkResult.maxNanos,
                        paymentUpdatedSeconds = payResult.maxSeconds,
                        paymentUpdatedNanos = payResult.maxNanos,
                        allocCreatedSeconds = allocResult.maxSeconds,
                        allocCreatedNanos = allocResult.maxNanos,
                        periodUpdatedSeconds = periodResult.maxSeconds,
                        periodUpdatedNanos = periodResult.maxNanos,
                        lastFullReconcileMs = if (milkResult.usedServer && payResult.usedServer) nowMs else 0L,
                        bootstrapped = true
                    )
                    metaDao.upsertCheckpoint(checkpoint)
                    bootstrappedNow = true
                } else {
                    val milkDelta = fetchDelta(
                        userId = userId,
                        collectionName = "milkEntries",
                        timestampField = "updatedAt",
                        sinceSeconds = checkpoint.milkUpdatedSeconds,
                        sinceNanos = checkpoint.milkUpdatedNanos
                    ) { docs ->
                        val entities = docs.mapNotNull { doc ->
                            doc.toObject(
                                MilkEntry::class.java,
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                            )?.let { CachedMilkEntryEntity.fromModel(userId, it) }
                        }
                        if (entities.isNotEmpty()) localDb.milkCacheDao().upsertAll(entities)
                        entities.fold(0L to 0) { best, e -> maxTs(best, e.updatedAtSeconds, e.updatedAtNanos) }
                    }
                    val payDelta = fetchDelta(
                        userId = userId,
                        collectionName = "payments",
                        timestampField = "updatedAt",
                        sinceSeconds = checkpoint.paymentUpdatedSeconds,
                        sinceNanos = checkpoint.paymentUpdatedNanos
                    ) { docs ->
                        val entities = docs.mapNotNull { doc ->
                            doc.toObject(
                                PaymentRecord::class.java,
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                            )?.let { CachedPaymentEntity.fromModel(userId, it) }
                        }
                        if (entities.isNotEmpty()) localDb.paymentCacheDao().upsertAll(entities)
                        entities.fold(0L to 0) { best, e -> maxTs(best, e.updatedAtSeconds, e.updatedAtNanos) }
                    }
                    val allocDelta = fetchDelta(
                        userId = userId,
                        collectionName = "paymentAllocations",
                        timestampField = "createdAt",
                        sinceSeconds = checkpoint.allocCreatedSeconds,
                        sinceNanos = checkpoint.allocCreatedNanos
                    ) { docs ->
                        val entities = docs.mapNotNull { doc ->
                            doc.toObject(
                                PaymentAllocation::class.java,
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                            )?.let { CachedAllocationEntity.fromModel(userId, it) }
                        }
                        if (entities.isNotEmpty()) localDb.allocationCacheDao().upsertAll(entities)
                        entities.fold(0L to 0) { best, e -> maxTs(best, e.createdAtSeconds, e.createdAtNanos) }
                    }
                    val periodDelta = fetchDelta(
                        userId = userId,
                        collectionName = "customPeriods",
                        timestampField = "updatedAt",
                        sinceSeconds = checkpoint.periodUpdatedSeconds,
                        sinceNanos = checkpoint.periodUpdatedNanos
                    ) { docs ->
                        val entities = docs.mapNotNull { doc ->
                            doc.toObject(
                                CustomPeriod::class.java,
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                            )?.let { CachedCustomPeriodEntity.fromModel(userId, it) }
                        }
                        if (entities.isNotEmpty()) localDb.customPeriodCacheDao().upsertAll(entities)
                        entities.fold(0L to 0) { best, e -> maxTs(best, e.updatedAtSeconds, e.updatedAtNanos) }
                    }

                    totalChanges = milkDelta.count + payDelta.count + allocDelta.count + periodDelta.count
                    val milkTs = maxTs(checkpoint.milkUpdatedSeconds to checkpoint.milkUpdatedNanos, milkDelta.maxSeconds, milkDelta.maxNanos)
                    val payTs = maxTs(checkpoint.paymentUpdatedSeconds to checkpoint.paymentUpdatedNanos, payDelta.maxSeconds, payDelta.maxNanos)
                    val allocTs = maxTs(checkpoint.allocCreatedSeconds to checkpoint.allocCreatedNanos, allocDelta.maxSeconds, allocDelta.maxNanos)
                    val periodTs = maxTs(checkpoint.periodUpdatedSeconds to checkpoint.periodUpdatedNanos, periodDelta.maxSeconds, periodDelta.maxNanos)

                    checkpoint = checkpoint.copy(
                        milkUpdatedSeconds = milkTs.first,
                        milkUpdatedNanos = milkTs.second,
                        paymentUpdatedSeconds = payTs.first,
                        paymentUpdatedNanos = payTs.second,
                        allocCreatedSeconds = allocTs.first,
                        allocCreatedNanos = allocTs.second,
                        periodUpdatedSeconds = periodTs.first,
                        periodUpdatedNanos = periodTs.second
                    )

                    val needsReconcile = forceReconcileDeletes ||
                        (nowMs - checkpoint.lastFullReconcileMs) > RECONCILE_INTERVAL_MS
                    if (needsReconcile) {
                        val didReconcile = reconcileServerDeletes(userId)
                        if (didReconcile) {
                            checkpoint = checkpoint.copy(lastFullReconcileMs = nowMs)
                            reconciledDeletes = true
                        }
                    }

                    metaDao.upsertCheckpoint(checkpoint)
                }

                refreshDashboardSnapshot(userId)
                Result.success(
                    SyncDeltaResult(
                        changesCount = totalChanges,
                        reconciledDeletes = reconciledDeletes,
                        bootstrappedNow = bootstrappedNow
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onFirestoreError(e, OperationType.LIST, "users/$userId")
                Result.failure(e)
            }
        }
    }

    suspend fun refreshDashboardSnapshot(userId: String): CachedDashboardSnapshotEntity =
        withContext(Dispatchers.IO) {
            val today = DairyDate.today()
            val todayIso = today.toIsoString()
            val monthStartIso = today.startOfMonth().toIsoString()
            val monthEndIso = today.endOfMonth().toIsoString()

            val todayAgg = localDb.milkCacheDao().getRangeAggregate(userId, todayIso, todayIso)
            val monthAgg = localDb.milkCacheDao().getRangeAggregate(userId, monthStartIso, monthEndIso)
            val totalMilk = localDb.milkCacheDao().getAllTimeEarningsPaise(userId)
            val totalPaid = localDb.paymentCacheDao().getAllTimeReceivedPaise(userId)
            val totalAllocated = localDb.allocationCacheDao().getTotalAllocatedForValidPayments(userId)

            val snapshot = CachedDashboardSnapshotEntity(
                userId = userId,
                todayDateIso = todayIso,
                todayMilkMl = todayAgg.totalMl,
                todayEarningsPaise = todayAgg.totalPaise,
                thisMonthMilkMl = monthAgg.totalMl,
                thisMonthEarningsPaise = monthAgg.totalPaise,
                overallMilkEarningsPaise = totalMilk,
                overallPaymentReceivedPaise = totalPaid,
                overallPendingPaise = totalMilk - totalPaid,
                unallocatedAdvancePaise = (totalPaid - totalAllocated).coerceAtLeast(0L),
                cachedAtMs = System.currentTimeMillis()
            )
            localDb.syncMetaDao().upsertSnapshot(snapshot)
            snapshot
        }

    suspend fun updateCheckpointTimestamp(
        userId: String,
        collection: String,
        seconds: Long,
        nanos: Int
    ) {
        if (seconds <= 0L) return
        val dao = localDb.syncMetaDao()
        val current = dao.getCheckpoint(userId) ?: SyncCheckpointEntity(userId = userId)
        val updated = when (collection) {
            "milkEntries" -> {
                val best = maxTs(current.milkUpdatedSeconds to current.milkUpdatedNanos, seconds, nanos)
                current.copy(milkUpdatedSeconds = best.first, milkUpdatedNanos = best.second)
            }
            "payments" -> {
                val best = maxTs(current.paymentUpdatedSeconds to current.paymentUpdatedNanos, seconds, nanos)
                current.copy(paymentUpdatedSeconds = best.first, paymentUpdatedNanos = best.second)
            }
            "paymentAllocations" -> {
                val best = maxTs(current.allocCreatedSeconds to current.allocCreatedNanos, seconds, nanos)
                current.copy(allocCreatedSeconds = best.first, allocCreatedNanos = best.second)
            }
            "customPeriods" -> {
                val best = maxTs(current.periodUpdatedSeconds to current.periodUpdatedNanos, seconds, nanos)
                current.copy(periodUpdatedSeconds = best.first, periodUpdatedNanos = best.second)
            }
            else -> current
        }
        if (updated != current) {
            dao.upsertCheckpoint(updated)
        }
    }

    private suspend fun bootstrapCollection(
        userId: String,
        collectionName: String,
        mapAndSave: suspend (List<DocumentSnapshot>) -> Pair<Long, Int>
    ): FetchResult {
        var total = 0
        var bestTs = 0L to 0
        var lastDoc: DocumentSnapshot? = null
        var usedServer = false

        while (true) {
            var query: Query = userDoc(userId).collection(collectionName)
                .orderBy(FieldPath.documentId())
                .limit(BOOTSTRAP_PAGE_SIZE)
            if (lastDoc != null) {
                query = query.startAfter(lastDoc)
            }
            val snap = query.get().await()
            if (!snap.metadata.isFromCache) usedServer = true
            val docs = snap.documents
            if (docs.isEmpty()) break

            val pageMax = mapAndSave(docs)
            bestTs = maxTs(bestTs, pageMax.first, pageMax.second)
            total += docs.size
            lastDoc = docs.last()
            if (docs.size < BOOTSTRAP_PAGE_SIZE) break
        }
        return FetchResult(total, bestTs.first, bestTs.second, usedServer)
    }

    private suspend fun fetchDelta(
        userId: String,
        collectionName: String,
        timestampField: String,
        sinceSeconds: Long,
        sinceNanos: Int,
        mapAndSave: suspend (List<DocumentSnapshot>) -> Pair<Long, Int>
    ): FetchResult {
        // Small 2-second safety overlap prevents skipping docs written on the exact same server tick.
        val overlapSeconds = (sinceSeconds - 2L).coerceAtLeast(0L)
        val overlapTs = Timestamp(overlapSeconds, if (overlapSeconds == sinceSeconds) sinceNanos else 0)

        var total = 0
        var bestTs = sinceSeconds to sinceNanos
        var lastDoc: DocumentSnapshot? = null
        var usedServer = false

        while (true) {
            var query: Query = userDoc(userId).collection(collectionName)
                .whereGreaterThan(timestampField, overlapTs)
                .orderBy(timestampField, Query.Direction.ASCENDING)
                .limit(DELTA_PAGE_SIZE)
            if (lastDoc != null) {
                query = query.startAfter(lastDoc)
            }
            val snap = query.get().await()
            if (!snap.metadata.isFromCache) usedServer = true
            val docs = snap.documents
            if (docs.isEmpty()) break

            val pageMax = mapAndSave(docs)
            bestTs = maxTs(bestTs, pageMax.first, pageMax.second)
            total += docs.size
            lastDoc = docs.last()
            if (docs.size < DELTA_PAGE_SIZE) break
        }
        return FetchResult(total, bestTs.first, bestTs.second, usedServer)
    }

    private suspend fun reconcileServerDeletes(userId: String): Boolean {
        return try {
            val colRef = userDoc(userId)

            val serverMilkIds = fetchAllServerIds(colRef.collection("milkEntries")) ?: return false
            val localMilkIds = localDb.milkCacheDao().getAllIds(userId)
            val missingMilk = localMilkIds.filterNot { it in serverMilkIds }
            missingMilk.chunked(SQLITE_DELETE_CHUNK).forEach { chunk ->
                localDb.milkCacheDao().deleteByIds(userId, chunk)
            }

            val serverPayIds = fetchAllServerIds(colRef.collection("payments")) ?: return false
            val localPayIds = localDb.paymentCacheDao().getAllIds(userId)
            val missingPay = localPayIds.filterNot { it in serverPayIds }
            missingPay.chunked(SQLITE_DELETE_CHUNK).forEach { chunk ->
                localDb.paymentCacheDao().deleteByIds(userId, chunk)
            }

            val serverAllocIds = fetchAllServerIds(colRef.collection("paymentAllocations")) ?: return false
            val localAllocIds = localDb.allocationCacheDao().getAllIds(userId)
            val missingAlloc = localAllocIds.filterNot { it in serverAllocIds }
            missingAlloc.chunked(SQLITE_DELETE_CHUNK).forEach { chunk ->
                localDb.allocationCacheDao().deleteByIds(userId, chunk)
            }

            val serverPeriodIds = fetchAllServerIds(colRef.collection("customPeriods")) ?: return false
            val localPeriodIds = localDb.customPeriodCacheDao().getAllIds(userId)
            val missingPeriod = localPeriodIds.filterNot { it in serverPeriodIds }
            missingPeriod.chunked(SQLITE_DELETE_CHUNK).forEach { chunk ->
                localDb.customPeriodCacheDao().deleteByIds(userId, chunk)
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Never wipe local cache when offline or temporarily unreachable.
            false
        }
    }

    private suspend fun fetchAllServerIds(collection: com.google.firebase.firestore.CollectionReference): Set<String>? {
        val ids = HashSet<String>()
        var lastDoc: DocumentSnapshot? = null
        while (true) {
            var q: Query = collection.orderBy(FieldPath.documentId()).limit(BOOTSTRAP_PAGE_SIZE)
            if (lastDoc != null) q = q.startAfter(lastDoc)
            val snap = q.get(Source.SERVER).await()
            if (snap.metadata.isFromCache) return null
            val docs = snap.documents
            if (docs.isEmpty()) break
            for (d in docs) ids.add(d.id)
            lastDoc = docs.last()
            if (docs.size < BOOTSTRAP_PAGE_SIZE) break
        }
        return ids
    }

    private fun maxTs(current: Pair<Long, Int>, sec: Long, nanos: Int): Pair<Long, Int> {
        return if (sec > current.first || (sec == current.first && nanos > current.second)) {
            sec to nanos
        } else {
            current
        }
    }

    private data class FetchResult(
        val count: Int,
        val maxSeconds: Long,
        val maxNanos: Int,
        val usedServer: Boolean
    )

    companion object {
        private const val BOOTSTRAP_PAGE_SIZE = 250L
        private const val DELTA_PAGE_SIZE = 400L
        private const val SQLITE_DELETE_CHUNK = 400
        private const val RECONCILE_INTERVAL_MS = 6L * 60L * 60L * 1000L // 6 hours
    }
}
