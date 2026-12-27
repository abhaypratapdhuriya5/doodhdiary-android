package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.models.CustomPeriod
import com.example.models.PeriodType
import com.example.ui.components.PeriodSegmentedToggle
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalExtendedColors
import com.example.utilities.DairyDate
import com.example.utilities.LocalAppStrings
import com.example.utilities.MoneyMath
import com.example.utilities.PeriodSummary

internal data class MultiSplitRow(
    val periodType: PeriodType,
    val periodStart: DairyDate,
    val periodEnd: DairyDate,
    val periodName: String = "",
    val recurringCycleId: String = "",
    val amountText: String = ""
)

@Composable
internal fun CustomSinglePeriodSelector(
    startDate: DairyDate,
    endDate: DairyDate,
    cycleMonthSummaries: List<PeriodSummary>,
    savedCustomPeriods: List<CustomPeriod>,
    dateRangeError: String?,
    onSelectPresetPeriod: (start: DairyDate, end: DairyDate, name: String, cycleId: String) -> Unit,
    onPickStartDate: () -> Unit,
    onPickEndDate: () -> Unit
) {
    val strings = LocalAppStrings.current
    val ext = LocalExtendedColors.current
    val activeKey = DairyDate.buildCustomPeriodKey(startDate.toIsoString(), endDate.toIsoString())

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (cycleMonthSummaries.isNotEmpty() || savedCustomPeriods.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(cycleMonthSummaries, key = { "cycle_${it.periodKey}" }) { slot ->
                    FilterChip(
                        selected = slot.periodKey == activeKey,
                        onClick = {
                            onSelectPresetPeriod(
                                slot.periodStart,
                                slot.periodEnd,
                                slot.periodName,
                                slot.recurringCycleId
                            )
                        },
                        label = {
                            val pendingLabel = if (slot.outstandingPaise > 0L) {
                                " • ${MoneyMath.formatRupees(slot.outstandingPaise)}"
                            } else ""
                            Text("${slot.periodName}$pendingLabel", style = MaterialTheme.typography.labelSmall)
                        }
                    )
                }
                items(
                    savedCustomPeriods.filter { saved ->
                        cycleMonthSummaries.none { it.periodKey == saved.resolvedPeriodKey() }
                    },
                    key = { "saved_${it.periodId}" }
                ) { saved ->
                    val s = DairyDate.parseIso(saved.periodStart)
                    val e = DairyDate.parseIso(saved.periodEnd)
                    if (s != null && e != null) {
                        FilterChip(
                            selected = saved.resolvedPeriodKey() == activeKey,
                            onClick = {
                                onSelectPresetPeriod(s, e, saved.periodName, saved.recurringCycleId)
                            },
                            label = { Text(saved.periodName, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                onClick = onPickStartDate,
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, ext.subtleBorder),
                modifier = Modifier
                    .weight(1f)
                    .testTag("payment_custom_start_picker")
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Rounded.CalendarMonth,
                        contentDescription = "Select period start date",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Column {
                        Text(strings.startDateLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(startDate.toDisplayString(), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Surface(
                onClick = onPickEndDate,
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, ext.subtleBorder),
                modifier = Modifier
                    .weight(1f)
                    .testTag("payment_custom_end_picker")
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Rounded.CalendarMonth,
                        contentDescription = "Select period end date",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Column {
                        Text(strings.endDateLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(endDate.toDisplayString(), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        if (dateRangeError != null) {
            Text(
                text = dateRangeError,
                style = MaterialTheme.typography.bodySmall,
                color = ext.pending
            )
        }
    }
}

@Composable
internal fun MultiPeriodSplitSection(
    splitPeriodType: PeriodType,
    splitRows: List<MultiSplitRow>,
    parsedAmountPaise: Long,
    resolveRowSummary: (MultiSplitRow) -> PeriodSummary,
    onChangeSplitPeriodType: (PeriodType) -> Unit,
    onAutoFillOldestUnpaid: () -> Unit,
    onStepRowPeriod: (index: Int, delta: Int) -> Unit,
    onPickRowCustomStart: (index: Int) -> Unit,
    onPickRowCustomEnd: (index: Int) -> Unit,
    onUpdateRowAmount: (index: Int, text: String) -> Unit,
    onRemoveRow: (index: Int) -> Unit,
    onAddRow: () -> Unit
) {
    val strings = LocalAppStrings.current
    val ext = LocalExtendedColors.current
    val splitTotalPaise = splitRows.sumOf { MoneyMath.parseRupeesToPaise(it.amountText) ?: 0L }
    val unallocatedRemainder = (parsedAmountPaise - splitTotalPaise).coerceAtLeast(0L)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PeriodSegmentedToggle(
            selected = splitPeriodType,
            onSelect = onChangeSplitPeriodType
        )

        FilledTonalButton(
            onClick = onAutoFillOldestUnpaid,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("auto_fill_oldest_unpaid_button")
        ) {
            Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(strings.autoFillOldestUnpaid, fontWeight = FontWeight.SemiBold)
        }

        splitRows.forEachIndexed { idx, row ->
            val rowSummary = resolveRowSummary(row)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, ext.subtleBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("split_row_$idx")
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = row.periodName.ifBlank { rowSummary.label },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${row.periodType.name} • ${DairyDate.formatDateRange(rowSummary.periodStart, rowSummary.periodEnd)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { onStepRowPeriod(idx, -1) }) { Text("Prev") }
                            TextButton(onClick = { onStepRowPeriod(idx, 1) }) { Text("Next") }
                            if (splitRows.size > 1) {
                                IconButton(
                                    onClick = { onRemoveRow(idx) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove split")
                                }
                            }
                        }
                    }

                    if (row.periodType == PeriodType.CUSTOM) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                onClick = { onPickRowCustomStart(idx) },
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = "Start: ${row.periodStart.toShortDayMonth()}",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                )
                            }
                            Surface(
                                onClick = { onPickRowCustomEnd(idx) },
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = "End: ${row.periodEnd.toShortDayMonth()}",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = row.amountText,
                        onValueChange = { input ->
                            if (input.isEmpty() || input.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                                onUpdateRowAmount(idx, input)
                            }
                        },
                        label = {
                            Text("Allocated (Pending: ${MoneyMath.formatRupees(rowSummary.outstandingPaise)})")
                        },
                        prefix = { Text("₹") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onAddRow) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Text("Add Period")
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "Allocated: ${MoneyMath.formatRupees(splitTotalPaise)} / ${MoneyMath.formatRupees(parsedAmountPaise)}",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = if (splitTotalPaise > parsedAmountPaise) ext.pending else MaterialTheme.colorScheme.primary
                )
                if (unallocatedRemainder > 0L && splitTotalPaise > 0L) {
                    Text(
                        text = "${strings.unallocatedAdvance}: ${MoneyMath.formatRupees(unallocatedRemainder)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = ext.advance
                    )
                }
            }
        }
    }
}
