package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.models.MilkEntry
import com.example.models.PaymentAllocation
import com.example.models.PaymentRecord
import com.example.models.PeriodType
import com.example.ui.components.DairyDatePickerDialog
import com.example.ui.components.PaymentStatusBadge
import com.example.ui.components.PeriodNavigatorBar
import com.example.ui.components.PeriodSegmentedToggle
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalExtendedColors
import com.example.utilities.DairyDate
import com.example.utilities.LocalAppStrings
import com.example.utilities.MoneyMath
import com.example.utilities.PeriodSummary
import com.example.viewmodels.CustomRangePreset
import com.example.viewmodels.DairyUiState

@Composable
fun PaymentsScreen(
    uiState: DairyUiState,
    onSelectPeriodType: (PeriodType) -> Unit,
    onPreviousPeriod: () -> Unit,
    onNextPeriod: () -> Unit,
    onJumpToDate: (DairyDate) -> Unit,
    onShiftCycleMonth: (Int) -> Unit,
    onSelectCustomRange: (start: DairyDate, end: DairyDate, name: String?, isTemporary: Boolean) -> Unit,
    onApplyQuickPreset: (CustomRangePreset) -> Unit,
    onSaveCustomPeriod: (name: String, start: DairyDate, end: DairyDate, cycleId: String) -> Unit,
    onDeleteCustomPeriod: (String) -> Unit,
    onUpdateCycleConfig: (cutOffEndDays: List<Int>, cycleId: String, cycleName: String) -> Unit,
    onAddPayment: () -> Unit,
    onAddPaymentForPeriod: (PeriodSummary) -> Unit,
    onEditPayment: (PaymentRecord) -> Unit,
    onDeletePayment: (PaymentRecord) -> Unit,
    onEditMilkEntry: (MilkEntry) -> Unit,
    onDeleteMilkEntry: (MilkEntry) -> Unit,
    onLoadMorePayments: () -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val strings = LocalAppStrings.current
    val ext = LocalExtendedColors.current
    val listState = rememberLazyListState()
    var showCalendar by remember { mutableStateOf(false) }
    var deleteCandidate by remember { mutableStateOf<PaymentRecord?>(null) }
    var deleteSavedPeriodId by remember { mutableStateOf<String?>(null) }

    // Custom date-range picker local draft state
    var draftStartDate by remember { mutableStateOf(uiState.customRangeStart) }
    var draftEndDate by remember { mutableStateOf(uiState.customRangeEnd) }
    var pickingCustomStart by remember { mutableStateOf(false) }
    var pickingCustomEnd by remember { mutableStateOf(false) }
    var customDateError by remember { mutableStateOf<String?>(null) }
    var showSavePeriodDialog by remember { mutableStateOf(false) }
    var showCycleConfigDialog by remember { mutableStateOf(false) }
    var inspectingPeriodKey by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(uiState.customRangeStart, uiState.customRangeEnd) {
        draftStartDate = uiState.customRangeStart
        draftEndDate = uiState.customRangeEnd
        customDateError = null
    }

    val summary = uiState.selectedPeriodSummary
    val progress = if (summary.totalEarningsPaise > 0L) {
        (summary.paymentForPeriodPaise.toFloat() / summary.totalEarningsPaise.toFloat()).coerceIn(0f, 1f)
    } else if (summary.paymentForPeriodPaise > 0L) {
        1f
    } else {
        0f
    }
    val allocationsByPayment = remember(uiState.allocations) {
        uiState.allocations.groupBy { it.paymentId }
    }
    val paymentMap = remember(uiState.payments) {
        uiState.payments.associateBy { it.paymentId }
    }
    val inspectingSummary = remember(inspectingPeriodKey, uiState.customPeriodHistory, uiState.selectedPeriodSummary) {
        val key = inspectingPeriodKey ?: return@remember null
        if (uiState.selectedPeriodSummary.periodKey == key) {
            uiState.selectedPeriodSummary
        } else {
            uiState.customPeriodHistory.firstOrNull { it.periodKey == key }
        }
    }

    val shouldLoadMore by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && lastVisible >= total - 4
        }
    }
    LaunchedEffect(shouldLoadMore, uiState.hasMorePayments, uiState.pagedPayments.size) {
        if (shouldLoadMore && uiState.hasMorePayments) {
            onLoadMorePayments()
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("payments_screen_list"),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 12.dp,
            bottom = contentPadding.calculateBottomPadding() + 96.dp,
            start = 16.dp,
            end = 16.dp
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.navPayments,
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Button(
                    onClick = onAddPayment,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("add_payment_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.addPayment)
                }
            }
        }

        // 3-Way Toggle: [ WEEKLY ] [ MONTHLY ] [ CUSTOM ] + Navigator
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PeriodSegmentedToggle(
                    selected = uiState.selectedPeriodType,
                    onSelect = onSelectPeriodType
                )
                PeriodNavigatorBar(
                    label = if (uiState.selectedPeriodType == PeriodType.CUSTOM) {
                        summary.label
                    } else {
                        summary.label
                    },
                    onPrevious = onPreviousPeriod,
                    onNext = onNextPeriod,
                    onOpenCalendar = { showCalendar = true }
                )
            }
        }

        if (uiState.selectedPeriodType == PeriodType.CUSTOM) {
            customPaymentContent(
                uiState = uiState,
                strings = strings,
                draftStartDate = draftStartDate,
                draftEndDate = draftEndDate,
                dateRangeError = customDateError,
                paymentMap = paymentMap,
                onApplyPreset = onApplyQuickPreset,
                onFocusCustomDatePicker = { pickingCustomStart = true },
                onShiftCycleMonth = onShiftCycleMonth,
                onOpenCycleConfig = { showCycleConfigDialog = true },
                onSelectCycleSlot = { slot ->
                    onSelectCustomRange(slot.periodStart, slot.periodEnd, slot.periodName, false)
                },
                onPickStartDate = { pickingCustomStart = true },
                onPickEndDate = { pickingCustomEnd = true },
                onViewSummaryClicked = {
                    if (draftStartDate > draftEndDate) {
                        customDateError = "Start date cannot be later than end date."
                    } else {
                        customDateError = null
                        onSelectCustomRange(draftStartDate, draftEndDate, null, true)
                    }
                },
                onOpenSavePeriodDialog = {
                    if (draftStartDate > draftEndDate) {
                        customDateError = "Start date cannot be later than end date."
                    } else {
                        customDateError = null
                        showSavePeriodDialog = true
                    }
                },
                onInspectPeriod = { period ->
                    inspectingPeriodKey = period.periodKey
                },
                onDeleteSavedPeriod = { periodId ->
                    deleteSavedPeriodId = periodId
                }
            )
        } else {
            // Existing WEEKLY / MONTHLY Main Period Accounting Card (Preserved)
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, ext.subtleBorder),
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("payment_period_settlement_card")
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = summary.label,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${summary.periodStart.toDisplayString()} – ${summary.periodEnd.toDisplayString()}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            PaymentStatusBadge(status = summary.status)
                        }

                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = when {
                                summary.advanceCreditPaise > 0L -> ext.advance
                                summary.outstandingPaise == 0L && summary.totalEarningsPaise > 0L -> ext.paid
                                summary.paymentForPeriodPaise > 0L -> ext.partial
                                else -> ext.pending
                            },
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = strings.totalMilkSupplied,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = MoneyMath.formatLitres(summary.totalMilkMl),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = strings.totalEarnedPeriod,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = MoneyMath.formatRupees(summary.totalEarningsPaise),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                            }
                        }

                        HorizontalDivider(color = ext.subtleBorder)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = strings.paidForThisPeriod,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = MoneyMath.formatRupees(summary.paymentForPeriodPaise),
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = ext.paid
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                if (summary.advanceCreditPaise > 0L) {
                                    Text(
                                        text = strings.advanceCredit,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ext.advance
                                    )
                                    Text(
                                        text = MoneyMath.formatRupees(summary.advanceCreditPaise),
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = ext.advance
                                    )
                                } else {
                                    Text(
                                        text = strings.remainingBalance,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (summary.outstandingPaise > 0L) ext.pending else ext.paid
                                    )
                                    Text(
                                        text = MoneyMath.formatRupees(summary.outstandingPaise),
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = if (summary.outstandingPaise > 0L) ext.pending else ext.paid
                                    )
                                }
                            }
                        }

                        if (summary.allocationsForPeriod.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = ext.paidContainer.copy(alpha = 0.65f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Payments Settling This Period",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ext.paid,
                                        fontWeight = FontWeight.Bold
                                    )
                                    summary.allocationsForPeriod.forEach { alloc ->
                                        val pay = paymentMap[alloc.paymentId]
                                        val payDate = pay?.let { DairyDate.formatIsoDisplay(it.paymentDate) } ?: ""
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "Received on $payDate",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = MoneyMath.formatRupees(alloc.allocatedAmountPaise),
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                color = ext.paid
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = strings.actualCashReceivedInPeriod,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = MoneyMath.formatRupees(summary.actualCashReceivedInPeriodPaise),
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Info,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = strings.cashReceivedHint,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Complete Payment History Section (Paginated 20 records/page)
        item(key = "payments_history_header") {
            Text(
                text = "${strings.paymentHistory} (${uiState.totalPaymentsCount})",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        if (uiState.pagedPayments.isEmpty()) {
            item(key = "payments_history_empty") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, ext.subtleBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Payments,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = "No payments recorded yet. Tap + ${strings.addPayment} when the dairy pays.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(uiState.pagedPayments, key = { it.paymentId }) { payment ->
                val allocs = allocationsByPayment[payment.paymentId].orEmpty()
                PaymentHistoryCard(
                    payment = payment,
                    allocations = allocs,
                    onEdit = { onEditPayment(payment) },
                    onDelete = { deleteCandidate = payment }
                )
            }
            if (uiState.hasMorePayments) {
                item(key = "payments_load_more_footer") {
                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.5.dp
                        )
                    }
                }
            }
        }
    }

    if (showCalendar) {
        DairyDatePickerDialog(
            initialDate = if (uiState.selectedPeriodType == PeriodType.CUSTOM) uiState.customRangeStart else uiState.anchorDate,
            onDismiss = { showCalendar = false },
            onDateSelected = {
                showCalendar = false
                onJumpToDate(it)
            }
        )
    }

    if (pickingCustomStart) {
        DairyDatePickerDialog(
            initialDate = draftStartDate,
            onDismiss = { pickingCustomStart = false },
            onDateSelected = { selected ->
                draftStartDate = selected
                customDateError = if (draftStartDate > draftEndDate) {
                    "Start date cannot be later than end date."
                } else {
                    null
                }
                pickingCustomStart = false
            }
        )
    }

    if (pickingCustomEnd) {
        DairyDatePickerDialog(
            initialDate = draftEndDate,
            onDismiss = { pickingCustomEnd = false },
            onDateSelected = { selected ->
                draftEndDate = selected
                customDateError = if (draftStartDate > draftEndDate) {
                    "Start date cannot be later than end date."
                } else {
                    null
                }
                pickingCustomEnd = false
            }
        )
    }

    if (showSavePeriodDialog) {
        SaveCustomPeriodDialog(
            startDate = draftStartDate,
            endDate = draftEndDate,
            existingPeriods = uiState.customPeriods,
            onDismiss = { showSavePeriodDialog = false },
            onSave = { name ->
                onSaveCustomPeriod(name, draftStartDate, draftEndDate, uiState.settings.activeRecurringCycleId)
                showSavePeriodDialog = false
            }
        )
    }

    if (showCycleConfigDialog) {
        CycleBoundaryConfigDialog(
            currentCutOffs = uiState.settings.resolvedCycleEndDays(),
            onDismiss = { showCycleConfigDialog = false },
            onSave = { cutOffs, cycleId, cycleName ->
                onUpdateCycleConfig(cutOffs, cycleId, cycleName)
                showCycleConfigDialog = false
            }
        )
    }

    inspectingSummary?.let { periodSummary ->
        CustomPeriodDetailSheet(
            summary = periodSummary,
            paymentsById = paymentMap,
            onDismiss = { inspectingPeriodKey = null },
            onAddPaymentForPeriod = { target ->
                inspectingPeriodKey = null
                onAddPaymentForPeriod(target)
            },
            onEditMilkEntry = onEditMilkEntry,
            onDeleteMilkEntry = onDeleteMilkEntry,
            onEditPayment = onEditPayment,
            onDeletePayment = onDeletePayment
        )
    }

    deleteSavedPeriodId?.let { periodId ->
        AlertDialog(
            onDismissRequest = { deleteSavedPeriodId = null },
            title = { Text("Remove Saved Period?") },
            text = { Text("Only this saved period label will be removed. Your milk entries and payments remain completely safe.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteCustomPeriod(periodId)
                        deleteSavedPeriodId = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = ext.pending)
                ) { Text(strings.delete) }
            },
            dismissButton = {
                TextButton(onClick = { deleteSavedPeriodId = null }) { Text(strings.cancel) }
            }
        )
    }

    deleteCandidate?.let { payment ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text(strings.confirmDeleteTitle) },
            text = { Text(strings.confirmDeletePaymentMsg) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeletePayment(payment)
                        deleteCandidate = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = ext.pending)
                ) {
                    Text(strings.delete)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) {
                    Text(strings.cancel)
                }
            }
        )
    }
}

