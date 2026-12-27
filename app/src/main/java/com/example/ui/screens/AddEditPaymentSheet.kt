package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.models.CustomPeriod
import com.example.models.PaymentAllocation
import com.example.models.PaymentRecord
import com.example.models.PeriodType
import com.example.models.WeekStartDay
import com.example.repositories.AllocationDraft
import com.example.ui.components.DairyDatePickerDialog
import com.example.ui.components.PeriodNavigatorBar
import com.example.ui.components.PeriodSegmentedToggle
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalExtendedColors
import com.example.utilities.DairyDate
import com.example.utilities.LocalAppStrings
import com.example.utilities.MoneyMath
import com.example.utilities.PeriodSummary
import com.example.utilities.SuggestedSplit

private enum class AllocationMode {
    SINGLE_PERIOD,
    MULTI_PERIOD,
    UNALLOCATED_ADVANCE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditPaymentSheet(
    editingPayment: PaymentRecord?,
    existingAllocationsForPayment: List<PaymentAllocation>,
    defaultPeriodType: PeriodType,
    defaultAnchorDate: DairyDate,
    preselectedCustomPeriod: PeriodSummary? = null,
    cycleMonthSummaries: List<PeriodSummary> = emptyList(),
    savedCustomPeriods: List<CustomPeriod> = emptyList(),
    weekStartDay: WeekStartDay,
    cutOffEndDays: List<Int> = listOf(10, 20),
    recurringCycleId: String = "cycle_10_day_default",
    computePeriodSummary: (PeriodType, DairyDate) -> PeriodSummary,
    computeCustomSummary: (DairyDate, DairyDate, String) -> PeriodSummary,
    suggestSplits: (
        amountPaise: Long,
        targetPeriodType: PeriodType,
        anchorDate: DairyDate,
        excludePaymentId: String?
    ) -> List<SuggestedSplit>,
    onDismiss: () -> Unit,
    onSave: (
        existing: PaymentRecord?,
        paymentDateIso: String,
        amountPaise: Long,
        note: String,
        allocations: List<AllocationDraft>
    ) -> Unit
) {
    val strings = LocalAppStrings.current
    val ext = LocalExtendedColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val defaultCycleSlot = remember(defaultAnchorDate, cutOffEndDays, recurringCycleId) {
        DairyDate.cycleSlotContaining(defaultAnchorDate, cutOffEndDays, recurringCycleId)
    }

    var paymentDate by remember(editingPayment) {
        mutableStateOf(
            editingPayment?.let { DairyDate.parseIso(it.paymentDate) } ?: DairyDate.today()
        )
    }
    var amountText by remember(editingPayment, preselectedCustomPeriod) {
        val prefill = when {
            editingPayment != null -> MoneyMath.formatPaisePlain(editingPayment.amountPaise)
            preselectedCustomPeriod != null && preselectedCustomPeriod.outstandingPaise > 0L ->
                MoneyMath.formatPaisePlain(preselectedCustomPeriod.outstandingPaise)
            else -> ""
        }
        mutableStateOf(prefill)
    }
    var noteText by remember(editingPayment) {
        mutableStateOf(editingPayment?.note ?: "")
    }

    val initialMode = when {
        editingPayment == null -> AllocationMode.SINGLE_PERIOD
        existingAllocationsForPayment.isEmpty() -> AllocationMode.UNALLOCATED_ADVANCE
        existingAllocationsForPayment.size > 1 -> AllocationMode.MULTI_PERIOD
        else -> AllocationMode.SINGLE_PERIOD
    }
    var allocationMode by remember(editingPayment) { mutableStateOf(initialMode) }

    val firstExistingAlloc = existingAllocationsForPayment.firstOrNull()

    // Single-period target state
    var targetPeriodType by remember(editingPayment, preselectedCustomPeriod) {
        mutableStateOf(
            when {
                firstExistingAlloc != null -> firstExistingAlloc.resolvedPeriodType()
                preselectedCustomPeriod != null -> preselectedCustomPeriod.periodType
                else -> defaultPeriodType
            }
        )
    }
    var targetAnchorDate by remember(editingPayment, preselectedCustomPeriod) {
        mutableStateOf(
            firstExistingAlloc?.let { DairyDate.parseIso(it.periodStart) }
                ?: preselectedCustomPeriod?.periodStart
                ?: defaultAnchorDate
        )
    }
    var targetCustomStart by remember(editingPayment, preselectedCustomPeriod) {
        mutableStateOf(
            firstExistingAlloc?.takeIf { it.resolvedPeriodType() == PeriodType.CUSTOM }
                ?.let { DairyDate.parseIso(it.periodStart) }
                ?: preselectedCustomPeriod?.periodStart
                ?: defaultCycleSlot.start
        )
    }
    var targetCustomEnd by remember(editingPayment, preselectedCustomPeriod) {
        mutableStateOf(
            firstExistingAlloc?.takeIf { it.resolvedPeriodType() == PeriodType.CUSTOM }
                ?.let { DairyDate.parseIso(it.periodEnd) }
                ?: preselectedCustomPeriod?.periodEnd
                ?: defaultCycleSlot.end
        )
    }
    var targetCustomName by remember(editingPayment, preselectedCustomPeriod) {
        mutableStateOf(
            firstExistingAlloc?.takeIf { it.resolvedPeriodType() == PeriodType.CUSTOM }?.periodName
                ?.ifBlank { "" }
                ?: preselectedCustomPeriod?.periodName
                ?: defaultCycleSlot.name
        )
    }
    var targetCustomCycleId by remember(editingPayment, preselectedCustomPeriod) {
        mutableStateOf(
            firstExistingAlloc?.recurringCycleId
                ?: preselectedCustomPeriod?.recurringCycleId
                ?: recurringCycleId
        )
    }

    // Multi-period split state
    var splitPeriodType by remember(editingPayment, preselectedCustomPeriod) {
        mutableStateOf(
            existingAllocationsForPayment.firstOrNull()?.resolvedPeriodType()
                ?: preselectedCustomPeriod?.periodType
                ?: defaultPeriodType
        )
    }
    val splitRows = remember(editingPayment) {
        mutableStateListOf<MultiSplitRow>().apply {
            if (existingAllocationsForPayment.size > 1) {
                existingAllocationsForPayment.forEach { a ->
                    val s = DairyDate.parseIso(a.periodStart) ?: defaultAnchorDate
                    val e = DairyDate.parseIso(a.periodEnd) ?: s
                    add(
                        MultiSplitRow(
                            periodType = a.resolvedPeriodType(),
                            periodStart = s,
                            periodEnd = e,
                            periodName = a.periodName,
                            recurringCycleId = a.recurringCycleId,
                            amountText = MoneyMath.formatPaisePlain(a.allocatedAmountPaise)
                        )
                    )
                }
            }
        }
    }

    var showPaymentDatePicker by remember { mutableStateOf(false) }
    var showTargetPeriodCalendar by remember { mutableStateOf(false) }
    var showSingleCustomStartPicker by remember { mutableStateOf(false) }
    var showSingleCustomEndPicker by remember { mutableStateOf(false) }
    var splitPickingStartIndex by remember { mutableStateOf<Int?>(null) }
    var splitPickingEndIndex by remember { mutableStateOf<Int?>(null) }
    var validationError by remember { mutableStateOf<String?>(null) }
    var customRangeError by remember { mutableStateOf<String?>(null) }

    val parsedAmountPaise = MoneyMath.parseRupeesToPaise(amountText) ?: 0L

    fun applySmartAutoSplit(periodType: PeriodType) {
        val suggested = suggestSplits(
            parsedAmountPaise,
            periodType,
            defaultAnchorDate,
            editingPayment?.paymentId
        )
        splitRows.clear()
        if (suggested.isNotEmpty()) {
            suggested.forEach { item ->
                splitRows.add(
                    MultiSplitRow(
                        periodType = item.periodType,
                        periodStart = item.periodStart,
                        periodEnd = item.periodEnd,
                        periodName = item.periodName,
                        recurringCycleId = item.recurringCycleId,
                        amountText = if (item.suggestedAmountPaise > 0L) {
                            MoneyMath.formatPaisePlain(item.suggestedAmountPaise)
                        } else ""
                    )
                )
            }
        } else {
            // Fallback: seed two adjacent periods of the selected type
            when (periodType) {
                PeriodType.CUSTOM -> {
                    val prev = DairyDate.previousCycleSlot(defaultCycleSlot, cutOffEndDays, recurringCycleId)
                    splitRows.add(
                        MultiSplitRow(PeriodType.CUSTOM, prev.start, prev.end, prev.name, recurringCycleId, "")
                    )
                    splitRows.add(
                        MultiSplitRow(PeriodType.CUSTOM, defaultCycleSlot.start, defaultCycleSlot.end, defaultCycleSlot.name, recurringCycleId, "")
                    )
                }
                PeriodType.WEEKLY -> {
                    val prevStart = defaultAnchorDate.minusDays(7).startOfWeek(weekStartDay)
                    val currStart = defaultAnchorDate.startOfWeek(weekStartDay)
                    splitRows.add(
                        MultiSplitRow(PeriodType.WEEKLY, prevStart, prevStart.endOfWeek(weekStartDay), "", "", "")
                    )
                    splitRows.add(
                        MultiSplitRow(PeriodType.WEEKLY, currStart, currStart.endOfWeek(weekStartDay), "", "", "")
                    )
                }
                PeriodType.MONTHLY -> {
                    val prevMonth = defaultAnchorDate.startOfMonth().plusMonths(-1)
                    val currMonth = defaultAnchorDate.startOfMonth()
                    splitRows.add(
                        MultiSplitRow(PeriodType.MONTHLY, prevMonth.startOfMonth(), prevMonth.endOfMonth(), prevMonth.toMonthYearString(), "", "")
                    )
                    splitRows.add(
                        MultiSplitRow(PeriodType.MONTHLY, currMonth.startOfMonth(), currMonth.endOfMonth(), currMonth.toMonthYearString(), "", "")
                    )
                }
            }
        }
        validationError = null
    }

    val targetSummary = remember(targetPeriodType, targetAnchorDate, targetCustomStart, targetCustomEnd, targetCustomName) {
        if (targetPeriodType == PeriodType.CUSTOM) {
            val s = minOf(targetCustomStart, targetCustomEnd)
            val e = maxOf(targetCustomStart, targetCustomEnd)
            computeCustomSummary(s, e, targetCustomName)
        } else {
            computePeriodSummary(targetPeriodType, targetAnchorDate)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (editingPayment == null) strings.addPayment else strings.editPayment,
                    style = MaterialTheme.typography.headlineMedium
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = strings.cancel)
                }
            }

