package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.models.MilkEntry
import com.example.models.PeriodType
import com.example.models.SyncConflict
import com.example.ui.components.BrandLogoMark
import com.example.ui.components.ConflictResolutionDialog
import com.example.ui.components.DairyDatePickerDialog
import com.example.ui.components.FinancialBarOrTrendChart
import com.example.ui.components.PaymentStatusBadge
import com.example.ui.components.PeriodNavigatorBar
import com.example.ui.components.PeriodSegmentedToggle
import com.example.ui.components.SyncStatusPill
import com.example.ui.theme.DeepForestGreen
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalExtendedColors
import com.example.utilities.DairyDate
import com.example.utilities.LocalAppStrings
import com.example.utilities.MoneyMath
import com.example.viewmodels.DairyUiState
import java.util.Calendar

@Composable
fun HomeScreen(
    uiState: DairyUiState,
    onSelectPeriodType: (PeriodType) -> Unit,
    onPreviousPeriod: () -> Unit,
    onNextPeriod: () -> Unit,
    onJumpToDate: (DairyDate) -> Unit,
    onSyncNow: () -> Unit,
    onOpenProfile: () -> Unit,
    onSeeAllRecords: () -> Unit,
    onOpenPayments: () -> Unit,
    onEditMilkEntry: (MilkEntry) -> Unit,
    onResolveConflictKeepCloud: (String) -> Unit,
    onResolveConflictApplyLocal: (SyncConflict) -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val strings = LocalAppStrings.current
    val ext = LocalExtendedColors.current
    var showDatePicker by remember { mutableStateOf(false) }
    var selectedChartTab by remember { mutableIntStateOf(0) }
    var activeConflict by remember { mutableStateOf<SyncConflict?>(null) }

    val greeting = remember(strings) {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        when {
            hour < 12 -> strings.goodMorning
            hour < 17 -> strings.goodAfternoon
            else -> strings.goodEvening
        }
    }
    val firstName = remember(uiState.userDisplayName) {
        uiState.userDisplayName.substringBefore(" ").ifBlank { "Dairy Partner" }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("home_screen_list"),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 12.dp,
            bottom = contentPadding.calculateBottomPadding() + 96.dp,
            start = 16.dp,
            end = 16.dp
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Executive Header: Logo, Date, Welcome, Sync Status, Google Profile
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    BrandLogoMark(size = 44.dp)
                    Column {
                        Text(
                            text = DairyDate.today().toDisplayString(),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "$greeting, $firstName",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SyncStatusPill(
                        status = uiState.syncStatus,
                        onClick = onSyncNow
                    )
                    Surface(
                        onClick = onOpenProfile,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        border = BorderStroke(1.5.dp, ext.gold.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("profile_avatar_button")
                    ) {
                        if (!uiState.userPhotoUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = uiState.userPhotoUrl,
                                contentDescription = "Google account profile",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = firstName.take(1).uppercase(),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }

        // Conflict Alert Banner (only shown if multi-device conflict occurred)
        if (uiState.conflicts.isNotEmpty()) {
            item {
                val firstConflict = uiState.conflicts.first()
                Surface(
                    onClick = { activeConflict = firstConflict },
                    shape = RoundedCornerShape(16.dp),
                    color = ext.partialContainer,
                    border = BorderStroke(1.dp, ext.partial.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = ext.partial
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.conflictBannerTitle,
                                style = MaterialTheme.typography.titleSmall,
                                color = ext.partial,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${uiState.conflicts.size} record(s) need your review",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = strings.resolveConflict,
                            style = MaterialTheme.typography.labelLarge,
                            color = ext.partial
                        )
                    }
                }
            }
        }

        // 2. Hero Financial Ledger Card: Pending Payment (High Visibility) & Payment Received
        item {
            Surface(
                onClick = onOpenPayments,
                shape = RoundedCornerShape(24.dp),
                color = DeepForestGreen,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("hero_pending_payment_card")
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AccountBalanceWallet,
                                contentDescription = null,
                                tint = Color(0xFFE2BD66),
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = strings.pendingPayment.uppercase(),
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFFD5E6DC)
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = if (uiState.overallPendingPaise > 0L) Color(0x33F38A74) else Color(0x3372DCA9)
                        ) {
                            Text(
                                text = if (uiState.overallPendingPaise > 0L) "DUE" else "CLEAR",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (uiState.overallPendingPaise > 0L) Color(0xFFFFB4A2) else Color(0xFF9DF0C4),
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = MoneyMath.formatRupees(uiState.overallPendingPaise),
                        style = MaterialTheme.typography.displayLarge,
                        color = Color.White,
                        modifier = Modifier.testTag("hero_pending_amount")
                    )

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = strings.paymentReceived,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFBBD3C6)
                            )
                            Text(
                                text = MoneyMath.formatRupees(uiState.overallPaymentReceivedPaise),
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = Color(0xFF9DF0C4)
                            )
                        }
                        if (uiState.unallocatedAdvancePaise > 0L) {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = strings.unallocatedAdvance,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFE2BD66)
                                )
                                Text(
                                    text = MoneyMath.formatRupees(uiState.unallocatedAdvancePaise),
                                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = Color(0xFFFBE2A2)
                                )
                            }
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = strings.navPayments,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFFFBE2A2)
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = null,
                                    tint = Color(0xFFFBE2A2),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. 2x2 Key Financial Overview Grid: Today's Milk, Today's Earnings, This Month's Milk, Monthly Earnings
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricOverviewCard(
                        title = strings.todaysMilk,
                        value = MoneyMath.formatLitres(uiState.todayMilkMl),
                        icon = Icons.Rounded.WaterDrop,
                        iconTint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    MetricOverviewCard(
                        title = strings.todaysEarnings,
                        value = MoneyMath.formatRupees(uiState.todayEarningsPaise),
                        icon = Icons.Rounded.Payments,
                        iconTint = ext.gold,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricOverviewCard(
                        title = strings.thisMonthsMilk,
                        value = MoneyMath.formatLitres(uiState.thisMonthMilkMl),
                        icon = Icons.Rounded.WaterDrop,
                        iconTint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.weight(1f)
                    )
                    MetricOverviewCard(
                        title = strings.monthlyEarnings,
                        value = MoneyMath.formatRupees(uiState.thisMonthEarningsPaise),
                        icon = Icons.Rounded.AccountBalanceWallet,
                        iconTint = ext.paid,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 4. Period Toggle [ WEEKLY ] [ MONTHLY ] & Navigator + Settlement Breakdown
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PeriodSegmentedToggle(
                    selected = uiState.selectedPeriodType,
                    onSelect = onSelectPeriodType
                )
                PeriodNavigatorBar(
                    label = uiState.selectedPeriodSummary.label,
                    onPrevious = onPreviousPeriod,
                    onNext = onNextPeriod,
                    onOpenCalendar = { showDatePicker = true }
                )

                val summary = uiState.selectedPeriodSummary
                Surface(
                    onClick = { if (uiState.selectedPeriodType == PeriodType.CUSTOM) onOpenPayments() },
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, ext.subtleBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_period_summary_card")
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = summary.periodName.ifBlank { summary.label },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                val subtitle = if (uiState.selectedPeriodType == PeriodType.CUSTOM) {
                                    "${DairyDate.formatDateRange(summary.periodStart, summary.periodEnd)} • ${MoneyMath.formatLitres(summary.totalMilkMl)}"
                                } else {
                                    "${MoneyMath.formatLitres(summary.totalMilkMl)} supplied"
                                }
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            PaymentStatusBadge(status = summary.status)
                        }

                        HorizontalDivider(color = ext.subtleBorder)

                        PeriodBreakdownRow(
                            label = strings.totalEarnedPeriod,
                            value = MoneyMath.formatRupees(summary.totalEarningsPaise),
                            valueColor = MaterialTheme.colorScheme.onSurface
                        )
                        PeriodBreakdownRow(
                            label = strings.paidForThisPeriod,
                            value = MoneyMath.formatRupees(summary.paymentForPeriodPaise),
                            valueColor = ext.paid
                        )
                        if (summary.advanceCreditPaise > 0L) {
                            PeriodBreakdownRow(
                                label = strings.advanceCredit,
                                value = MoneyMath.formatRupees(summary.advanceCreditPaise),
                                valueColor = ext.advance
                            )
                        } else {
                            PeriodBreakdownRow(
                                label = strings.remainingBalance,
                                value = MoneyMath.formatRupees(summary.outstandingPaise),
                                valueColor = if (summary.outstandingPaise > 0L) ext.pending else ext.paid
                            )
                        }

                        // Explicitly separate actual cash physically received during this calendar period
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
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
                                        text = strings.actualCashReceivedInPeriod,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${summary.cashPaymentsInPeriod.size} payment(s) received",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = MoneyMath.formatRupees(summary.actualCashReceivedInPeriodPaise),
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }

        // 5. Financial Charts (Daily Milk, Daily Earnings, Monthly Earnings Trend, Monthly Milk Trend)
        item {
            val chartTabs = remember(strings) {
                listOf(
                    strings.dailyMilkChart,
                    strings.dailyEarningsChart,
                    strings.monthlyEarningsTrend,
                    strings.monthlyMilkTrend
                )
            }
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.subtleBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(chartTabs.indices.toList(), key = { it }) { idx ->
                            FilterChip(
                                selected = selectedChartTab == idx,
                                onClick = { selectedChartTab = idx },
                                label = {
                                    Text(
                                        text = chartTabs[idx],
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                )
                            )
                        }
                    }

                    when (selectedChartTab) {
                        0 -> FinancialBarOrTrendChart(
                            points = uiState.dailyChartPoints,
                            showEarnings = false,
                            asLineTrend = false,
                            accentColor = MaterialTheme.colorScheme.primary
                        )
                        1 -> FinancialBarOrTrendChart(
                            points = uiState.dailyChartPoints,
                            showEarnings = true,
                            asLineTrend = false,
                            accentColor = ext.gold
                        )
                        2 -> FinancialBarOrTrendChart(
                            points = uiState.monthlyTrendPoints,
                            showEarnings = true,
                            asLineTrend = true,
                            accentColor = ext.paid
                        )
                        else -> FinancialBarOrTrendChart(
                            points = uiState.monthlyTrendPoints,
                            showEarnings = false,
                            asLineTrend = true,
                            accentColor = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }
        }

        // 6. Recent Activity (5 most recent milk entries)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.recentActivity,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                TextButton(onClick = onSeeAllRecords) {
                    Text(strings.seeAll)
                }
            }
        }

        if (uiState.recentEntries.isEmpty()) {
            item {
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
                            imageVector = Icons.Rounded.WaterDrop,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = strings.noMilkEntriesYet,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(uiState.recentEntries, key = { it.entryId }) { entry ->
                RecentMilkEntryCard(
                    entry = entry,
                    onClick = { onEditMilkEntry(entry) }
                )
            }
        }
    }

    if (showDatePicker) {
        DairyDatePickerDialog(
            initialDate = if (uiState.selectedPeriodType == PeriodType.CUSTOM) {
                uiState.customRangeStart
            } else {
                uiState.anchorDate
            },
            onDismiss = { showDatePicker = false },
            onDateSelected = {
                showDatePicker = false
                onJumpToDate(it)
            }
        )
    }

    activeConflict?.let { conflict ->
        ConflictResolutionDialog(
            conflict = conflict,
            onKeepCloud = {
                onResolveConflictKeepCloud(conflict.conflictId)
                activeConflict = null
            },
            onApplyLocal = {
                onResolveConflictApplyLocal(conflict)
                activeConflict = null
            },
            onDismiss = { activeConflict = null }
        )
    }
}

@Composable
private fun MetricOverviewCard(
    title: String,
    value: String,
    icon: ImageVector,
    iconTint: Color,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.subtleBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PeriodBreakdownRow(
    label: String,
    value: String,
    valueColor: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.SemiBold
            ),
            color = valueColor
        )
    }
}

@Composable
private fun RecentMilkEntryCard(
    entry: MilkEntry,
    onClick: () -> Unit
) {
    val ext = LocalExtendedColors.current
    val dateDisplay = DairyDate.formatIsoDisplay(entry.date)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.subtleBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = dateDisplay,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${MoneyMath.formatLitres(entry.quantityMl)} × ${MoneyMath.formatRupees(entry.ratePaisePerLitre)}/L",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (entry.notes.isNotBlank()) {
                    Text(
                        text = entry.notes,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Text(
                text = MoneyMath.formatRupees(entry.amountPaise),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}
