package com.example.viewmodels

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CachedDashboardSnapshotEntity
import com.example.data.MilkAggregateRow
import com.example.models.AppLanguage
import com.example.models.CustomPeriod
import com.example.models.MilkEntry
import com.example.models.PaymentAllocation
import com.example.models.PaymentRecord
import com.example.models.PeriodType
import com.example.models.SyncConflict
import com.example.models.SyncStatus
import com.example.models.ThemeMode
import com.example.models.UserSettings
import com.example.models.WeekStartDay
import com.example.repositories.AllocationDraft
import com.example.repositories.DairyRepository
import com.example.repositories.SyncSnapshotMetadata
import com.example.utilities.AccountingEngine
import com.example.utilities.ConnectivityMonitor
import com.example.utilities.DairyDate
import com.example.utilities.ExportManager
import com.example.utilities.PeriodSummary
import com.example.utilities.PeriodSummaryCache
import com.example.utilities.SuggestedSplit
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicLong

private data class UiControlState(
    val selectedPeriodTypeOverride: PeriodType? = null,
    val anchorDate: DairyDate = DairyDate.today(),
    val customCycleMonth: DairyDate = DairyDate.today().startOfMonth(),
    val customRangeStartOverride: DairyDate? = null,
    val customRangeEndOverride: DairyDate? = null,
    val customRangeLabelOverride: String? = null,
    val isTemporaryCustomRange: Boolean = false,
    val isManualSyncing: Boolean = false,
    val isInitialDeltaSyncing: Boolean = true,
    val actionError: String? = null,
    val feedbackMessage: String? = null
)

private data class BoundedWindow(
    val startIso: String,
    val endIso: String
)

private data class DashboardSqlTotals(
    val today: MilkAggregateRow = MilkAggregateRow(),
    val month: MilkAggregateRow = MilkAggregateRow(),
    val allTimeMilkPaise: Long = 0L,
    val allTimePaidPaise: Long = 0L,
    val allTimeAllocatedPaise: Long = 0L
)

private data class PagedMilkBundle(
    val items: List<MilkEntry> = emptyList(),
    val totalCount: Int = 0,
    val aggregate: MilkAggregateRow = MilkAggregateRow(),
    val limit: Int = DairyViewModel.PAGE_SIZE
)

private data class PagedPaymentBundle(
    val items: List<PaymentRecord> = emptyList(),
    val totalCount: Int = 0,
    val allocations: List<PaymentAllocation> = emptyList(),
    val limit: Int = DairyViewModel.PAGE_SIZE
)

private data class ActiveWindowBundle(
    val milkEntries: List<MilkEntry> = emptyList(),
    val payments: List<PaymentRecord> = emptyList(),
    val allocations: List<PaymentAllocation> = emptyList(),
    val customPeriods: List<CustomPeriod> = emptyList(),
    val recentEntries: List<MilkEntry> = emptyList()
)

private data class LocalSyncExtras(
    val isOnline: Boolean = true,
    val conflicts: List<SyncConflict> = emptyList()
)

private data class CloudMetaState(
    val milkMeta: SyncSnapshotMetadata = SyncSnapshotMetadata(),
    val paymentMeta: SyncSnapshotMetadata = SyncSnapshotMetadata(),
    val streamError: String? = null,
    val settings: UserSettings = UserSettings()
)

