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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.components.DairyDatePickerDialog
import com.example.ui.components.FinancialBarOrTrendChart
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalExtendedColors
import com.example.utilities.AccountingEngine
import com.example.utilities.DairyDate
import com.example.utilities.ExportManager
import com.example.utilities.LocalAppStrings
import com.example.utilities.MoneyMath
import com.example.viewmodels.DairyUiState

@Composable
fun ReportsScreen(
    uiState: DairyUiState,
    onGenerateReport: (start: DairyDate, end: DairyDate) -> Unit,
    onExportPdf: (start: DairyDate, end: DairyDate, onReady: (java.io.File) -> Unit) -> Unit,
    onExportMilkCsv: (start: DairyDate, end: DairyDate, onReady: (java.io.File) -> Unit) -> Unit,
    onExportPaymentsCsv: (start: DairyDate, end: DairyDate, onReady: (java.io.File) -> Unit) -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {

    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val ext = LocalExtendedColors.current
    val today = remember { DairyDate.today() }

    var startDate by remember { mutableStateOf(today.startOfMonth()) }
    var endDate by remember { mutableStateOf(today.endOfMonth()) }
    var pickingStart by remember { mutableStateOf(false) }
    var pickingEnd by remember { mutableStateOf(false) }
    var exportStatus by remember { mutableStateOf<String?>(null) }

    val cutOffs = remember(uiState.settings.customCycleEndDays) {
        uiState.settings.resolvedCycleEndDays()
    }
    val cycleId = uiState.settings.activeRecurringCycleId
    val currSlot = remember(today, cutOffs, cycleId) {
        DairyDate.cycleSlotContaining(today, cutOffs, cycleId)
    }
    val prevSlot = remember(currSlot, cutOffs, cycleId) {
        DairyDate.previousCycleSlot(currSlot, cutOffs, cycleId)
    }
    val prevMonth = remember(today) { today.startOfMonth().plusMonths(-1) }
    val hasInvalidRange = startDate > endDate

    // Fetch exact date range on demand in background (Room + targeted Firestore query)
    LaunchedEffect(startDate, endDate, uiState.settings.weekStartingDay) {
        if (!hasInvalidRange) {
            onGenerateReport(startDate, endDate)
        }
    }

    val reportState = uiState.reportState
    val analytics = reportState.analytics ?: remember(startDate, endDate) {
        val s = minOf(startDate, endDate)
        val e = maxOf(startDate, endDate)
        AccountingEngine.buildReportAnalytics(
            startDate = s,
            endDate = e,
            weekStartDay = uiState.settings.resolvedWeekStart(),
            milkEntries = emptyList(),
            payments = emptyList(),
            allocations = emptyList()
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("reports_screen_list"),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 12.dp,
            bottom = contentPadding.calculateBottomPadding() + 96.dp,
            start = 16.dp,
            end = 16.dp
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = strings.reportsTitle,
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        // Quick 10-Day, Monthly & Saved Custom Period Presets
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = startDate == currSlot.start && endDate == currSlot.end,
                        onClick = {
                            startDate = currSlot.start
                            endDate = currSlot.end
                        },
                        label = { Text(strings.presetCurrentTenDay) },
                        modifier = Modifier.testTag("report_preset_current_10d")
                    )
                }
                item {
                    FilterChip(
                        selected = startDate == prevSlot.start && endDate == prevSlot.end,
                        onClick = {
                            startDate = prevSlot.start
                            endDate = prevSlot.end
                        },
                        label = { Text(strings.presetPreviousTenDay) },
                        modifier = Modifier.testTag("report_preset_prev_10d")
                    )
                }
                item {
                    FilterChip(
                        selected = startDate == today.startOfMonth() && endDate == today.endOfMonth(),
                        onClick = {
                            startDate = today.startOfMonth()
                            endDate = today.endOfMonth()
                        },
                        label = { Text(strings.presetThisMonth) }
                    )
                }
                item {
                    FilterChip(
                        selected = startDate == prevMonth.startOfMonth() && endDate == prevMonth.endOfMonth(),
                        onClick = {
                            startDate = prevMonth.startOfMonth()
                            endDate = prevMonth.endOfMonth()
                        },
                        label = { Text(strings.presetPreviousMonth) }
                    )
                }
                items(uiState.customPeriods, key = { it.periodId }) { saved ->
                    val s = DairyDate.parseIso(saved.periodStart)
                    val e = DairyDate.parseIso(saved.periodEnd)
                    if (s != null && e != null) {
                        FilterChip(
                            selected = startDate == s && endDate == e,
                            onClick = {
                                startDate = s
                                endDate = e
                            },
                            label = { Text(saved.periodName) }
                        )
                    }
                }
            }
        }

        // Custom Date Range Selector
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        onClick = { pickingStart = true },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, ext.subtleBorder),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("report_start_date_picker")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.CalendarMonth, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Column {
                                Text(strings.startDateLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(startDate.toDisplayString(), style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                    Surface(
                        onClick = { pickingEnd = true },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, ext.subtleBorder),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("report_end_date_picker")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.CalendarMonth, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Column {
                                Text(strings.endDateLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(endDate.toDisplayString(), style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                }
                if (hasInvalidRange) {
                    Text(
                        text = "Start date cannot be later than end date. Please adjust the range before exporting.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.pending
                    )
                }
                if (reportState.isLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }

        // Key Financial Summary Matrix
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.subtleBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ReportMetricRow(strings.totalMilkSupplied, MoneyMath.formatLitres(analytics.totalMilkMl))
                    ReportMetricRow("Total Earnings", MoneyMath.formatRupees(analytics.totalEarningsPaise))
                    ReportMetricRow(
                        label = strings.paidForThisPeriod,
                        value = MoneyMath.formatRupees(analytics.totalAllocatedForRangePaise),
                        highlightColor = ext.paid
                    )
                    ReportMetricRow(
                        label = strings.actualCashReceivedInPeriod,
                        value = MoneyMath.formatRupees(analytics.totalPaymentsReceivedPaise),
                        highlightColor = MaterialTheme.colorScheme.primary
                    )
                    if (analytics.totalAdvanceCreditPaise > 0L) {
                        ReportMetricRow(
                            label = strings.advanceCredit,
                            value = MoneyMath.formatRupees(analytics.totalAdvanceCreditPaise),
                            highlightColor = ext.advance
                        )
                    } else {
                        ReportMetricRow(
                            label = "Pending Payment",
                            value = MoneyMath.formatRupees(analytics.totalOutstandingPaise),
                            highlightColor = if (analytics.totalOutstandingPaise > 0L) ext.pending else ext.paid
                        )
                    }
                    HorizontalDivider(color = ext.subtleBorder)
                    ReportMetricRow("Average Litres / Day (${analytics.activeDeliveryDays} days)", MoneyMath.formatLitres(analytics.averageMlPerDay))
                    ReportMetricRow("Weighted Avg Rate / L", "${MoneyMath.formatRupees(analytics.weightedAverageRatePaise)}/L")

                    analytics.highestEarningDay?.let { bestEarn ->
                        val d = DairyDate.formatIsoDisplay(bestEarn.date)
                        ReportMetricRow(
                            "Highest Earning Day ($d)",
                            MoneyMath.formatRupees(bestEarn.totalEarningsPaise)
                        )
                    }
                    analytics.highestMilkDay?.let { bestQty ->
                        val d = DairyDate.formatIsoDisplay(bestQty.date)
                        ReportMetricRow(
                            "Highest Milk Day ($d)",
                            MoneyMath.formatLitres(bestQty.totalMilkMl)
                        )
                    }
                }
            }
        }

        // Export Actions (PDF Statement, Milk CSV, Payments CSV)
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.subtleBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Export & Share Statement", style = MaterialTheme.typography.titleMedium)
                    Button(
                        onClick = {
                            exportStatus = "Preparing PDF statement…"
                            onExportPdf(startDate, endDate) { pdf ->
                                ExportManager.shareFile(context, pdf, "application/pdf", "Share DoodhDiary PDF Statement")
                                exportStatus = "PDF statement generated: ${pdf.name}"
                            }
                        },
                        enabled = !hasInvalidRange && !reportState.isExporting,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("export_pdf_button")
                    ) {
                        if (reportState.isExporting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.exportPdf)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                exportStatus = "Preparing Milk CSV…"
                                onExportMilkCsv(startDate, endDate) { csv ->
                                    ExportManager.shareFile(context, csv, "text/csv", "Share Milk Records CSV")
                                    exportStatus = "Milk CSV exported: ${csv.name}"
                                }
                            },
                            enabled = !hasInvalidRange && !reportState.isExporting,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("export_milk_csv_button")
                        ) {
                            Icon(Icons.Rounded.TableChart, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Milk CSV")
                        }
                        OutlinedButton(
                            onClick = {
                                exportStatus = "Preparing Payments CSV…"
                                onExportPaymentsCsv(startDate, endDate) { csv ->
                                    ExportManager.shareFile(context, csv, "text/csv", "Share Payments CSV")
                                    exportStatus = "Payments CSV exported: ${csv.name}"
                                }
                            },
                            enabled = !hasInvalidRange && !reportState.isExporting,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("export_payments_csv_button")
                        ) {
                            Icon(Icons.Rounded.TableChart, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Pay CSV")
                        }
                    }

                    exportStatus?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // Weekly Earnings Trend Chart
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.subtleBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Weekly Earnings Trend", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(10.dp))
                    FinancialBarOrTrendChart(
                        points = analytics.weeklyTrend,
                        showEarnings = true,
                        asLineTrend = false,
                        accentColor = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Monthly Earnings Trend Chart
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.subtleBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(strings.monthlyEarningsTrend, style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(10.dp))
                    FinancialBarOrTrendChart(
                        points = analytics.monthlyTrend,
                        showEarnings = true,
                        asLineTrend = true,
                        accentColor = ext.gold
                    )
                }
            }
        }
    }

    if (pickingStart) {
        DairyDatePickerDialog(
            initialDate = startDate,
            onDismiss = { pickingStart = false },
            onDateSelected = {
                startDate = it
                pickingStart = false
            }
        )
    }
    if (pickingEnd) {
        DairyDatePickerDialog(
            initialDate = endDate,
            onDismiss = { pickingEnd = false },
            onDateSelected = {
                endDate = it
                pickingEnd = false
            }
        )
    }
}

@Composable
private fun ReportMetricRow(
    label: String,
    value: String,
    highlightColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold
            ),
            color = highlightColor
        )
    }
}
