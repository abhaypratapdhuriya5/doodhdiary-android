package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.models.PaymentRecord
import com.example.models.PaymentStatus
import com.example.ui.components.PaymentStatusBadge
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalExtendedColors
import com.example.utilities.AppStrings
import com.example.utilities.DairyDate
import com.example.utilities.LocalAppStrings
import com.example.utilities.MoneyMath
import com.example.utilities.PeriodSummary
import com.example.viewmodels.CustomRangePreset
import com.example.viewmodels.DairyUiState

/**
 * Modular LazyColumn items rendering the complete Custom Date-to-Date & 10-Day Payment experience:
 * 1. Quick presets (Current 10-Day, Previous 10-Day, This Month, Previous Month, Custom Dates)
 * 2. Automatic 10-Day / Configurable Cycle cards with month navigation & boundary settings
 * 3. Start Date / End Date selector with inclusive validation & [ VIEW PAYMENT SUMMARY ] button
 * 4. 6-Card Financial Summary Dashboard (Milk, Earnings, Paid, Pending/Advance, Cash Received, Transactions)
 * 5. Period-Wise Payment History (tappable to open CustomPeriodDetailSheet)
 */
fun LazyListScope.customPaymentContent(
    uiState: DairyUiState,
    strings: AppStrings,
    draftStartDate: DairyDate,
    draftEndDate: DairyDate,
    dateRangeError: String?,
    paymentMap: Map<String, PaymentRecord>,
    onApplyPreset: (CustomRangePreset) -> Unit,
    onFocusCustomDatePicker: () -> Unit,
    onShiftCycleMonth: (Int) -> Unit,
    onOpenCycleConfig: () -> Unit,
    onSelectCycleSlot: (PeriodSummary) -> Unit,
    onPickStartDate: () -> Unit,
    onPickEndDate: () -> Unit,
    onViewSummaryClicked: () -> Unit,
    onOpenSavePeriodDialog: () -> Unit,
    onInspectPeriod: (PeriodSummary) -> Unit,
    onDeleteSavedPeriod: (String) -> Unit
) {
    // 1. Quick Date-Range Presets
    item(key = "custom_quick_presets") {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item(key = "preset_current_ten_day") {
                PresetChip(
                    label = strings.presetCurrentTenDay,
                    onClick = { onApplyPreset(CustomRangePreset.CURRENT_TEN_DAY) },
                    tag = "preset_current_ten_day"
                )
            }
            item(key = "preset_previous_ten_day") {
                PresetChip(
                    label = strings.presetPreviousTenDay,
                    onClick = { onApplyPreset(CustomRangePreset.PREVIOUS_TEN_DAY) },
                    tag = "preset_previous_ten_day"
                )
            }
            item(key = "preset_this_month") {
                PresetChip(
                    label = strings.presetThisMonth,
                    onClick = { onApplyPreset(CustomRangePreset.THIS_MONTH) },
                    tag = "preset_this_month"
                )
            }
            item(key = "preset_previous_month") {
                PresetChip(
                    label = strings.presetPreviousMonth,
                    onClick = { onApplyPreset(CustomRangePreset.PREVIOUS_MONTH) },
                    tag = "preset_previous_month"
                )
            }
            item(key = "preset_custom_dates") {
                PresetChip(
                    label = strings.presetCustomDates,
                    onClick = onFocusCustomDatePicker,
                    tag = "preset_custom_dates"
                )
            }
        }
    }

    // 2. Automatic 10-Day / Configurable Payment Cycle Strip
    item(key = "custom_ten_day_cycle_card") {
        TenDayCycleCard(
            uiState = uiState,
            onPrevMonth = { onShiftCycleMonth(-1) },
            onNextMonth = { onShiftCycleMonth(1) },
            onOpenCycleConfig = onOpenCycleConfig,
            onSelectSlot = onSelectCycleSlot
        )
    }

    // 3. Any Date-to-Date Picker + [ VIEW PAYMENT SUMMARY ] + Save Settlement Period
    item(key = "custom_date_range_picker_card") {
        CustomDateRangeSelectorCard(
            draftStart = draftStartDate,
            draftEnd = draftEndDate,
            dateRangeError = dateRangeError,
            isTemporaryRange = uiState.isTemporaryCustomRange,
            onPickStart = onPickStartDate,
            onPickEnd = onPickEndDate,
            onViewSummary = onViewSummaryClicked,
            onSavePeriod = onOpenSavePeriodDialog
        )
    }

    // 4. 6-Card Financial Summary Dashboard
    item(key = "custom_6_card_dashboard") {
        CustomSummaryDashboard(
            summary = uiState.selectedPeriodSummary,
            paymentMap = paymentMap,
            onInspectDetails = { onInspectPeriod(uiState.selectedPeriodSummary) }
        )
    }

    // 5. Period-Wise Payment History Header
    item(key = "custom_period_history_header") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${strings.periodWiseHistory} (${uiState.customPeriodHistory.size})",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
    }

    if (uiState.customPeriodHistory.isEmpty()) {
        item(key = "custom_period_history_empty") {
            val ext = LocalExtendedColors.current
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.subtleBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Select a 10-day cycle period or save a custom date range to track period-wise hisab.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(18.dp)
                )
            }
        }
    } else {
        items(uiState.customPeriodHistory, key = { "hist_${it.periodKey}" }) { period ->
            val isSelected = period.periodKey == uiState.selectedPeriodSummary.periodKey
            PeriodHistorySummaryCard(
                period = period,
                isSelected = isSelected,
                paymentMap = paymentMap,
                onClick = { onInspectPeriod(period) },
                onDeleteSaved = period.savedPeriodId?.let { id -> { onDeleteSavedPeriod(id) } }
            )
        }
    }
}