/**
 * High-performance UID-scoped ViewModel:
 * - Shows cached Room dashboard snapshot immediately on cold start with SYNCING badge
 * - Runs bounded Firestore tail listeners (MetadataChanges.EXCLUDE) + incremental delta sync
 * - Keeps Records & Payment History paginated at 20 rows/page with SQLite filtering
 * - Offloads all AccountingEngine calculations to Dispatchers.Default with bounded LRU caching
 * - Runs Reports analytics and PDF/CSV exports on demand off the main thread
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class DairyViewModel(
    private val repository: DairyRepository,
    private val connectivityMonitor: ConnectivityMonitor,
    private val currentUserId: String,
    private val userDisplayName: String,
    private val userEmail: String,
    private val userPhotoUrl: String?
) : ViewModel() {

    private val controlState = MutableStateFlow(UiControlState())
    private val recordsFilter = MutableStateFlow(RecordsFilterState())
    private val milkPageLimit = MutableStateFlow(PAGE_SIZE)
    private val paymentPageLimit = MutableStateFlow(PAGE_SIZE)
    private val cachedSnapshot = MutableStateFlow<CachedDashboardSnapshotEntity?>(null)
    private val cloudMetaState = MutableStateFlow(CloudMetaState())
    private val reportState = MutableStateFlow(ReportUiState())
    private val summaryCache = PeriodSummaryCache(maxEntries = 64)
    private val dataVersionCounter = AtomicLong(1L)

    private var reportJob: Job? = null
    private var exportJob: Job? = null

    private val today = DairyDate.today()
    private val todayIso = today.toIsoString()
    private val monthStartIso = today.startOfMonth().toIsoString()
    private val monthEndIso = today.endOfMonth().toIsoString()

    // Bounded window around active selection + 12-month history for cycle ledger & charts
    private val activeWindowFlow = combine(
        controlState.map {
            Triple(it.anchorDate, it.customCycleMonth, it.customRangeStartOverride to it.customRangeEndOverride)
        }.distinctUntilChanged(),
        cloudMetaState.map { it.settings.resolvedCycleEndDays() to it.settings.activeRecurringCycleId }.distinctUntilChanged()
    ) { (anchor, cycleMonth, customRange), _ ->
        val earliestRef = listOfNotNull(
            anchor.minusDays(190),
            cycleMonth.plusMonths(-11),
            today.plusMonths(-11),
            customRange.first
        ).min()
        val latestRef = listOfNotNull(
            anchor.plusDays(45),
            cycleMonth.plusMonths(2).endOfMonth(),
            today.plusDays(45),
            customRange.second
        ).max()
        BoundedWindow(earliestRef.toIsoString(), latestRef.toIsoString())
    }.distinctUntilChanged()

    private val dashboardTotalsFlow = combine(
        repository.observeMilkRangeAggregate(currentUserId, todayIso, todayIso),
        repository.observeMilkRangeAggregate(currentUserId, monthStartIso, monthEndIso),
        repository.observeAllTimeEarningsPaise(currentUserId),
        repository.observeAllTimeReceivedPaise(currentUserId),
        repository.observeAllTimeAllocatedPaise(currentUserId)
    ) { todayAgg, monthAgg, allMilk, allPaid, allAlloc ->
        DashboardSqlTotals(
            today = todayAgg,
            month = monthAgg,
            allTimeMilkPaise = allMilk,
            allTimePaidPaise = allPaid,
            allTimeAllocatedPaise = allAlloc
        )
    }.distinctUntilChanged()

    private val debouncedFilterFlow = recordsFilter
        .debounce { f -> if (f.searchQuery.isBlank()) 0L else SEARCH_DEBOUNCE_MS }
        .distinctUntilChanged()

    private val pagedMilkFlow = combine(debouncedFilterFlow, milkPageLimit) { filter, limit ->
        filter to limit
    }.flatMapLatest { (filter, limit) ->
        combine(
            repository.observePagedMilkEntries(
                userId = currentUserId,
                startDate = filter.startDate,
                endDate = filter.endDate,
                searchQuery = filter.searchQuery,
                limit = limit
            ),
            repository.observeFilteredMilkCount(
                userId = currentUserId,
                startDate = filter.startDate,
                endDate = filter.endDate,
                searchQuery = filter.searchQuery
            ),
            repository.observeFilteredMilkAggregate(
                userId = currentUserId,
                startDate = filter.startDate,
                endDate = filter.endDate,
                searchQuery = filter.searchQuery
            )
        ) { items, count, agg ->
            PagedMilkBundle(items = items, totalCount = count, aggregate = agg, limit = limit)
        }
    }

    private val pagedPaymentsFlow = paymentPageLimit.flatMapLatest { limit ->
        combine(
            repository.observePagedPayments(currentUserId, limit),
            repository.observePaymentsCount(currentUserId)
        ) { items, count ->
            Triple(items, count, limit)
        }.flatMapLatest { (items, count, currentLimit) ->
            repository.observeAllocationsForPaymentIds(
                currentUserId,
                items.map { it.paymentId }
            ).map { allocs ->
                PagedPaymentBundle(items = items, totalCount = count, allocations = allocs, limit = currentLimit)
            }
        }
    }

    private val activeWindowBundleFlow = activeWindowFlow.flatMapLatest { window ->
        combine(
            repository.observeMilkEntriesInRange(currentUserId, window.startIso, window.endIso),
            repository.observePaymentsInRange(currentUserId, window.startIso, window.endIso),
            repository.observeAllocationsCoveringRange(currentUserId, window.startIso, window.endIso),
            repository.observeCustomPeriodsFromCache(currentUserId),
            repository.observeRecentMilkEntries(currentUserId, RECENT_PREVIEW_LIMIT)
        ) { milk, payments, allocations, customPeriods, recent ->
            dataVersionCounter.incrementAndGet()
            ActiveWindowBundle(
                milkEntries = milk,
                payments = payments,
                allocations = allocations,
                customPeriods = customPeriods,
                recentEntries = recent
            )
        }
    }

    private val localExtrasFlow = combine(
        connectivityMonitor.observeOnline(),
        repository.observeConflicts(currentUserId)
    ) { isOnline, conflicts ->
        LocalSyncExtras(isOnline = isOnline, conflicts = conflicts)
    }.catch { error ->
        if (error is CancellationException) throw error
        Log.w(TAG, "Error observing local sync state", error)
        emit(LocalSyncExtras())
    }

    private data class CoreInputs(
        val meta: CloudMetaState,
        val sql: DashboardSqlTotals,
        val window: ActiveWindowBundle,
        val pagedMilk: PagedMilkBundle,
        val pagedPay: PagedPaymentBundle
    )

    private val coreInputsFlow = combine(
        cloudMetaState,
        dashboardTotalsFlow,
        activeWindowBundleFlow,
        pagedMilkFlow,
        pagedPaymentsFlow
    ) { meta, sql, window, pagedMilk, pagedPay ->
        CoreInputs(meta, sql, window, pagedMilk, pagedPay)
    }

    private val auxInputsFlow = combine(
        localExtrasFlow,
        controlState,
        cachedSnapshot,
        reportState
    ) { local, controls, snapshot, report ->
        AuxInputs(local, controls, snapshot, report)
    }

    private data class AuxInputs(
        val local: LocalSyncExtras,
        val controls: UiControlState,
        val snapshot: CachedDashboardSnapshotEntity?,
        val report: ReportUiState
    )

    val uiState: StateFlow<DairyUiState> = combine(
        coreInputsFlow,
        auxInputsFlow
    ) { core, aux ->
        val controls = aux.controls
        val local = aux.local
        val meta = core.meta
        val sql = core.sql
        val window = core.window
        val snapshot = aux.snapshot

        val periodType = controls.selectedPeriodTypeOverride ?: meta.settings.resolvedSchedule()
        val weekStart = meta.settings.resolvedWeekStart()
        val cutOffDays = meta.settings.resolvedCycleEndDays()
        val cycleId = meta.settings.activeRecurringCycleId

        val defaultSlot = DairyDate.cycleSlotContaining(today, cutOffDays, cycleId)
        val activeCustomStart = controls.customRangeStartOverride ?: defaultSlot.start
        val activeCustomEnd = controls.customRangeEndOverride ?: defaultSlot.end
        val activeCustomKey = DairyDate.buildCustomPeriodKey(
            activeCustomStart.toIsoString(),
            activeCustomEnd.toIsoString()
        )
        val matchingSaved = window.customPeriods.firstOrNull { it.resolvedPeriodKey() == activeCustomKey }

        val cycleMonthSummaries = AccountingEngine.calculateCycleMonthSummaries(
            year = controls.customCycleMonth.year,
            month = controls.customCycleMonth.month,
            cutOffEndDays = cutOffDays,
            recurringCycleId = cycleId,
            savedPeriods = window.customPeriods,
            milkEntries = window.milkEntries,
            payments = window.payments,
            allocations = window.allocations
        )

        val matchingCycleSlot = cycleMonthSummaries.firstOrNull { it.periodKey == activeCustomKey }
        val resolvedCustomName = when {
            matchingSaved != null -> matchingSaved.periodName
            !controls.customRangeLabelOverride.isNullOrBlank() -> controls.customRangeLabelOverride
            matchingCycleSlot != null -> matchingCycleSlot.periodName
            else -> DairyDate.formatDateRange(activeCustomStart, activeCustomEnd)
        }

        val dataVer = dataVersionCounter.get()
        val cacheKey = buildString {
            append(periodType.name).append('|')
            append(if (periodType == PeriodType.CUSTOM) activeCustomKey else controls.anchorDate.toIsoString()).append('|')
            append(weekStart.name).append('|')
            append(cutOffDays.joinToString(",")).append('|')
            append(cycleId)
        }
        val periodSummary = summaryCache.getOrCompute(dataVer, cacheKey) {
            if (periodType == PeriodType.CUSTOM) {
                AccountingEngine.calculateCustomRangeSummary(
                    startDate = activeCustomStart,
                    endDate = activeCustomEnd,
                    milkEntries = window.milkEntries,
                    payments = window.payments,
                    allocations = window.allocations,
                    periodName = resolvedCustomName,
                    savedPeriodId = matchingSaved?.periodId,
                    recurringCycleId = matchingSaved?.recurringCycleId ?: if (matchingCycleSlot != null) cycleId else ""
                )
            } else {
                AccountingEngine.calculatePeriodSummary(
                    periodType = periodType,
                    anchorDate = controls.anchorDate,
                    weekStartDay = weekStart,
                    milkEntries = window.milkEntries,
                    payments = window.payments,
                    allocations = window.allocations,
                    cutOffEndDays = cutOffDays,
                    recurringCycleId = cycleId
                )
            }
        }

        val customPeriodHistory = AccountingEngine.buildCustomPeriodHistory(
            selectedMonthAnchor = controls.customCycleMonth,
            cutOffEndDays = cutOffDays,
            recurringCycleId = cycleId,
            savedPeriods = window.customPeriods,
            milkEntries = window.milkEntries,
            payments = window.payments,
            allocations = window.allocations,
            maxMonthsBack = 12
        )

        val dailyChart = AccountingEngine.buildDailyChartPoints(
            periodStart = periodSummary.periodStart,
            periodEnd = periodSummary.periodEnd,
            milkEntries = window.milkEntries
        )
        val monthlyTrend = AccountingEngine.buildMonthlyTrendPoints(
            anchorDate = if (periodType == PeriodType.CUSTOM) activeCustomEnd else controls.anchorDate,
            monthCount = 6,
            milkEntries = window.milkEntries
        )

        val hasLocalData = sql.allTimeMilkPaise > 0L || sql.allTimePaidPaise > 0L || window.recentEntries.isNotEmpty()
        val useSnapshotFallback = !hasLocalData && snapshot != null && controls.isInitialDeltaSyncing

        val mergedAllocations = if (core.pagedPay.allocations.isEmpty()) {
            window.allocations
        } else {
            val map = LinkedHashMap<String, PaymentAllocation>(window.allocations.size + core.pagedPay.allocations.size)
            for (a in window.allocations) map[a.allocationId] = a
            for (a in core.pagedPay.allocations) map[a.allocationId] = a
            map.values.toList()
        }

        val syncStatus = when {
            meta.streamError != null -> SyncStatus.SYNC_FAILED
            !local.isOnline -> SyncStatus.OFFLINE
            controls.isManualSyncing || controls.isInitialDeltaSyncing ||
                meta.milkMeta.hasPendingWrites || meta.paymentMeta.hasPendingWrites -> SyncStatus.SYNCING
            else -> SyncStatus.SYNCED
        }

        DairyUiState(
            isLoading = !hasLocalData && snapshot == null && controls.isInitialDeltaSyncing,
            isUsingCachedSnapshot = useSnapshotFallback,
            userId = currentUserId,
            userDisplayName = userDisplayName,
            userEmail = userEmail,
            userPhotoUrl = userPhotoUrl,
            milkEntries = window.milkEntries,
            payments = window.payments,
            allocations = mergedAllocations,
            pagedMilkEntries = core.pagedMilk.items,
            totalFilteredMilkCount = core.pagedMilk.totalCount,
            filteredMilkMl = core.pagedMilk.aggregate.totalMl,
            filteredEarningsPaise = core.pagedMilk.aggregate.totalPaise,
            hasMoreMilkEntries = core.pagedMilk.items.size < core.pagedMilk.totalCount,
            pagedPayments = core.pagedPay.items,
            totalPaymentsCount = core.pagedPay.totalCount,
            hasMorePayments = core.pagedPay.items.size < core.pagedPay.totalCount,
            customPeriods = window.customPeriods,
            settings = meta.settings,
            conflicts = local.conflicts,
            selectedPeriodType = periodType,
            anchorDate = controls.anchorDate,
            customCycleMonth = controls.customCycleMonth,
            customRangeStart = activeCustomStart,
            customRangeEnd = activeCustomEnd,
            isTemporaryCustomRange = controls.isTemporaryCustomRange && matchingSaved == null && matchingCycleSlot == null,
            cycleMonthSummaries = cycleMonthSummaries,
            customPeriodHistory = customPeriodHistory,
            syncStatus = syncStatus,
            isOnline = local.isOnline,
            todayMilkMl = if (useSnapshotFallback && snapshot.todayDateIso == todayIso) snapshot.todayMilkMl else sql.today.totalMl,
            todayEarningsPaise = if (useSnapshotFallback && snapshot.todayDateIso == todayIso) snapshot.todayEarningsPaise else sql.today.totalPaise,
            thisMonthMilkMl = if (useSnapshotFallback) snapshot.thisMonthMilkMl else sql.month.totalMl,
            thisMonthEarningsPaise = if (useSnapshotFallback) snapshot.thisMonthEarningsPaise else sql.month.totalPaise,
            overallPaymentReceivedPaise = if (useSnapshotFallback) snapshot.overallPaymentReceivedPaise else sql.allTimePaidPaise,
            overallPendingPaise = if (useSnapshotFallback) snapshot.overallPendingPaise else (sql.allTimeMilkPaise - sql.allTimePaidPaise),
            unallocatedAdvancePaise = if (useSnapshotFallback) snapshot.unallocatedAdvancePaise else (sql.allTimePaidPaise - sql.allTimeAllocatedPaise).coerceAtLeast(0L),
            selectedPeriodSummary = periodSummary,
            dailyChartPoints = dailyChart,
            monthlyTrendPoints = monthlyTrend,
            recentEntries = window.recentEntries,
            reportState = aux.report,
            errorMessage = controls.actionError ?: meta.streamError,
            feedbackMessage = controls.feedbackMessage
        )
    }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = DairyUiState(
                isLoading = true,
                userId = currentUserId,
                userDisplayName = userDisplayName,
                userEmail = userEmail,
                userPhotoUrl = userPhotoUrl,
                syncStatus = SyncStatus.SYNCING
            )
        )

    init {
        // 1. Immediately hydrate last cached UID-scoped dashboard summary from local SQLite
        viewModelScope.launch(Dispatchers.IO) {
            cachedSnapshot.value = repository.getCachedDashboardSnapshot(currentUserId)
        }

        // 2. Ensure profile exists (skipped when cached hash matches) + run incremental delta sync
        viewModelScope.launch(Dispatchers.IO) {
            repository.ensureUserProfileExists(currentUserId, userDisplayName, userEmail)
            repository.syncDeltaFromCloud(currentUserId, forceReconcileDeletes = false)
            controlState.update { it.copy(isInitialDeltaSyncing = false) }
        }

        // 3. Start bounded live tail listeners (MetadataChanges.EXCLUDE) writing deltas straight into Room
        startCloudTailListeners()
    }

    private fun startCloudTailListeners() {
        viewModelScope.launch(Dispatchers.IO) {
            repository.observeSettings(currentUserId)
                .catch { e -> handleStreamError(e) }
                .collect { settings ->
                    cloudMetaState.update { it.copy(settings = settings, streamError = null) }
                }
        }
        viewModelScope.launch(Dispatchers.IO) {
            repository.observeRecentMilkUpdates(currentUserId)
                .catch { e -> handleStreamError(e) }
                .collect { meta ->
                    cloudMetaState.update { it.copy(milkMeta = meta, streamError = null) }
                }
        }
        viewModelScope.launch(Dispatchers.IO) {
            repository.observeRecentPaymentUpdates(currentUserId)
                .catch { e -> handleStreamError(e) }
                .collect { meta ->
                    cloudMetaState.update { it.copy(paymentMeta = meta, streamError = null) }
                }
        }
        viewModelScope.launch(Dispatchers.IO) {
            repository.observeRecentAllocationUpdates(currentUserId)
                .catch { e -> handleStreamError(e) }
                .collect { /* Upserts directly into Room cache */ }
        }
        viewModelScope.launch(Dispatchers.IO) {
            repository.observeCustomPeriodUpdatesFromCloud(currentUserId)
                .catch { e -> handleStreamError(e) }
                .collect { /* Upserts directly into Room cache */ }
        }
    }

    private fun handleStreamError(error: Throwable) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, "Cloud tail stream warning", rootError)
        cloudMetaState.update { it.copy(streamError = rootError.localizedMessage) }
    }

    // --- PAGINATION & SQL FILTERING ---

    fun updateRecordsFilter(startDate: String?, endDate: String?, searchQuery: String) {
        val next = RecordsFilterState(startDate = startDate, endDate = endDate, searchQuery = searchQuery)
        if (recordsFilter.value != next) {
            recordsFilter.value = next
            milkPageLimit.value = PAGE_SIZE
        }
    }

    fun loadMoreMilkEntries() {
        val state = uiState.value
        if (state.hasMoreMilkEntries && milkPageLimit.value <= state.pagedMilkEntries.size) {
            milkPageLimit.value = milkPageLimit.value + PAGE_SIZE
        }
    }

    fun loadMorePayments() {
        val state = uiState.value
        if (state.hasMorePayments && paymentPageLimit.value <= state.pagedPayments.size) {
            paymentPageLimit.value = paymentPageLimit.value + PAGE_SIZE
        }
    }

    // --- ON-DEMAND REPORTS & OFF-THREAD PDF/CSV EXPORTS ---

    fun loadReportAnalytics(start: DairyDate, end: DairyDate) {
        val safeStart = minOf(start, end)
        val safeEnd = maxOf(start, end)
        val startIso = safeStart.toIsoString()
        val endIso = safeEnd.toIsoString()
        val weekStart = uiState.value.settings.resolvedWeekStart()
        reportJob?.cancel()
        reportJob = viewModelScope.launch {
            reportState.update { it.copy(isLoading = true, error = null, rangeStart = startIso, rangeEnd = endIso) }
            try {
                val rangeData = repository.fetchRangeForReportOrExport(currentUserId, startIso, endIso)
                val analytics = withContext(Dispatchers.Default) {
                    AccountingEngine.buildReportAnalytics(
                        startDate = safeStart,
                        endDate = safeEnd,
                        weekStartDay = weekStart,
                        milkEntries = rangeData.milkEntries,
                        payments = rangeData.payments,
                        allocations = rangeData.allocations
                    )
                }
                reportState.value = ReportUiState(
                    isLoading = false,
                    isExporting = false,
                    analytics = analytics,
                    allocations = rangeData.allocations,
                    rangeStart = startIso,
                    rangeEnd = endIso,
                    error = null
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reportState.update { it.copy(isLoading = false, error = e.localizedMessage ?: "Failed to load report") }
            }
        }
    }

    fun exportReportPdf(
        context: Context,
        start: DairyDate,
        end: DairyDate,
        onReady: (File) -> Unit
    ) {
        val safeStart = minOf(start, end)
        val safeEnd = maxOf(start, end)
        val weekStart = uiState.value.settings.resolvedWeekStart()
        exportJob?.cancel()
        exportJob = viewModelScope.launch {
            reportState.update { it.copy(isExporting = true) }
            try {
                val file = withContext(Dispatchers.IO) {
                    val data = repository.fetchRangeForReportOrExport(
                        currentUserId, safeStart.toIsoString(), safeEnd.toIsoString()
                    )
                    val analytics = AccountingEngine.buildReportAnalytics(
                        startDate = safeStart,
                        endDate = safeEnd,
                        weekStartDay = weekStart,
                        milkEntries = data.milkEntries,
                        payments = data.payments,
                        allocations = data.allocations
                    )
                    ExportManager.exportPdfStatement(
                        context = context.applicationContext,
                        analytics = analytics,
                        allocations = data.allocations,
                        accountEmail = userEmail
                    )
                }
                reportState.update { it.copy(isExporting = false) }
                onReady(file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reportState.update { it.copy(isExporting = false) }
                controlState.update { it.copy(actionError = e.localizedMessage ?: "PDF export failed") }
            }
        }
    }

    fun exportMilkCsv(
        context: Context,
        start: DairyDate,
        end: DairyDate,
        onReady: (File) -> Unit
    ) {
        val safeStart = minOf(start, end)
        val safeEnd = maxOf(start, end)
        val weekStart = uiState.value.settings.resolvedWeekStart()
        exportJob?.cancel()
        exportJob = viewModelScope.launch {
            reportState.update { it.copy(isExporting = true) }
            try {
                val file = withContext(Dispatchers.IO) {
                    val data = repository.fetchRangeForReportOrExport(
                        currentUserId, safeStart.toIsoString(), safeEnd.toIsoString()
                    )
                    val analytics = AccountingEngine.buildReportAnalytics(
                        startDate = safeStart,
                        endDate = safeEnd,
                        weekStartDay = weekStart,
                        milkEntries = data.milkEntries,
                        payments = data.payments,
                        allocations = data.allocations
                    )
                    ExportManager.exportMilkCsvFile(context.applicationContext, analytics)
                }
                reportState.update { it.copy(isExporting = false) }
                onReady(file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reportState.update { it.copy(isExporting = false) }
                controlState.update { it.copy(actionError = e.localizedMessage ?: "CSV export failed") }
            }
        }
    }

    fun exportPaymentsCsv(
        context: Context,
        start: DairyDate,
        end: DairyDate,
        onReady: (File) -> Unit
    ) {
        val safeStart = minOf(start, end)
        val safeEnd = maxOf(start, end)
        val weekStart = uiState.value.settings.resolvedWeekStart()
        exportJob?.cancel()
        exportJob = viewModelScope.launch {
            reportState.update { it.copy(isExporting = true) }
            try {
                val file = withContext(Dispatchers.IO) {
                    val data = repository.fetchRangeForReportOrExport(
                        currentUserId, safeStart.toIsoString(), safeEnd.toIsoString()
                    )
                    val analytics = AccountingEngine.buildReportAnalytics(
                        startDate = safeStart,
                        endDate = safeEnd,
                        weekStartDay = weekStart,
                        milkEntries = data.milkEntries,
                        payments = data.payments,
                        allocations = data.allocations
                    )
                    ExportManager.exportPaymentsCsvFile(
                        context.applicationContext,
                        analytics,
                        data.allocations
                    )
                }
                reportState.update { it.copy(isExporting = false) }
                onReady(file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reportState.update { it.copy(isExporting = false) }
                controlState.update { it.copy(actionError = e.localizedMessage ?: "CSV export failed") }
            }
        }
    }

    // --- PERIOD & CUSTOM CYCLE NAVIGATION ---

    fun setPeriodType(type: PeriodType) {
        controlState.update { it.copy(selectedPeriodTypeOverride = type) }
    }

    fun previousPeriod() {
        val current = uiState.value
        when (current.selectedPeriodType) {
            PeriodType.WEEKLY -> controlState.update { it.copy(anchorDate = current.anchorDate.minusDays(7)) }
            PeriodType.MONTHLY -> controlState.update { it.copy(anchorDate = current.anchorDate.startOfMonth().plusMonths(-1)) }
            PeriodType.CUSTOM -> {
                val cutOffs = current.settings.resolvedCycleEndDays()
                val cycleId = current.settings.activeRecurringCycleId
                val currSlot = DairyDate.cycleSlotContaining(current.customRangeStart, cutOffs, cycleId)
                if (currSlot.start == current.customRangeStart && currSlot.end == current.customRangeEnd) {
                    val prev = DairyDate.previousCycleSlot(currSlot, cutOffs, cycleId)
                    controlState.update {
                        it.copy(
                            customCycleMonth = prev.start.startOfMonth(),
                            customRangeStartOverride = prev.start,
                            customRangeEndOverride = prev.end,
                            customRangeLabelOverride = prev.name,
                            isTemporaryCustomRange = false
                        )
                    }
                } else {
                    val span = (current.customRangeStart.daysUntil(current.customRangeEnd) + 1).coerceAtLeast(1)
                    val newEnd = current.customRangeStart.minusDays(1)
                    val newStart = newEnd.minusDays(span - 1)
                    controlState.update {
                        it.copy(
                            customCycleMonth = newStart.startOfMonth(),
                            customRangeStartOverride = newStart,
                            customRangeEndOverride = newEnd,
                            customRangeLabelOverride = null,
                            isTemporaryCustomRange = true
                        )
                    }
                }
            }
        }
    }

    fun nextPeriod() {
        val current = uiState.value
        when (current.selectedPeriodType) {
            PeriodType.WEEKLY -> controlState.update { it.copy(anchorDate = current.anchorDate.plusDays(7)) }
            PeriodType.MONTHLY -> controlState.update { it.copy(anchorDate = current.anchorDate.startOfMonth().plusMonths(1)) }
            PeriodType.CUSTOM -> {
                val cutOffs = current.settings.resolvedCycleEndDays()
                val cycleId = current.settings.activeRecurringCycleId
                val currSlot = DairyDate.cycleSlotContaining(current.customRangeStart, cutOffs, cycleId)
                if (currSlot.start == current.customRangeStart && currSlot.end == current.customRangeEnd) {
                    val next = DairyDate.nextCycleSlot(currSlot, cutOffs, cycleId)
                    controlState.update {
                        it.copy(
                            customCycleMonth = next.start.startOfMonth(),
                            customRangeStartOverride = next.start,
                            customRangeEndOverride = next.end,
                            customRangeLabelOverride = next.name,
                            isTemporaryCustomRange = false
                        )
                    }
                } else {
                    val span = (current.customRangeStart.daysUntil(current.customRangeEnd) + 1).coerceAtLeast(1)
                    val newStart = current.customRangeEnd.plusDays(1)
                    val newEnd = newStart.plusDays(span - 1)
                    controlState.update {
                        it.copy(
                            customCycleMonth = newStart.startOfMonth(),
                            customRangeStartOverride = newStart,
                            customRangeEndOverride = newEnd,
                            customRangeLabelOverride = null,
                            isTemporaryCustomRange = true
                        )
                    }
                }
            }
        }
    }

    fun jumpToDate(date: DairyDate) {
        val current = uiState.value
        if (current.selectedPeriodType == PeriodType.CUSTOM) {
            val slot = DairyDate.cycleSlotContaining(
                date,
                current.settings.resolvedCycleEndDays(),
                current.settings.activeRecurringCycleId
            )
            controlState.update {
                it.copy(
                    anchorDate = date,
                    customCycleMonth = slot.start.startOfMonth(),
                    customRangeStartOverride = slot.start,
                    customRangeEndOverride = slot.end,
                    customRangeLabelOverride = slot.name,
                    isTemporaryCustomRange = false
                )
            }
        } else {
            controlState.update { it.copy(anchorDate = date) }
        }
    }

    fun shiftCycleMonth(monthsDelta: Int) {
        val current = uiState.value
        val newMonth = current.customCycleMonth.startOfMonth().plusMonths(monthsDelta)
        val firstSlot = DairyDate.generateCyclePeriodsForMonth(
            year = newMonth.year,
            month = newMonth.month,
            cutOffEndDays = current.settings.resolvedCycleEndDays(),
            recurringCycleId = current.settings.activeRecurringCycleId
        ).first()
        controlState.update {
            it.copy(
                customCycleMonth = newMonth,
                customRangeStartOverride = firstSlot.start,
                customRangeEndOverride = firstSlot.end,
                customRangeLabelOverride = firstSlot.name,
                isTemporaryCustomRange = false
            )
        }
    }

    fun selectCustomRange(
        start: DairyDate,
        end: DairyDate,
        periodName: String? = null,
        isTemporary: Boolean = true
    ) {
        val safeStart = minOf(start, end)
        val safeEnd = maxOf(start, end)
        controlState.update {
            it.copy(
                selectedPeriodTypeOverride = PeriodType.CUSTOM,
                customCycleMonth = safeStart.startOfMonth(),
                customRangeStartOverride = safeStart,
                customRangeEndOverride = safeEnd,
                customRangeLabelOverride = periodName,
                isTemporaryCustomRange = isTemporary
            )
        }
    }

    fun applyQuickPreset(preset: CustomRangePreset) {
        val current = uiState.value
        val cutOffs = current.settings.resolvedCycleEndDays()
        val cycleId = current.settings.activeRecurringCycleId
        when (preset) {
            CustomRangePreset.CURRENT_TEN_DAY -> {
                val slot = DairyDate.cycleSlotContaining(today, cutOffs, cycleId)
                selectCustomRange(slot.start, slot.end, slot.name, isTemporary = false)
            }
            CustomRangePreset.PREVIOUS_TEN_DAY -> {
                val curr = DairyDate.cycleSlotContaining(today, cutOffs, cycleId)
                val prev = DairyDate.previousCycleSlot(curr, cutOffs, cycleId)
                selectCustomRange(prev.start, prev.end, prev.name, isTemporary = false)
            }
            CustomRangePreset.THIS_MONTH -> {
                selectCustomRange(today.startOfMonth(), today.endOfMonth(), today.toMonthYearString(), isTemporary = true)
            }
            CustomRangePreset.PREVIOUS_MONTH -> {
                val prevMonth = today.startOfMonth().plusMonths(-1)
                selectCustomRange(prevMonth.startOfMonth(), prevMonth.endOfMonth(), prevMonth.toMonthYearString(), isTemporary = true)
            }
        }
    }

    fun computePeriodSummaryFor(periodType: PeriodType, anchorDate: DairyDate): PeriodSummary {
        val state = uiState.value
        return AccountingEngine.calculatePeriodSummary(
            periodType = periodType,
            anchorDate = anchorDate,
            weekStartDay = state.settings.resolvedWeekStart(),
            milkEntries = state.milkEntries,
            payments = state.payments,
            allocations = state.allocations,
            cutOffEndDays = state.settings.resolvedCycleEndDays(),
            recurringCycleId = state.settings.activeRecurringCycleId
        )
    }

    fun computeCustomSummaryFor(
        start: DairyDate,
        end: DairyDate,
        periodName: String = ""
    ): PeriodSummary {
        val state = uiState.value
        return AccountingEngine.calculateCustomRangeSummary(
            startDate = start,
            endDate = end,
            milkEntries = state.milkEntries,
            payments = state.payments,
            allocations = state.allocations,
            periodName = periodName
        )
    }

    fun suggestSplitsForPayment(
        amountPaise: Long,
        targetPeriodType: PeriodType,
        anchorDate: DairyDate,
        excludePaymentId: String? = null
    ): List<SuggestedSplit> {
        val state = uiState.value
        return AccountingEngine.suggestOldestUnpaidSplits(
            amountPaise = amountPaise,
            targetPeriodType = targetPeriodType,
            anchorDate = anchorDate,
            weekStartDay = state.settings.resolvedWeekStart(),
            cutOffEndDays = state.settings.resolvedCycleEndDays(),
            recurringCycleId = state.settings.activeRecurringCycleId,
            savedPeriods = state.customPeriods,
            milkEntries = state.milkEntries,
            payments = state.payments,
            allocations = state.allocations,
            excludePaymentId = excludePaymentId
        )
    }

    // --- SAVED CUSTOM PERIOD OPERATIONS ---

    fun saveCustomPeriod(
        existingPeriodId: String? = null,
        periodName: String,
        start: DairyDate,
        end: DairyDate,
        recurringCycleId: String = "",
        onComplete: () -> Unit = {}
    ) {
        viewModelScope.launch {
            repository.saveCustomPeriod(
                userId = currentUserId,
                existingPeriodId = existingPeriodId,
                periodName = periodName,
                periodStart = start.toIsoString(),
                periodEnd = end.toIsoString(),
                recurringCycleId = recurringCycleId
            ).fold(
                onSuccess = {
                    controlState.update {
                        it.copy(
                            customCycleMonth = start.startOfMonth(),
                            customRangeStartOverride = start,
                            customRangeEndOverride = end,
                            customRangeLabelOverride = periodName.trim(),
                            isTemporaryCustomRange = false,
                            feedbackMessage = "Custom settlement period saved"
                        )
                    }
                    onComplete()
                },
                onFailure = { e ->
                    controlState.update { it.copy(actionError = e.localizedMessage ?: "Unable to save period") }
                }
            )
        }
    }

    fun deleteCustomPeriod(periodId: String) {
        viewModelScope.launch {
            repository.deleteCustomPeriod(currentUserId, periodId).fold(
                onSuccess = { controlState.update { it.copy(feedbackMessage = "Saved custom period removed") } },
                onFailure = { e -> controlState.update { it.copy(actionError = e.localizedMessage ?: "Unable to delete period") } }
            )
        }
    }

    // --- MILK ENTRY OPERATIONS ---

    fun addMilkEntry(
        date: String,
        quantityMl: Long,
        ratePaisePerLitre: Long,
        notes: String,
        onComplete: () -> Unit
    ) {
        viewModelScope.launch {
            repository.addMilkEntry(currentUserId, date, quantityMl, ratePaisePerLitre, notes).fold(
                onSuccess = {
                    controlState.update { it.copy(feedbackMessage = "Milk entry saved") }
                    onComplete()
                },
                onFailure = { e ->
                    controlState.update { it.copy(actionError = e.localizedMessage ?: "Unable to save milk entry") }
                }
            )
        }
    }

    fun updateMilkEntry(
        existing: MilkEntry,
        newDate: String,
        newQuantityMl: Long,
        newRatePaisePerLitre: Long,
        newNotes: String,
        onComplete: () -> Unit
    ) {
        viewModelScope.launch {
            repository.updateMilkEntry(currentUserId, existing, newDate, newQuantityMl, newRatePaisePerLitre, newNotes).fold(
                onSuccess = { savedWithoutConflict ->
                    val msg = if (savedWithoutConflict) {
                        "Milk entry updated"
                    } else {
                        "Edit conflict detected from another device. Both versions saved for review."
                    }
                    controlState.update { it.copy(feedbackMessage = msg) }
                    onComplete()
                },
                onFailure = { e ->
                    controlState.update { it.copy(actionError = e.localizedMessage ?: "Unable to update entry") }
                }
            )
        }
    }

    fun deleteMilkEntry(entry: MilkEntry) {
        viewModelScope.launch {
            repository.deleteMilkEntry(currentUserId, entry).fold(
                onSuccess = { controlState.update { it.copy(feedbackMessage = "Milk entry deleted") } },
                onFailure = { e -> controlState.update { it.copy(actionError = e.localizedMessage ?: "Unable to delete entry") } }
            )
        }
    }

    // --- PAYMENT & ALLOCATION OPERATIONS ---

    fun savePayment(
        existingPayment: PaymentRecord?,
        paymentDate: String,
        amountPaise: Long,
        note: String,
        allocations: List<AllocationDraft>,
        onComplete: () -> Unit
    ) {
        viewModelScope.launch {
            val prevAllocIds = if (existingPayment != null) {
                repository.getAllocationsForPayment(currentUserId, existingPayment.paymentId)
                    .map { it.allocationId }
            } else {
                emptyList()
            }
            repository.savePaymentWithAllocations(
                userId = currentUserId,
                existingPaymentId = existingPayment?.paymentId,
                existingVersion = existingPayment?.version ?: 0L,
                paymentDate = paymentDate,
                amountPaise = amountPaise,
                note = note,
                allocations = allocations,
                previousAllocationIds = prevAllocIds
            ).fold(
                onSuccess = {
                    controlState.update { it.copy(feedbackMessage = "Payment saved") }
                    onComplete()
                },
                onFailure = { e ->
                    controlState.update { it.copy(actionError = e.localizedMessage ?: "Unable to save payment") }
                }
            )
        }
    }

    fun deletePayment(payment: PaymentRecord) {
        viewModelScope.launch {
            val allocIds = repository.getAllocationsForPayment(currentUserId, payment.paymentId)
                .map { it.allocationId }
            repository.deletePayment(currentUserId, payment.paymentId, allocIds).fold(
                onSuccess = { controlState.update { it.copy(feedbackMessage = "Payment deleted") } },
                onFailure = { e -> controlState.update { it.copy(actionError = e.localizedMessage ?: "Unable to delete payment") } }
            )
        }
    }

    // --- SETTINGS & SYNC ---

    fun updateLanguage(language: AppLanguage) {
        saveSettings(uiState.value.settings.copy(language = language.name))
    }

    fun updateTheme(themeMode: ThemeMode) {
        saveSettings(uiState.value.settings.copy(theme = themeMode.name))
    }

    fun updatePaymentSchedule(schedule: PeriodType) {
        controlState.update { it.copy(selectedPeriodTypeOverride = schedule) }
        saveSettings(uiState.value.settings.copy(paymentSchedule = schedule.name))
    }

    fun updateWeekStartDay(day: WeekStartDay) {
        saveSettings(uiState.value.settings.copy(weekStartingDay = day.name))
    }

    fun updateCustomCycleConfig(cutOffEndDays: List<Int>, cycleId: String, cycleName: String) {
        val error = AccountingEngine.validateCycleBoundaries(cutOffEndDays)
        if (error != null) {
            controlState.update { it.copy(actionError = error) }
            return
        }
        val updated = uiState.value.settings.copy(
            customCycleEndDays = cutOffEndDays.map { it.toLong() },
            activeRecurringCycleId = cycleId,
            customCycleName = cycleName
        )
        val slot = DairyDate.cycleSlotContaining(today, cutOffEndDays, cycleId)
        controlState.update {
            it.copy(
                customCycleMonth = slot.start.startOfMonth(),
                customRangeStartOverride = slot.start,
                customRangeEndOverride = slot.end,
                customRangeLabelOverride = slot.name,
                isTemporaryCustomRange = false,
                feedbackMessage = "Recurring payment cycle updated"
            )
        }
        saveSettings(updated)
    }

    fun updateDefaultRate(ratePaise: Long) {
        saveSettings(uiState.value.settings.copy(lastUsedMilkRatePaise = ratePaise))
    }

    private fun saveSettings(settings: UserSettings) {
        viewModelScope.launch {
            repository.updateSettings(currentUserId, settings).onFailure { e ->
                controlState.update { it.copy(actionError = e.localizedMessage ?: "Failed to update settings") }
            }
        }
    }

    fun syncNow() {
        viewModelScope.launch {
            controlState.update { it.copy(isManualSyncing = true) }
            val result = repository.triggerManualSync(currentUserId)
            controlState.update {
                it.copy(
                    isManualSyncing = false,
                    feedbackMessage = if (result.isSuccess) "Cloud sync completed" else null,
                    actionError = result.exceptionOrNull()?.localizedMessage
                )
            }
        }
    }

    fun resolveConflictKeepCloud(conflictId: String) {
        viewModelScope.launch {
            repository.resolveConflictKeepCloud(conflictId)
            controlState.update { it.copy(feedbackMessage = "Kept cloud version") }
        }
    }

    fun resolveConflictApplyLocal(conflict: SyncConflict) {
        viewModelScope.launch {
            repository.resolveConflictApplyLocal(currentUserId, conflict).fold(
                onSuccess = { controlState.update { it.copy(feedbackMessage = "Applied your version to cloud") } },
                onFailure = { e -> controlState.update { it.copy(actionError = e.localizedMessage ?: "Failed to resolve conflict") } }
            )
        }
    }

    fun deleteAllCloudData(onComplete: () -> Unit) {
        viewModelScope.launch {
            repository.deleteAllUserCloudData(currentUserId).fold(
                onSuccess = {
                    controlState.update { it.copy(feedbackMessage = "All cloud dairy data permanently deleted") }
                    onComplete()
                },
                onFailure = { e ->
                    controlState.update { it.copy(actionError = e.localizedMessage ?: "Failed to delete cloud data") }
                }
            )
        }
    }

    fun clearFeedback() {
        controlState.update { it.copy(feedbackMessage = null, actionError = null) }
    }

    companion object {
        private const val TAG = "DairyViewModel"
        const val PAGE_SIZE = 20
        private const val RECENT_PREVIEW_LIMIT = 5
        private const val SEARCH_DEBOUNCE_MS = 200L
    }
}
