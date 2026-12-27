package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.models.CustomPeriod
import com.example.models.MilkEntry
import com.example.models.PaymentRecord
import com.example.models.UserSettings
import com.example.ui.components.PaymentStatusBadge
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalExtendedColors
import com.example.utilities.AccountingEngine
import com.example.utilities.DairyDate
import com.example.utilities.LocalAppStrings
import com.example.utilities.MoneyMath
import com.example.utilities.PeriodSummary

/**
 * Detailed drill-down view for any Custom or 10-Day settlement period.
 * Shows full Financial Summary, Milk Transactions (with edit/delete), and Allocated Payments (with edit/delete).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomPeriodDetailSheet(
    summary: PeriodSummary,
    paymentsById: Map<String, PaymentRecord>,
    onDismiss: () -> Unit,
    onAddPaymentForPeriod: (PeriodSummary) -> Unit,
    onEditMilkEntry: (MilkEntry) -> Unit,
    onDeleteMilkEntry: (MilkEntry) -> Unit,
    onEditPayment: (PaymentRecord) -> Unit,
    onDeletePayment: (PaymentRecord) -> Unit
) {
    val strings = LocalAppStrings.current
    val ext = LocalExtendedColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var deleteMilkCandidate by remember { mutableStateOf<MilkEntry?>(null) }
    var deletePaymentCandidate by remember { mutableStateOf<PaymentRecord?>(null) }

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
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = summary.periodName,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${summary.periodStart.toDisplayString()} – ${summary.periodEnd.toDisplayString()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = strings.cancel)
                }
            }

            // Financial Summary Box
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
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
                        Text(
                            text = "Financial Summary",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        PaymentStatusBadge(status = summary.status)
                    }
                    HorizontalDivider(color = ext.subtleBorder)
                    DetailSummaryLine(strings.totalMilkSupplied, MoneyMath.formatLitres(summary.totalMilkMl))
                    DetailSummaryLine(strings.totalEarnedPeriod, MoneyMath.formatRupees(summary.totalEarningsPaise))
                    DetailSummaryLine(
                        strings.paidForThisPeriod,
                        MoneyMath.formatRupees(summary.paymentForPeriodPaise),
                        ext.paid
                    )
                    if (summary.advanceCreditPaise > 0L) {
                        DetailSummaryLine(
                            strings.advanceCredit,
                            MoneyMath.formatRupees(summary.advanceCreditPaise),
                            ext.advance
                        )
                    } else {
                        DetailSummaryLine(
                            strings.remainingBalance,
                            MoneyMath.formatRupees(summary.outstandingPaise),
                            if (summary.outstandingPaise > 0L) ext.pending else ext.paid
                        )
                    }
                    DetailSummaryLine(
                        strings.actualCashReceivedInPeriod,
                        MoneyMath.formatRupees(summary.actualCashReceivedInPeriodPaise),
                        MaterialTheme.colorScheme.primary
                    )
                }
            }

            Button(
                onClick = { onAddPaymentForPeriod(summary) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("detail_record_payment_button")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("${strings.addPayment} (${summary.label})")
            }

            // Milk Transactions Section
            Text(
                text = "${strings.milkTransactionsTitle} (${summary.entriesInPeriod.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            if (summary.entriesInPeriod.isEmpty()) {
                Text(
                    text = "No milk deliveries recorded between ${summary.periodStart.toDisplayString()} and ${summary.periodEnd.toDisplayString()}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                summary.entriesInPeriod.forEach { entry ->
                    val d = DairyDate.parseIso(entry.date)?.toDisplayString() ?: entry.date
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, ext.subtleBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(d, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${MoneyMath.formatLitres(entry.quantityMl)} × ${MoneyMath.formatRupees(entry.ratePaisePerLitre)}/L",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (entry.notes.isNotBlank()) {
                                    Text(
                                        entry.notes,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = MoneyMath.formatRupees(entry.amountPaise),
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                IconButton(
                                    onClick = { onEditMilkEntry(entry) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "Edit milk entry", modifier = Modifier.size(17.dp))
                                }
                                IconButton(
                                    onClick = { deleteMilkCandidate = entry },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete milk entry",
                                        tint = ext.pending,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Allocated Payments Section
            Text(
                text = "${strings.allocatedPaymentsTitle} (${summary.allocationsForPeriod.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 4.dp)
            )

            if (summary.allocationsForPeriod.isEmpty()) {
                Text(
                    text = "No payments allocated to this settlement period yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                summary.allocationsForPeriod.forEach { alloc ->
                    val pay = paymentsById[alloc.paymentId]
                    val payDate = pay?.let { DairyDate.parseIso(it.paymentDate)?.toDisplayString() } ?: ""
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ext.paidContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, ext.paid.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Received on $payDate",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (pay != null && pay.note.isNotBlank()) {
                                    Text(
                                        text = pay.note,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = MoneyMath.formatRupees(alloc.allocatedAmountPaise),
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = ext.paid
                                )
                                if (pay != null) {
                                    IconButton(
                                        onClick = { onEditPayment(pay) },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(Icons.Rounded.Edit, contentDescription = "Edit payment", modifier = Modifier.size(17.dp))
                                    }
                                    IconButton(
                                        onClick = { deletePaymentCandidate = pay },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete payment",
                                            tint = ext.pending,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    deleteMilkCandidate?.let { entry ->
        AlertDialog(
            onDismissRequest = { deleteMilkCandidate = null },
            title = { Text(strings.confirmDeleteTitle) },
            text = { Text(strings.confirmDeleteMilkMsg) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteMilkEntry(entry)
                        deleteMilkCandidate = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = ext.pending)
                ) { Text(strings.delete) }
            },
            dismissButton = {
                TextButton(onClick = { deleteMilkCandidate = null }) { Text(strings.cancel) }
            }
        )
    }

    deletePaymentCandidate?.let { payment ->
        AlertDialog(
            onDismissRequest = { deletePaymentCandidate = null },
            title = { Text(strings.confirmDeleteTitle) },
            text = { Text(strings.confirmDeletePaymentMsg) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeletePayment(payment)
                        deletePaymentCandidate = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = ext.pending)
                ) { Text(strings.delete) }
            },
            dismissButton = {
                TextButton(onClick = { deletePaymentCandidate = null }) { Text(strings.cancel) }
            }
        )
    }
}

@Composable
private fun DetailSummaryLine(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            style = MaterialTheme.typography.titleSmall.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold
            ),
            color = valueColor
        )
    }
}

/**
 * Dialog to save a custom date range as a named settlement period, with automatic overlap detection.
 */