@Composable
private fun PresetChip(
    label: String,
    onClick: () -> Unit,
    tag: String
) {
    FilterChip(
        selected = false,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surface,
            labelColor = MaterialTheme.colorScheme.onSurface
        ),
        modifier = Modifier.testTag(tag)
    )
}

@Composable
private fun TenDayCycleCard(
    uiState: DairyUiState,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onOpenCycleConfig: () -> Unit,
    onSelectSlot: (PeriodSummary) -> Unit
) {
    val ext = LocalExtendedColors.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.subtleBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ten_day_cycle_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = uiState.settings.customCycleName.ifBlank { "10-Day Payment Cycle" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Tap any period for instant hisab",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onOpenCycleConfig,
                    modifier = Modifier.testTag("configure_cycle_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = "Configure cycle boundaries",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Month Navigator for Cycle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onPrevMonth,
                    modifier = Modifier.testTag("cycle_prev_month_button")
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = "Previous month",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                Text(
                    text = uiState.customCycleMonth.toMonthYearString(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                IconButton(
                    onClick = onNextMonth,
                    modifier = Modifier.testTag("cycle_next_month_button")
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "Next month",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Cycle Period Cards (3 cards for default 10-day cycle, or N cards for custom boundaries)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                uiState.cycleMonthSummaries.forEachIndexed { idx, slot ->
                    val isSelected = slot.periodKey == uiState.selectedPeriodSummary.periodKey
                    Surface(
                        onClick = { onSelectSlot(slot) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                        },
                        border = BorderStroke(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else ext.subtleBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("cycle_slot_card_${idx + 1}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${slot.periodName} • ${slot.label}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${MoneyMath.formatLitres(slot.totalMilkMl)} • Earned ${MoneyMath.formatRupees(slot.totalEarningsPaise)}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                PaymentStatusBadge(status = slot.status)
                                if (slot.outstandingPaise > 0L) {
                                    Text(
                                        text = "Due ${MoneyMath.formatRupees(slot.outstandingPaise)}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = ext.pending
                                    )
                                } else if (slot.advanceCreditPaise > 0L) {
                                    Text(
                                        text = "Adv ${MoneyMath.formatRupees(slot.advanceCreditPaise)}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = ext.advance
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomDateRangeSelectorCard(
    draftStart: DairyDate,
    draftEnd: DairyDate,
    dateRangeError: String?,
    isTemporaryRange: Boolean,
    onPickStart: () -> Unit,
    onPickEnd: () -> Unit,
    onViewSummary: () -> Unit,
    onSavePeriod: () -> Unit
) {
    val strings = LocalAppStrings.current
    val ext = LocalExtendedColors.current

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.subtleBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("custom_date_range_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Custom Date-to-Date Range",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DatePickerTile(
                    label = strings.startDateLabel,
                    date = draftStart,
                    onClick = onPickStart,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("custom_start_date_picker")
                )
                DatePickerTile(
                    label = strings.endDateLabel,
                    date = draftEnd,
                    onClick = onPickEnd,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("custom_end_date_picker")
                )
            }

            if (dateRangeError != null) {
                Text(
                    text = dateRangeError,
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.pending
                )
            }

            Button(
                onClick = onViewSummary,
                enabled = draftStart <= draftEnd,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("view_payment_summary_button")
            ) {
                Icon(Icons.Rounded.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(strings.viewPaymentSummary.uppercase(), fontWeight = FontWeight.Bold)
            }

            OutlinedButton(
                onClick = onSavePeriod,
                enabled = draftStart <= draftEnd,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .testTag("save_custom_period_button")
            ) {
                Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(strings.saveCustomPeriod)
            }

            if (isTemporaryRange) {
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
                        text = strings.temporaryFilterNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun DatePickerTile(
    label: String,
    date: DairyDate,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, ext.subtleBorder),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.CalendarMonth,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Column {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = date.toDisplayString(),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun CustomSummaryDashboard(
    summary: PeriodSummary,
    paymentMap: Map<String, PaymentRecord>,
    onInspectDetails: () -> Unit
) {
    val strings = LocalAppStrings.current
    val ext = LocalExtendedColors.current
    val progress = when {
        summary.totalEarningsPaise > 0L ->
            (summary.paymentForPeriodPaise.toFloat() / summary.totalEarningsPaise.toFloat()).coerceIn(0f, 1f)
        summary.paymentForPeriodPaise > 0L -> 1f
        else -> 0f
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.subtleBorder),
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("custom_summary_dashboard_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = summary.periodName,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${summary.periodStart.toFullDisplayString()} – ${summary.periodEnd.toFullDisplayString()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                PaymentStatusBadge(status = summary.status)
            }

            if (summary.status != PaymentStatus.NO_MILK_RECORDS) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = when (summary.status) {
                        PaymentStatus.ADVANCE_CREDIT -> ext.advance
                        PaymentStatus.FULLY_PAID -> ext.paid
                        PaymentStatus.PARTIALLY_PAID -> ext.partial
                        else -> ext.pending
                    },
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }

            // 6-Card Financial Grid (3 rows × 2 cards)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DashboardStatTile(
                    title = strings.totalMilkSupplied,
                    value = MoneyMath.formatLitres(summary.totalMilkMl),
                    valueColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                DashboardStatTile(
                    title = strings.totalEarnedPeriod,
                    value = MoneyMath.formatRupees(summary.totalEarningsPaise),
                    valueColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DashboardStatTile(
                    title = strings.paidForThisPeriod,
                    value = MoneyMath.formatRupees(summary.paymentForPeriodPaise),
                    valueColor = ext.paid,
                    modifier = Modifier.weight(1f)
                )
                if (summary.advanceCreditPaise > 0L) {
                    DashboardStatTile(
                        title = strings.advanceCredit,
                        value = MoneyMath.formatRupees(summary.advanceCreditPaise),
                        valueColor = ext.advance,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    DashboardStatTile(
                        title = strings.remainingBalance,
                        value = MoneyMath.formatRupees(summary.outstandingPaise),
                        valueColor = if (summary.outstandingPaise > 0L) ext.pending else ext.paid,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DashboardStatTile(
                    title = strings.actualCashReceivedInPeriod,
                    value = MoneyMath.formatRupees(summary.actualCashReceivedInPeriodPaise),
                    valueColor = MaterialTheme.colorScheme.primary,
                    subtitle = "${summary.cashPaymentsInPeriod.size} receipt(s) in range",
                    modifier = Modifier.weight(1f)
                )
                DashboardStatTile(
                    title = strings.totalTransactions,
                    value = "${summary.entriesInPeriod.size}",
                    valueColor = MaterialTheme.colorScheme.onSurface,
                    subtitle = "milk entries",
                    modifier = Modifier.weight(1f)
                )
            }

            if (summary.allocationsForPeriod.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ext.paidContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = strings.allocatedPaymentsTitle,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = ext.paid
                        )
                        summary.allocationsForPeriod.forEach { alloc ->
                            val payDate = paymentMap[alloc.paymentId]
                                ?.let { DairyDate.formatIsoDisplay(it.paymentDate) }
                                ?: ""
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Received $payDate", style = MaterialTheme.typography.bodySmall)
                                Text(
                                    MoneyMath.formatRupees(alloc.allocatedAmountPaise),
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

            OutlinedButton(
                onClick = onInspectDetails,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("inspect_custom_period_details_button")
            ) {
                Icon(Icons.AutoMirrored.Rounded.ReceiptLong, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("View Milk & Payment Details")
            }
        }
    }
}

@Composable
private fun DashboardStatTile(
    title: String,
    value: String,
    valueColor: Color,
    subtitle: String? = null,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, ext.subtleBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun PeriodHistorySummaryCard(
    period: PeriodSummary,
    isSelected: Boolean,
    paymentMap: Map<String, PaymentRecord>,
    onClick: () -> Unit,
    onDeleteSaved: (() -> Unit)?
) {
    val ext = LocalExtendedColors.current
    val paymentDatesText = period.allocationsForPeriod
        .mapNotNull { paymentMap[it.paymentId]?.paymentDate }
        .distinct()
        .map { DairyDate.formatIsoShortDayMonth(it) }
        .joinToString(", ")

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else ext.subtleBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("period_history_card_${period.periodStart.toIsoString()}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = period.periodName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${period.periodStart.toDisplayString()} – ${period.periodEnd.toDisplayString()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PaymentStatusBadge(status = period.status)
                    if (onDeleteSaved != null) {
                        IconButton(
                            onClick = onDeleteSaved,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Remove saved period",
                                tint = ext.pending,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = ext.subtleBorder)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Milk", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        MoneyMath.formatLitres(period.totalMilkMl),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.SemiBold)
                    )
                }
                Column {
                    Text("Earned", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        MoneyMath.formatRupees(period.totalEarningsPaise),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.SemiBold)
                    )
                }
                Column {
                    Text("Paid", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        MoneyMath.formatRupees(period.paymentForPeriodPaise),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Bold),
                        color = ext.paid
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        if (period.advanceCreditPaise > 0L) "Advance" else "Pending",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        MoneyMath.formatRupees(
                            if (period.advanceCreditPaise > 0L) period.advanceCreditPaise else period.outstandingPaise
                        ),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Bold),
                        color = when {
                            period.advanceCreditPaise > 0L -> ext.advance
                            period.outstandingPaise > 0L -> ext.pending
                            else -> ext.paid
                        }
                    )
                }
            }

            if (paymentDatesText.isNotBlank()) {
                Text(
                    text = "Paid on: $paymentDatesText",
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.paid
                )
            }
        }
    }
}
