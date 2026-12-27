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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.models.MilkEntry
import com.example.ui.components.DairyDatePickerDialog
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalExtendedColors
import com.example.utilities.AccountingEngine
import com.example.utilities.DairyDate
import com.example.utilities.LocalAppStrings
import com.example.utilities.MoneyMath

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditMilkSheet(
    editingEntry: MilkEntry?,
    defaultRatePaise: Long,
    existingEntries: List<MilkEntry>,
    onDismiss: () -> Unit,
    onSaveNew: (dateIso: String, quantityMl: Long, ratePaise: Long, notes: String) -> Unit,
    onSaveEdit: (existing: MilkEntry, dateIso: String, quantityMl: Long, ratePaise: Long, notes: String) -> Unit
) {
    val strings = LocalAppStrings.current
    val ext = LocalExtendedColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedDate by remember(editingEntry) {
        mutableStateOf(
            editingEntry?.let { DairyDate.parseIso(it.date) } ?: DairyDate.today()
        )
    }
    var qtyText by remember(editingEntry) {
        mutableStateOf(editingEntry?.let { MoneyMath.formatMlForInput(it.quantityMl) } ?: "")
    }
    var rateText by remember(editingEntry, defaultRatePaise) {
        mutableStateOf(
            MoneyMath.formatPaisePlain(editingEntry?.ratePaisePerLitre ?: defaultRatePaise)
        )
    }
    var notesText by remember(editingEntry) { mutableStateOf(editingEntry?.notes ?: "") }
    var showDatePicker by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val parsedQtyMl = MoneyMath.parseLitresToMl(qtyText)
    val parsedRatePaise = MoneyMath.parseRupeesToPaise(rateText)
    val calculatedAmountPaise = if (parsedQtyMl != null && parsedRatePaise != null && parsedQtyMl > 0L) {
        MoneyMath.calculateAmountPaise(parsedQtyMl, parsedRatePaise)
    } else {
        0L
    }

    val isDuplicateDate = remember(selectedDate, existingEntries, editingEntry) {
        AccountingEngine.hasEntriesOnDate(
            date = selectedDate.toIsoString(),
            milkEntries = existingEntries,
            excludeEntryId = editingEntry?.entryId ?: ""
        )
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
                    text = if (editingEntry == null) strings.addMilkEntry else strings.editMilkEntry,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = strings.cancel)
                }
            }

            // Date Field
            Surface(
                onClick = { showDatePicker = true },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, ext.subtleBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("milk_date_selector")
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = strings.dateLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = selectedDate.toFullDisplayString(),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.CalendarMonth,
                        contentDescription = "Pick date",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Duplicate date advisory (warns without blocking genuine 2nd delivery)
            if (isDuplicateDate) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ext.partialContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = ext.partial,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = strings.duplicateDateWarning,
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.partial
                        )
                    }
                }
            }

            // Quantity & Rate Inputs
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { input ->
                        if (input.isEmpty() || input.matches(Regex("^\\d*\\.?\\d{0,3}$"))) {
                            qtyText = input
                            validationError = null
                        }
                    },
                    label = { Text(strings.milkQuantityLabel) },
                    suffix = { Text("L") },
                    placeholder = { Text("2.29") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("milk_quantity_input")
                )

                OutlinedTextField(
                    value = rateText,
                    onValueChange = { input ->
                        if (input.isEmpty() || input.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                            rateText = input
                            validationError = null
                        }
                    },
                    label = { Text(strings.ratePerLitreLabel) },
                    prefix = { Text("₹") },
                    placeholder = { Text("57.42") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("milk_rate_input")
                )
            }

            // Live Exact Calculated Amount Box
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = strings.totalAmountLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "Exact HALF_UP calculation",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                        )
                    }
                    Text(
                        text = MoneyMath.formatRupees(calculatedAmountPaise),
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.testTag("milk_calculated_amount")
                    )
                }
            }

            // Optional Notes
            OutlinedTextField(
                value = notesText,
                onValueChange = { if (it.length <= 300) notesText = it },
                label = { Text(strings.notesOptionalLabel) },
                placeholder = { Text("Subah / Shaam delivery...") },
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
                        val qty = parsedQtyMl
                        val rate = parsedRatePaise
                        when {
                            qty == null || qty <= 0L ->
                                validationError = "Quantity must be greater than zero (e.g. 2.29)"
                            rate == null || rate < 0L ->
                                validationError = "Rate per litre must not be negative"
                            else -> {
                                if (editingEntry == null) {
                                    onSaveNew(
                                        selectedDate.toIsoString(),
                                        qty,
                                        rate,
                                        notesText
                                    )
                                } else {
                                    onSaveEdit(
                                        editingEntry,
                                        selectedDate.toIsoString(),
                                        qty,
                                        rate,
                                        notesText
                                    )
                                }
                            }
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1.4f)
                        .height(50.dp)
                        .testTag("save_milk_entry_button")
                ) {
                    Text(strings.saveEntry, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    if (showDatePicker) {
        DairyDatePickerDialog(
            initialDate = selectedDate,
            onDismiss = { showDatePicker = false },
            onDateSelected = {
                selectedDate = it
                showDatePicker = false
            }
        )
    }
}