@Composable
private fun PaymentHistoryCard(
    payment: PaymentRecord,
    allocations: List<PaymentAllocation>,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val ext = LocalExtendedColors.current
    val receivedDate = DairyDate.formatIsoDisplay(payment.paymentDate)
    val allocatedTotal = allocations.sumOf { it.allocatedAmountPaise }
    val unallocated = (payment.amountPaise - allocatedTotal).coerceAtLeast(0L)

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.subtleBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Received $receivedDate",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (payment.note.isNotBlank()) {
                        Text(
                            text = payment.note,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = MoneyMath.formatRupees(payment.amountPaise),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = ext.paid
                    )
                    IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit payment",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete payment",
                            tint = ext.pending,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (allocations.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = ext.advanceContainer
                ) {
                    Text(
                        text = "Unallocated Advance • ${MoneyMath.formatRupees(payment.amountPaise)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.advance,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            } else {
                allocations.forEach { alloc ->
                    val s = DairyDate.formatIsoShortDayMonth(alloc.periodStart)
                    val e = DairyDate.formatIsoDisplay(alloc.periodEnd)
                    val labelPrefix = if (alloc.periodName.isNotBlank()) alloc.periodName else alloc.periodType
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "$labelPrefix ($s – $e)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = MoneyMath.formatRupees(alloc.allocatedAmountPaise),
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                if (unallocated > 0L) {
                    Text(
                        text = "Unallocated Advance: ${MoneyMath.formatRupees(unallocated)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.advance
                    )
                }
            }
        }
    }
}
