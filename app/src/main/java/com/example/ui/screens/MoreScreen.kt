package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.models.AppLanguage
import com.example.models.PeriodType
import com.example.models.ThemeMode
import com.example.models.WeekStartDay
import com.example.ui.components.SyncStatusPill
import com.example.ui.theme.LocalExtendedColors
import com.example.utilities.LocalAppStrings
import com.example.utilities.MoneyMath
import com.example.viewmodels.DairyUiState

@Composable
fun MoreScreen(
    uiState: DairyUiState,
    onOpenReports: () -> Unit,
    onSyncNow: () -> Unit,
    onUpdateLanguage: (AppLanguage) -> Unit,
    onUpdateTheme: (ThemeMode) -> Unit,
    onUpdatePaymentSchedule: (PeriodType) -> Unit,
    onUpdateWeekStartDay: (WeekStartDay) -> Unit,
    onUpdateCustomCycleConfig: (cutOffEndDays: List<Int>, cycleId: String, cycleName: String) -> Unit,
    onUpdateDefaultRate: (Long) -> Unit,
    onDeleteAllCloudData: () -> Unit,
    onSignOut: () -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val strings = LocalAppStrings.current
    val ext = LocalExtendedColors.current

    var rateText by remember(uiState.settings.lastUsedMilkRatePaise) {
        mutableStateOf(MoneyMath.formatPaisePlain(uiState.settings.lastUsedMilkRatePaise))
    }
    var showDeleteAccountDialog by remember { mutableStateOf(false) }
    var deleteConfirmText by remember { mutableStateOf("") }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showSignOutDialog by remember { mutableStateOf(false) }
    var showCycleConfigDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("more_screen_list"),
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
                text = strings.navMore,
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        // Google Account & Multi-Device Cloud Sync Card
        item {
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(48.dp)
                        ) {
                            if (!uiState.userPhotoUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = uiState.userPhotoUrl,
                                    contentDescription = "Google account photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = uiState.userDisplayName.take(1).uppercase().ifBlank { "D" },
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = uiState.userDisplayName.ifBlank { "Google Account" },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = uiState.userEmail.ifBlank { "UID: ${uiState.userId.take(10)}..." },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    HorizontalDivider(color = ext.subtleBorder)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SyncStatusPill(
                            status = uiState.syncStatus,
                            onClick = onSyncNow
                        )
                        OutlinedButton(
                            onClick = onSyncNow,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("manual_sync_button")
                        ) {
                            Icon(Icons.Rounded.CloudSync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.syncNow)
                        }
                    }
                }
            }
        }

        // Reports & Data Export Entry Card
        item {
            Surface(
                onClick = onOpenReports,
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("open_reports_card")
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Assessment,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp)
                        )
                        Column {
                            Text(
                                text = strings.reportsTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "Analytics, Trends, PDF Statements & CSV Exports",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Synchronized Settings Card
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.subtleBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = strings.settingsTitle,
                        style = MaterialTheme.typography.titleLarge
                    )

                    // Language Switcher
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(strings.languageLabel, style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                AppLanguage.HINGLISH to "Hinglish",
                                AppLanguage.HINDI to "हिन्दी",
                                AppLanguage.ENGLISH to "English"
                            ).forEach { (lang, label) ->
                                FilterChip(
                                    selected = uiState.settings.resolvedLanguage() == lang,
                                    onClick = { onUpdateLanguage(lang) },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("lang_chip_${lang.name.lowercase()}")
                                )
                            }
                        }
                    }

                    // Theme Switcher
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(strings.themeLabel, style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                ThemeMode.SYSTEM to "System",
                                ThemeMode.LIGHT to "Light",
                                ThemeMode.DARK to "Dark"
                            ).forEach { (mode, label) ->
                                FilterChip(
                                    selected = uiState.settings.resolvedTheme() == mode,
                                    onClick = { onUpdateTheme(mode) },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("theme_chip_${mode.name.lowercase()}")
                                )
                            }
                        }
                    }

                    // Dairy Payment Schedule Preference (preserves existing saved schedule until user switches)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(strings.paymentScheduleLabel, style = MaterialTheme.typography.labelLarge)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                FilterChip(
                                    selected = uiState.settings.resolvedSchedule() == PeriodType.WEEKLY,
                                    onClick = { onUpdatePaymentSchedule(PeriodType.WEEKLY) },
                                    label = { Text(strings.weekly) },
                                    modifier = Modifier.testTag("schedule_chip_weekly")
                                )
                            }
                            item {
                                FilterChip(
                                    selected = uiState.settings.resolvedSchedule() == PeriodType.MONTHLY,
                                    onClick = { onUpdatePaymentSchedule(PeriodType.MONTHLY) },
                                    label = { Text(strings.monthly) },
                                    modifier = Modifier.testTag("schedule_chip_monthly")
                                )
                            }
                            item {
                                FilterChip(
                                    selected = uiState.settings.resolvedSchedule() == PeriodType.CUSTOM,
                                    onClick = { onUpdatePaymentSchedule(PeriodType.CUSTOM) },
                                    label = { Text("10-Day / ${strings.custom}") },
                                    modifier = Modifier.testTag("schedule_chip_custom")
                                )
                            }
                        }
                    }

                    // Configurable Custom / 10-Day Payment Cycle
                    Surface(
                        onClick = { showCycleConfigDialog = true },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, ext.subtleBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_configure_cycle_row")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = strings.configureCycleTitle,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                val cutOffs = uiState.settings.resolvedCycleEndDays()
                                val boundaryPreview = buildList {
                                    var prev = 1
                                    cutOffs.forEach { endDay ->
                                        add("$prev–$endDay")
                                        prev = endDay + 1
                                    }
                                    add("$prev–End")
                                }.joinToString(", ")
                                Text(
                                    text = "${uiState.settings.customCycleName} ($boundaryPreview)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = "Configure custom cycle",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    // Week Starting Day
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(strings.weekStartDayLabel, style = MaterialTheme.typography.labelLarge)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(WeekStartDay.entries) { day ->
                                FilterChip(
                                    selected = uiState.settings.resolvedWeekStart() == day,
                                    onClick = { onUpdateWeekStartDay(day) },
                                    label = { Text(day.name.take(3)) }
                                )
                            }
                        }
                    }

                    // Default Rate Suggestion
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = rateText,
                            onValueChange = { input ->
                                if (input.isEmpty() || input.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                                    rateText = input
                                }
                            },
                            label = { Text(strings.defaultRateLabel) },
                            prefix = { Text("₹") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                val parsed = MoneyMath.parseRupeesToPaise(rateText)
                                if (parsed != null && parsed >= 0L) {
                                    onUpdateDefaultRate(parsed)
                                }
                            },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Save")
                        }
                    }
                }
            }
        }

        // About, Sign Out & Account Data Deletion
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.subtleBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    TextButton(
                        onClick = { showAboutDialog = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Info, contentDescription = null)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(strings.aboutApp, modifier = Modifier.weight(1f))
                    }
                    HorizontalDivider(color = ext.subtleBorder)
                    TextButton(
                        onClick = { showSignOutDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sign_out_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(strings.signOut, modifier = Modifier.weight(1f))
                    }
                    HorizontalDivider(color = ext.subtleBorder)
                    TextButton(
                        onClick = {
                            deleteConfirmText = ""
                            showDeleteAccountDialog = true
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = ext.pending),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("delete_account_data_button")
                    ) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = null)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(strings.deleteAccountData, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }

    if (showSignOutDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutDialog = false },
            title = { Text(strings.signOut) },
            text = { Text("Your data remains safely stored in your Google-linked Firebase cloud account and will restore whenever you sign back in.") },
            confirmButton = {
                Button(onClick = {
                    showSignOutDialog = false
                    onSignOut()
                }) { Text(strings.signOut) }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutDialog = false }) { Text(strings.cancel) }
            }
        )
    }

    if (showDeleteAccountDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteAccountDialog = false },
            title = { Text(strings.deleteAccountData) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = strings.deleteAccountDataWarning,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ext.pending
                    )
                    Text(
                        text = "Type DELETE below to permanently erase all milk entries, payments, and settings across all synced devices:",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = deleteConfirmText,
                        onValueChange = { deleteConfirmText = it },
                        singleLine = true,
                        placeholder = { Text("DELETE") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteAccountDialog = false
                        onDeleteAllCloudData()
                    },
                    enabled = deleteConfirmText.trim().equals("DELETE", ignoreCase = true),
                    colors = ButtonDefaults.buttonColors(containerColor = ext.pending)
                ) {
                    Text("Permanently Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAccountDialog = false }) { Text(strings.cancel) }
            }
        )
    }

    if (showCycleConfigDialog) {
        CycleBoundaryConfigDialog(
            currentCutOffs = uiState.settings.resolvedCycleEndDays(),
            onDismiss = { showCycleConfigDialog = false },
            onSave = { cutOffs, cycleId, cycleName ->
                onUpdateCustomCycleConfig(cutOffs, cycleId, cycleName)
                showCycleConfigDialog = false
            }
        )
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = { Text("DoodhDiary – Smart Dairy Hisab") },
            text = {
                Text(
                    "Version 1.1\n\nPrecision buffalo milk accounting with weekly, monthly, 10-day cycle & custom date-to-date settlement modes, integer paise & millilitre arithmetic, PDF/CSV statements, and UID-isolated multi-device cloud sync."
                )
            },
            confirmButton = {
                TextButton(onClick = { showAboutDialog = false }) { Text("OK") }
            }
        )
    }
}