            // 1. Actual Payment Received Date (EXPLICITLY SEPARATE from Milk Delivery Period)
            Surface(
                onClick = { showPaymentDatePicker = true },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, ext.subtleBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("payment_received_date_selector")
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = strings.paymentReceivedDate,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = paymentDate.toFullDisplayString(),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.CalendarMonth,
                        contentDescription = "Select actual payment date",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // 2. Payment Amount Received
            OutlinedTextField(
                value = amountText,
                onValueChange = { input ->
                    if (input.isEmpty() || input.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                        amountText = input
                        validationError = null
                    }
                },
                label = { Text(strings.amountReceived) },
                prefix = { Text("₹") },
                placeholder = { Text("2000.00") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("payment_amount_input")
            )

            // 3. Allocation Mode Selector (Single Period / Multi-Period Split / Unallocated Advance)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = strings.selectPeriodToSettle,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = allocationMode == AllocationMode.SINGLE_PERIOD,
                        onClick = { allocationMode = AllocationMode.SINGLE_PERIOD },
                        label = { Text("Single", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("alloc_mode_single")
                    )
                    FilterChip(
                        selected = allocationMode == AllocationMode.MULTI_PERIOD,
                        onClick = {
                            allocationMode = AllocationMode.MULTI_PERIOD
                            if (splitRows.isEmpty()) {
                                applySmartAutoSplit(splitPeriodType)
                            }
                        },
                        label = { Text("Split", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("alloc_mode_split")
                    )
                    FilterChip(
                        selected = allocationMode == AllocationMode.UNALLOCATED_ADVANCE,
                        onClick = { allocationMode = AllocationMode.UNALLOCATED_ADVANCE },
                        label = { Text("Advance", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("alloc_mode_advance")
                    )
                }
            }

            when (allocationMode) {
                AllocationMode.SINGLE_PERIOD -> {
                    PeriodSegmentedToggle(
                        selected = targetPeriodType,
                        onSelect = {
                            targetPeriodType = it
                            customRangeError = null
                        }
                    )

                    if (targetPeriodType == PeriodType.CUSTOM) {
                        CustomSinglePeriodSelector(
                            startDate = targetCustomStart,
                            endDate = targetCustomEnd,
                            cycleMonthSummaries = cycleMonthSummaries,
                            savedCustomPeriods = savedCustomPeriods,
                            dateRangeError = customRangeError,
                            onSelectPresetPeriod = { s, e, name, cId ->
                                targetCustomStart = s
                                targetCustomEnd = e
                                targetCustomName = name
                                targetCustomCycleId = cId
                                customRangeError = null
                            },
                            onPickStartDate = { showSingleCustomStartPicker = true },
                            onPickEndDate = { showSingleCustomEndPicker = true }
                        )
                    } else {
                        PeriodNavigatorBar(
                            label = targetSummary.label,
                            onPrevious = {
                                targetAnchorDate = if (targetPeriodType == PeriodType.WEEKLY) {
                                    targetAnchorDate.minusDays(7)
                                } else {
                                    targetAnchorDate.startOfMonth().plusMonths(-1)
                                }
                            },
                            onNext = {
                                targetAnchorDate = if (targetPeriodType == PeriodType.WEEKLY) {
                                    targetAnchorDate.plusDays(7)
                                } else {
                                    targetAnchorDate.startOfMonth().plusMonths(1)
                                }
                            },
                            onOpenCalendar = { showTargetPeriodCalendar = true }
                        )
                    }

                    // Show outstanding balance for selected period BEFORE saving + quick fill!
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (targetSummary.outstandingPaise > 0L) ext.pendingContainer else ext.paidContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Outstanding for ${targetSummary.label}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = MoneyMath.formatRupees(targetSummary.outstandingPaise),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = if (targetSummary.outstandingPaise > 0L) ext.pending else ext.paid
                                )
                            }
                            if (targetSummary.outstandingPaise > 0L) {
                                TextButton(
                                    onClick = {
                                        amountText = MoneyMath.formatPaisePlain(targetSummary.outstandingPaise)
                                    }
                                ) {
                                    Text("Fill Pending")
                                }
                            }
                        }
                    }
                }

                AllocationMode.MULTI_PERIOD -> {
                    MultiPeriodSplitSection(
                        splitPeriodType = splitPeriodType,
                        splitRows = splitRows,
                        parsedAmountPaise = parsedAmountPaise,
                        resolveRowSummary = { row ->
                            if (row.periodType == PeriodType.CUSTOM) {
                                computeCustomSummary(
                                    minOf(row.periodStart, row.periodEnd),
                                    maxOf(row.periodStart, row.periodEnd),
                                    row.periodName
                                )
                            } else {
                                computePeriodSummary(row.periodType, row.periodStart)
                            }
                        },
                        onChangeSplitPeriodType = { newType ->
                            splitPeriodType = newType
                            applySmartAutoSplit(newType)
                        },
                        onAutoFillOldestUnpaid = { applySmartAutoSplit(splitPeriodType) },
                        onStepRowPeriod = { idx, delta ->
                            val row = splitRows[idx]
                            val updated = when (row.periodType) {
                                PeriodType.WEEKLY -> {
                                    val moved = if (delta < 0) row.periodStart.minusDays(7) else row.periodStart.plusDays(7)
                                    row.copy(
                                        periodStart = moved.startOfWeek(weekStartDay),
                                        periodEnd = moved.endOfWeek(weekStartDay),
                                        periodName = ""
                                    )
                                }
                                PeriodType.MONTHLY -> {
                                    val moved = row.periodStart.startOfMonth().plusMonths(delta)
                                    row.copy(
                                        periodStart = moved.startOfMonth(),
                                        periodEnd = moved.endOfMonth(),
                                        periodName = moved.toMonthYearString()
                                    )
                                }
                                PeriodType.CUSTOM -> {
                                    val curr = DairyDate.cycleSlotContaining(row.periodStart, cutOffEndDays, recurringCycleId)
                                    val next = if (delta < 0) {
                                        DairyDate.previousCycleSlot(curr, cutOffEndDays, recurringCycleId)
                                    } else {
                                        DairyDate.nextCycleSlot(curr, cutOffEndDays, recurringCycleId)
                                    }
                                    row.copy(
                                        periodStart = next.start,
                                        periodEnd = next.end,
                                        periodName = next.name,
                                        recurringCycleId = recurringCycleId
                                    )
                                }
                            }
                            splitRows[idx] = updated
                        },
                        onPickRowCustomStart = { splitPickingStartIndex = it },
                        onPickRowCustomEnd = { splitPickingEndIndex = it },
                        onUpdateRowAmount = { idx, txt ->
                            splitRows[idx] = splitRows[idx].copy(amountText = txt)
                            validationError = null
                        },
                        onRemoveRow = { idx -> splitRows.removeAt(idx) },
                        onAddRow = {
                            val last = splitRows.lastOrNull()
                            val added = when (splitPeriodType) {
                                PeriodType.CUSTOM -> {
                                    val base = last?.let {
                                        DairyDate.nextCycleSlot(
                                            DairyDate.cycleSlotContaining(it.periodStart, cutOffEndDays, recurringCycleId),
                                            cutOffEndDays,
                                            recurringCycleId
                                        )
                                    } ?: defaultCycleSlot
                                    MultiSplitRow(PeriodType.CUSTOM, base.start, base.end, base.name, recurringCycleId, "")
                                }
                                PeriodType.WEEKLY -> {
                                    val base = (last?.periodStart?.plusDays(7) ?: defaultAnchorDate).startOfWeek(weekStartDay)
                                    MultiSplitRow(PeriodType.WEEKLY, base, base.endOfWeek(weekStartDay), "", "", "")
                                }
                                PeriodType.MONTHLY -> {
                                    val base = (last?.periodStart?.startOfMonth()?.plusMonths(1) ?: defaultAnchorDate.startOfMonth())
                                    MultiSplitRow(PeriodType.MONTHLY, base.startOfMonth(), base.endOfMonth(), base.toMonthYearString(), "", "")
                                }
                            }
                            splitRows.add(added)
                        }
                    )
                }

                AllocationMode.UNALLOCATED_ADVANCE -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ext.advanceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "This payment will be stored as an unallocated advance credit. It will not be auto-applied to future milk entries without your confirmation.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.advance,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            // Optional Note / Reference
            OutlinedTextField(
                value = noteText,
                onValueChange = { if (it.length <= 300) noteText = it },
                label = { Text(strings.notesOptionalLabel) },
                placeholder = { Text("Cash / UPI / Dairy passbook ref...") },
                maxLines = 2,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            if (validationError != null) {
                Text(
                    text = validationError ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.pending
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                ) {
                    Text(strings.cancel)
                }
                Button(
                    onClick = {
                        if (parsedAmountPaise <= 0L) {
                            validationError = "Payment amount must be greater than zero"
                            return@Button
                        }
                        val drafts = when (allocationMode) {
                            AllocationMode.SINGLE_PERIOD -> {
                                if (targetPeriodType == PeriodType.CUSTOM && targetCustomStart > targetCustomEnd) {
                                    validationError = "Start date cannot be later than end date."
                                    return@Button
                                }
                                val startIso = targetSummary.periodStart.toIsoString()
                                val endIso = targetSummary.periodEnd.toIsoString()
                                listOf(
                                    AllocationDraft(
                                        periodType = targetPeriodType,
                                        periodStart = startIso,
                                        periodEnd = endIso,
                                        allocatedAmountPaise = parsedAmountPaise,
                                        periodKey = if (targetPeriodType == PeriodType.CUSTOM) {
                                            DairyDate.buildCustomPeriodKey(startIso, endIso)
                                        } else {
                                            "${targetPeriodType.name}:$startIso:$endIso"
                                        },
                                        periodName = if (targetPeriodType == PeriodType.CUSTOM) {
                                            targetCustomName.ifBlank { DairyDate.formatDateRange(targetSummary.periodStart, targetSummary.periodEnd) }
                                        } else {
                                            targetSummary.label
                                        },
                                        recurringCycleId = if (targetPeriodType == PeriodType.CUSTOM) targetCustomCycleId else ""
                                    )
                                )
                            }
                            AllocationMode.MULTI_PERIOD -> {
                                val list = mutableListOf<AllocationDraft>()
                                for (row in splitRows) {
                                    val amt = MoneyMath.parseRupeesToPaise(row.amountText) ?: 0L
                                    if (amt <= 0L) continue
                                    if (row.periodType == PeriodType.CUSTOM && row.periodStart > row.periodEnd) {
                                        validationError = "A split row has a start date later than its end date."
                                        return@Button
                                    }
                                    val pStart = when (row.periodType) {
                                        PeriodType.WEEKLY -> row.periodStart.startOfWeek(weekStartDay)
                                        PeriodType.MONTHLY -> row.periodStart.startOfMonth()
                                        PeriodType.CUSTOM -> row.periodStart
                                    }
                                    val pEnd = when (row.periodType) {
                                        PeriodType.WEEKLY -> row.periodStart.endOfWeek(weekStartDay)
                                        PeriodType.MONTHLY -> row.periodStart.endOfMonth()
                                        PeriodType.CUSTOM -> row.periodEnd
                                    }
                                    val startIso = pStart.toIsoString()
                                    val endIso = pEnd.toIsoString()
                                    val key = if (row.periodType == PeriodType.CUSTOM) {
                                        DairyDate.buildCustomPeriodKey(startIso, endIso)
                                    } else {
                                        "${row.periodType.name}:$startIso:$endIso"
                                    }
                                    list.add(
                                        AllocationDraft(
                                            periodType = row.periodType,
                                            periodStart = startIso,
                                            periodEnd = endIso,
                                            allocatedAmountPaise = amt,
                                            periodKey = key,
                                            periodName = row.periodName.ifBlank { DairyDate.formatDateRange(pStart, pEnd) },
                                            recurringCycleId = row.recurringCycleId
                                        )
                                    )
                                }
                                val allocSum = list.sumOf { it.allocatedAmountPaise }
                                if (allocSum > parsedAmountPaise) {
                                    validationError = "Sum of allocations cannot exceed actual payment received"
                                    return@Button
                                }
                                list
                            }
                            AllocationMode.UNALLOCATED_ADVANCE -> emptyList()
                        }

                        onSave(
                            editingPayment,
                            paymentDate.toIsoString(),
                            parsedAmountPaise,
                            noteText,
                            drafts
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1.4f)
                        .height(50.dp)
                        .testTag("save_payment_button")
                ) {
                    Text(strings.savePayment, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    if (showPaymentDatePicker) {
        DairyDatePickerDialog(
            initialDate = paymentDate,
            onDismiss = { showPaymentDatePicker = false },
            onDateSelected = {
                paymentDate = it
                showPaymentDatePicker = false
            }
        )
    }

    if (showTargetPeriodCalendar) {
        DairyDatePickerDialog(
            initialDate = targetAnchorDate,
            onDismiss = { showTargetPeriodCalendar = false },
            onDateSelected = {
                targetAnchorDate = it
                showTargetPeriodCalendar = false
            }
        )
    }

    if (showSingleCustomStartPicker) {
        DairyDatePickerDialog(
            initialDate = targetCustomStart,
            onDismiss = { showSingleCustomStartPicker = false },
            onDateSelected = { picked ->
                targetCustomStart = picked
                targetCustomName = DairyDate.formatDateRange(picked, targetCustomEnd)
                targetCustomCycleId = ""
                customRangeError = if (targetCustomStart > targetCustomEnd) {
                    "Start date cannot be later than end date."
                } else null
                showSingleCustomStartPicker = false
            }
        )
    }

    if (showSingleCustomEndPicker) {
        DairyDatePickerDialog(
            initialDate = targetCustomEnd,
            onDismiss = { showSingleCustomEndPicker = false },
            onDateSelected = { picked ->
                targetCustomEnd = picked
                targetCustomName = DairyDate.formatDateRange(targetCustomStart, picked)
                targetCustomCycleId = ""
                customRangeError = if (targetCustomStart > targetCustomEnd) {
                    "Start date cannot be later than end date."
                } else null
                showSingleCustomEndPicker = false
            }
        )
    }

    splitPickingStartIndex?.let { idx ->
        if (idx in splitRows.indices) {
            DairyDatePickerDialog(
                initialDate = splitRows[idx].periodStart,
                onDismiss = { splitPickingStartIndex = null },
                onDateSelected = { picked ->
                    val curr = splitRows[idx]
                    val newEnd = maxOf(picked, curr.periodEnd)
                    splitRows[idx] = curr.copy(
                        periodStart = picked,
                        periodEnd = newEnd,
                        periodName = DairyDate.formatDateRange(picked, newEnd),
                        recurringCycleId = ""
                    )
                    splitPickingStartIndex = null
                }
            )
        }
    }

    splitPickingEndIndex?.let { idx ->
        if (idx in splitRows.indices) {
            DairyDatePickerDialog(
                initialDate = splitRows[idx].periodEnd,
                onDismiss = { splitPickingEndIndex = null },
                onDateSelected = { picked ->
                    val curr = splitRows[idx]
                    val newStart = minOf(curr.periodStart, picked)
                    splitRows[idx] = curr.copy(
                        periodStart = newStart,
                        periodEnd = picked,
                        periodName = DairyDate.formatDateRange(newStart, picked),
                        recurringCycleId = ""
                    )
                    splitPickingEndIndex = null
                }
            )
        }
    }
}
