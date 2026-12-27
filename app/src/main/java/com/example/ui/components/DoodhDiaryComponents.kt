package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.models.PaymentStatus
import com.example.models.PeriodType
import com.example.models.SyncConflict
import com.example.models.SyncStatus
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalExtendedColors
import com.example.utilities.ChartPoint
import com.example.utilities.DairyDate
import com.example.utilities.LocalAppStrings
import com.example.utilities.MoneyMath
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BrandLogoMark(size: Dp = 40.dp, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.size(size),
        shape = RoundedCornerShape(size * 0.28f),
        color = Color(0xFF143B2B),
        shadowElevation = 2.dp
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_doodhdiary_icon_1796645440864),
            contentDescription = "DoodhDiary Logo",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
fun SyncStatusPill(
    status: SyncStatus,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val ext = LocalExtendedColors.current
    val (bg, fg, icon) = when (status) {
        SyncStatus.SYNCED -> Triple(ext.paidContainer, ext.paid, Icons.Rounded.CloudDone)
        SyncStatus.SYNCING -> Triple(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.primary, Icons.Rounded.CloudSync)
        SyncStatus.OFFLINE -> Triple(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant, Icons.Rounded.CloudOff)
        SyncStatus.SYNC_FAILED -> Triple(ext.pendingContainer, ext.pending, Icons.Rounded.ErrorOutline)
    }
    val label = strings.syncStatusLabel(status)

    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = bg,
        modifier = modifier.testTag("sync_status_pill")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = fg,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun PaymentStatusBadge(
    status: PaymentStatus,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val ext = LocalExtendedColors.current
    val (bg, fg) = when (status) {
        PaymentStatus.NO_MILK_RECORDS -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
        PaymentStatus.FULLY_PAID -> ext.paidContainer to ext.paid
        PaymentStatus.PARTIALLY_PAID -> ext.partialContainer to ext.partial
        PaymentStatus.NOT_RECEIVED -> ext.pendingContainer to ext.pending
        PaymentStatus.ADVANCE_CREDIT -> ext.advanceContainer to ext.advance
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bg,
        modifier = modifier
    ) {
        Text(
            text = strings.paymentStatusLabel(status),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
fun PeriodSegmentedToggle(
    selected: PeriodType,
    onSelect: (PeriodType) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val ext = LocalExtendedColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, ext.subtleBorder),
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val options = remember(strings) {
                listOf(
                    PeriodType.WEEKLY to strings.weekly,
                    PeriodType.MONTHLY to strings.monthly,
                    PeriodType.CUSTOM to strings.custom
                )
            }
            options.forEach { (type, title) ->
                val active = selected == type
                val bg by animateColorAsState(
                    targetValue = if (active) MaterialTheme.colorScheme.primary else Color.Transparent,
                    animationSpec = tween(durationMillis = 120),
                    label = "toggle_bg"
                )
                val fg by animateColorAsState(
                    targetValue = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = tween(durationMillis = 120),
                    label = "toggle_fg"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .clip(RoundedCornerShape(10.dp))
                        .background(bg)
                        .clickable { onSelect(type) }
                        .testTag("period_toggle_${type.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = title.uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                        color = fg,
                        letterSpacing = 0.6.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun PeriodNavigatorBar(
    label: String,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onOpenCalendar: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.subtleBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = onPrevious,
                modifier = Modifier.testTag("period_prev_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                    contentDescription = "Previous period",
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onOpenCalendar)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("period_calendar_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CalendarMonth,
                    contentDescription = "Select date",
                    tint = ext.gold,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            IconButton(
                onClick = onNext,
                modifier = Modifier.testTag("period_next_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = "Next period",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

/**
 * Clean, lightweight Canvas financial chart supporting both bar mode (daily breakdown)
 * and smooth trend line mode (monthly/weekly trends).
 */
@Composable
fun FinancialBarOrTrendChart(
    points: List<ChartPoint>,
    showEarnings: Boolean,
    asLineTrend: Boolean = false,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    val gridColor = LocalExtendedColors.current.subtleBorder
    val chartStats = remember(points, showEarnings) {
        val vals = FloatArray(points.size) { i ->
            if (showEarnings) points[i].earningsPaise.toFloat() else points[i].milkMl.toFloat()
        }
        var maxV = 0f
        for (v in vals) if (v > maxV) maxV = v
        val label = if (maxV > 0f) {
            if (showEarnings) {
                MoneyMath.formatRupees(maxV.toLong(), showDecimalsIfWhole = false)
            } else {
                MoneyMath.formatLitres(maxV.toLong())
            }
        } else {
            ""
        }
        Triple(vals, maxV.coerceAtLeast(1f), label)
    }
    val values = chartStats.first
    val maxVal = chartStats.second
    val peakLabel = chartStats.third
    val hasData = peakLabel.isNotEmpty()
    val reusedPath = remember { Path() }

    Column(modifier = modifier.fillMaxWidth()) {
        if (!hasData) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No entries in this period yet",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.End
            ) {
                Text(
                    text = "Peak: $peakLabel",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
            ) {
                val w = size.width
                val h = size.height
                val topPad = 12.dp.toPx()
                val bottomPad = 6.dp.toPx()
                val chartH = (h - topPad - bottomPad).coerceAtLeast(1f)

                // Horizontal subtle grid lines
                for (step in 0..2) {
                    val y = topPad + (chartH * step / 2f)
                    drawLine(
                        color = gridColor.copy(alpha = 0.65f),
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                if (points.isEmpty()) return@Canvas

                if (asLineTrend && points.size > 1) {
                    val stepX = w / (points.size - 1).coerceAtLeast(1)
                    reusedPath.reset()
                    for (idx in values.indices) {
                        val ratio = (values[idx] / maxVal).coerceIn(0f, 1f)
                        val x = idx * stepX
                        val y = topPad + chartH * (1f - ratio)
                        if (idx == 0) reusedPath.moveTo(x, y) else reusedPath.lineTo(x, y)
                    }
                    drawPath(
                        path = reusedPath,
                        color = accentColor,
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                    )
                    for (idx in values.indices) {
                        val ratio = (values[idx] / maxVal).coerceIn(0f, 1f)
                        val center = Offset(idx * stepX, topPad + chartH * (1f - ratio))
                        drawCircle(color = Color.White, radius = 5.dp.toPx(), center = center)
                        drawCircle(color = accentColor, radius = 3.5.dp.toPx(), center = center)
                    }
                } else {
                    val slotW = w / points.size
                    val barW = (slotW * 0.56f).coerceIn(4.dp.toPx(), 26.dp.toPx())
                    values.forEachIndexed { idx, v ->
                        val ratio = (v / maxVal).coerceIn(0f, 1f)
                        val barH = (chartH * ratio).coerceAtLeast(if (v > 0f) 4.dp.toPx() else 0f)
                        val left = idx * slotW + (slotW - barW) / 2f
                        val top = topPad + chartH - barH
                        if (barH > 0f) {
                            drawRoundRect(
                                color = accentColor,
                                topLeft = Offset(left, top),
                                size = Size(barW, barH),
                                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            // Clean X-axis labels (thin out automatically if > 10 points)
            val labelStep = if (points.size > 12) 5 else if (points.size > 8) 2 else 1
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                points.forEachIndexed { idx, pt ->
                    val show = idx % labelStep == 0 || idx == points.lastIndex
                    Text(
                        text = if (show) pt.label else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DairyDatePickerDialog(
    initialDate: DairyDate,
    onDismiss: () -> Unit,
    onDateSelected: (DairyDate) -> Unit
) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initialDate.toUtcMidnightMillis()
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val millis = state.selectedDateMillis
                    if (millis != null) {
                        onDateSelected(DairyDate.fromUtcMillis(millis))
                    } else {
                        onDismiss()
                    }
                }
            ) {
                Text("OK")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    ) {
        DatePicker(state = state)
    }
}

@Composable
fun ConflictResolutionDialog(
    conflict: SyncConflict,
    onKeepCloud: () -> Unit,
    onApplyLocal: () -> Unit,
    onDismiss: () -> Unit
) {
    val fmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.US) }
    val localNewer = conflict.localUpdatedMillis >= conflict.cloudUpdatedMillis

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = LocalExtendedColors.current.partial
            )
        },
        title = { Text("Multi-Device Edit Conflict") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Another phone edited this record before syncing. Choose which version to keep:",
                    style = MaterialTheme.typography.bodyMedium
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Cloud Version ${if (!localNewer) "(Newer)" else ""}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(conflict.cloudSummary, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = fmt.format(Date(conflict.cloudUpdatedMillis)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = LocalExtendedColors.current.goldContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Your Device Version ${if (localNewer) "(Newer)" else ""}",
                            style = MaterialTheme.typography.labelMedium,
                            color = LocalExtendedColors.current.gold
                        )
                        Text(conflict.localSummary, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = fmt.format(Date(conflict.localUpdatedMillis)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onApplyLocal) {
                Text("Keep My Edit")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onKeepCloud) {
                Text("Keep Cloud")
            }
        }
    )
}