@Composable
fun SaveCustomPeriodDialog(
    startDate: DairyDate,
    endDate: DairyDate,
    existingPeriods: List<CustomPeriod>,
    initialName: String = "",
    onDismiss: () -> Unit,
    onSave: (name: String) -> Unit
) {
    val strings = LocalAppStrings.current
    val ext = LocalExtendedColors.current
    var nameText by remember {
        mutableStateOf(
            initialName.ifBlank {
                "Payment (${DairyDate.formatDateRange(startDate, endDate)})"
            }
        )
    }
    var acknowledgedOverlap by remember { mutableStateOf(false) }

    val overlapping = remember(startDate, endDate, existingPeriods) {
        AccountingEngine.findOverlappingPeriods(
            startIso = startDate.toIsoString(),
            endIso = endDate.toIsoString(),
            existingPeriods = existingPeriods
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.saveCustomPeriod) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "${startDate.toFullDisplayString()} to ${endDate.toFullDisplayString()}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                OutlinedTextField(
                    value = nameText,
                    onValueChange = { if (it.length <= 80) nameText = it },
                    label = { Text(strings.periodNameLabel) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_period_name_input")
                )

                if (overlapping.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ext.partialContainer,
                        border = BorderStroke(1.dp, ext.partial.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = ext.partial,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = strings.overlapWarningTitle,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = ext.partial
                                )
                            }
                            Text(
                                text = "This date range overlaps with: ${overlapping.joinToString(", ") { "${it.periodName} (${it.periodStart} to ${it.periodEnd})" }}. Overlapping settlement periods can cause confusion when tracking bills.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            TextButton(
                                onClick = { acknowledgedOverlap = !acknowledgedOverlap }
                            ) {
                                Text(
                                    if (acknowledgedOverlap) "Overlap acknowledged — ready to save" else "I understand, allow overlapping period",
                                    color = ext.partial
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(nameText.trim()) },
                enabled = nameText.trim().isNotEmpty() && (overlapping.isEmpty() || acknowledgedOverlap),
                modifier = Modifier.testTag("confirm_save_custom_period_button")
            ) {
                Text(if (overlapping.isNotEmpty()) "Save Anyway" else "Save Period")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}

/**
 * Dialog for configuring recurring payment cycle boundaries (default 10-day: 1–10, 11–20, 21–end).
 */
@Composable
fun CycleBoundaryConfigDialog(
    currentCutOffs: List<Int>,
    onDismiss: () -> Unit,
    onSave: (cutOffEndDays: List<Int>, cycleId: String, cycleName: String) -> Unit
) {
    val strings = LocalAppStrings.current
    val ext = LocalExtendedColors.current

    var cutOffInput by remember(currentCutOffs) {
        mutableStateOf(currentCutOffs.joinToString(", "))
    }
    var selectedPresetId by remember(currentCutOffs) {
        mutableStateOf(
            when (currentCutOffs) {
                listOf(10, 20) -> UserSettings.DEFAULT_TEN_DAY_CYCLE_ID
                listOf(7, 14, 21) -> "preset_4_slot_7day"
                listOf(15) -> "preset_bimonthly_15"
                else -> "custom_boundaries"
            }
        )
    }

    val parsedDays = remember(cutOffInput) {
        cutOffInput.split(",")
            .mapNotNull { it.trim().toIntOrNull() }
    }
    val validationError = remember(parsedDays) {
        AccountingEngine.validateCycleBoundaries(parsedDays)
    }
    val previewSlots = remember(parsedDays, validationError) {
        if (validationError == null) {
            DairyDate.generateCyclePeriodsForMonth(2026, 12, parsedDays, selectedPresetId)
        } else {
            emptyList()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.configureCycleTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Choose a recurring cycle preset or enter cut-off end days. Last period automatically ends on the last day of each month (28/29/30/31). Old payment history is never altered.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = selectedPresetId == UserSettings.DEFAULT_TEN_DAY_CYCLE_ID,
                        onClick = {
                            selectedPresetId = UserSettings.DEFAULT_TEN_DAY_CYCLE_ID
                            cutOffInput = "10, 20"
                        },
                        label = { Text("10-Day Cycle (1–10, 11–20, 21–End)") },
                        modifier = Modifier.testTag("cycle_preset_10day")
                    )
                    FilterChip(
                        selected = selectedPresetId == "preset_4_slot_7day",
                        onClick = {
                            selectedPresetId = "preset_4_slot_7day"
                            cutOffInput = "7, 14, 21"
                        },
                        label = { Text("4-Slot (1–7, 8–14, 15–21, 22–End)") },
                        modifier = Modifier.testTag("cycle_preset_7day")
                    )
                    FilterChip(
                        selected = selectedPresetId == "preset_bimonthly_15",
                        onClick = {
                            selectedPresetId = "preset_bimonthly_15"
                            cutOffInput = "15"
                        },
                        label = { Text("Bi-Monthly (1–15, 16–End)") },
                        modifier = Modifier.testTag("cycle_preset_15day")
                    )
                }

                OutlinedTextField(
                    value = cutOffInput,
                    onValueChange = {
                        cutOffInput = it
                        selectedPresetId = "custom_boundaries"
                    },
                    label = { Text("Cut-off End Days (comma-separated)") },
                    placeholder = { Text("10, 20") },
                    singleLine = true,
                    isError = validationError != null,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                if (validationError != null) {
                    Text(
                        text = validationError,
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.pending
                    )
                } else if (previewSlots.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Preview (December):",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            previewSlots.forEach { slot ->
                                Text(
                                    text = "• ${slot.name}: ${slot.start.day}–${slot.end.day}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val label = when (selectedPresetId) {
                        UserSettings.DEFAULT_TEN_DAY_CYCLE_ID -> "10-Day Payment Cycle"
                        "preset_4_slot_7day" -> "7-Day Monthly Cycle"
                        "preset_bimonthly_15" -> "Bi-Monthly Cycle"
                        else -> "Custom Cycle (${parsedDays.joinToString("/")})"
                    }
                    onSave(parsedDays, selectedPresetId, label)
                },
                enabled = validationError == null,
                modifier = Modifier.testTag("save_cycle_config_button")
            ) {
                Text("Save Cycle")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}
