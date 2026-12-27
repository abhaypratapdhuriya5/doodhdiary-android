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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.models.MilkEntry
import com.example.ui.components.DairyDatePickerDialog
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalExtendedColors
import com.example.utilities.AccountingEngine
import com.example.utilities.DairyDate
import com.example.utilities.LocalAppStrings
import com.example.utilities.MoneyMath
import com.example.viewmodels.DairyUiState

private enum class RecordFilter {
    ALL, TODAY, YESTERDAY, WEEKLY, MONTHLY, CUSTOM
}

@Composable
fun RecordsScreen(
    uiState: DairyUiState,
    onFilterChanged: (startDate: String?, endDate: String?, searchQuery: String) -> Unit,
    onLoadMore: () -> Unit,
    onEditEntry: (MilkEntry) -> Unit,
    onDeleteEntry: (MilkEntry) -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val strings = LocalAppStrings.current
    val ext = LocalExtendedColors.current
    val today = remember { DairyDate.today() }
    val listState = rememberLazyListState()

    var selectedFilter by remember { mutableStateOf(RecordFilter.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var customStart by remember { mutableStateOf(today.startOfMonth()) }
    var customEnd by remember { mutableStateOf(today) }
    var pickingStartDate by remember { mutableStateOf(false) }
    var pickingEndDate by remember { mutableStateOf(false) }
    var detailEntry by remember { mutableStateOf<MilkEntry?>(null) }
    var deleteCandidate by remember { mutableStateOf<MilkEntry?>(null) }

    // Push filter & search directly into indexed Room SQLite queries
    val dateRange = remember(selectedFilter, customStart, customEnd, uiState.settings.weekStartingDay) {
        val weekStart = uiState.settings.resolvedWeekStart()
        when (selectedFilter) {
            RecordFilter.ALL -> null to null
            RecordFilter.TODAY -> {
                val iso = today.toIsoString()
                iso to iso
            }
            RecordFilter.YESTERDAY -> {
                val iso = today.minusDays(1).toIsoString()
                iso to iso
            }
            RecordFilter.WEEKLY -> {
                today.startOfWeek(weekStart).toIsoString() to today.endOfWeek(weekStart).toIsoString()
            }
            RecordFilter.MONTHLY -> {
                today.startOfMonth().toIsoString() to today.endOfMonth().toIsoString()
            }
            RecordFilter.CUSTOM -> {
                minOf(customStart, customEnd).toIsoString() to maxOf(customStart, customEnd).toIsoString()
            }
        }
    }

    LaunchedEffect(dateRange, searchQuery) {
        onFilterChanged(dateRange.first, dateRange.second, searchQuery)
    }

    val groupedByDate = remember(uiState.pagedMilkEntries) {
        AccountingEngine.groupEntriesByDate(uiState.pagedMilkEntries)
    }

    // Auto-load next page of 20 records when scrolling within 4 items of the bottom
    val shouldLoadMore by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && lastVisible >= total - 4
        }
    }
    LaunchedEffect(shouldLoadMore, uiState.hasMoreMilkEntries, uiState.pagedMilkEntries.size) {
        if (shouldLoadMore && uiState.hasMoreMilkEntries) {
            onLoadMore()
        }
    }

    val filteredMilkMl = uiState.filteredMilkMl
    val filteredEarningsPaise = uiState.filteredEarningsPaise

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("records_screen_list"),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 12.dp,
            bottom = contentPadding.calculateBottomPadding() + 96.dp,
            start = 16.dp,
            end = 16.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = strings.navRecords,
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(strings.searchPlaceholder) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("records_search_input")
                )

                val filters = remember(strings) {
                    listOf(
                        RecordFilter.ALL to "All",
                        RecordFilter.TODAY to strings.todayFilter,
                        RecordFilter.YESTERDAY to strings.yesterdayFilter,
                        RecordFilter.WEEKLY to strings.weekly,
                        RecordFilter.MONTHLY to strings.monthly,
                        RecordFilter.CUSTOM to strings.customRange
                    )
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filters, key = { it.first.name }) { (filter, label) ->
                        FilterChip(
                            selected = selectedFilter == filter,
                            onClick = { selectedFilter = filter },
                            label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            )
                        )
                    }
                }

                if (selectedFilter == RecordFilter.CUSTOM) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            onClick = { pickingStartDate = true },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, ext.subtleBorder),
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text(customStart.toDisplayString(), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        Surface(
                            onClick = { pickingEndDate = true },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, ext.subtleBorder),
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text(customEnd.toDisplayString(), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }

                // Filtered Totals Strip
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "${uiState.totalFilteredMilkCount} entries",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = MoneyMath.formatLitres(filteredMilkMl),
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = strings.totalAmountLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = MoneyMath.formatRupees(filteredEarningsPaise),
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        if (groupedByDate.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = strings.noMilkEntriesYet,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(groupedByDate, key = { it.date }) { group ->
                val dateDisplay = DairyDate.formatIsoFullDisplay(group.date)
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, ext.subtleBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        // Date Header + Combined Daily Summary when multiple deliveries exist on one date
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = dateDisplay,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (group.entries.size > 1) {
                                Text(
                                    text = "${MoneyMath.formatLitres(group.totalMilkMl)} • ${MoneyMath.formatRupees(group.totalEarningsPaise)}",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        group.entries.forEachIndexed { idx, entry ->
                            if (idx > 0) {
                                HorizontalDivider(
                                    color = ext.subtleBorder,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = MoneyMath.formatLitres(entry.quantityMl),
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "@ ${MoneyMath.formatRupees(entry.ratePaisePerLitre)}/L",
                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (entry.notes.isNotBlank()) {
                                        Text(
                                            text = entry.notes,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = MoneyMath.formatRupees(entry.amountPaise),
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Row {
                                        IconButton(
                                            onClick = { onEditEntry(entry) },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Edit,
                                                contentDescription = "Edit entry",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { deleteCandidate = entry },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = "Delete entry",
                                                tint = ext.pending,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (uiState.hasMoreMilkEntries) {
                item(key = "records_load_more_footer") {
                    Box(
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

    if (pickingStartDate) {
        DairyDatePickerDialog(
            initialDate = customStart,
            onDismiss = { pickingStartDate = false },
            onDateSelected = {
                customStart = it
                pickingStartDate = false
            }
        )
    }
    if (pickingEndDate) {
        DairyDatePickerDialog(
            initialDate = customEnd,
            onDismiss = { pickingEndDate = false },
            onDateSelected = {
                customEnd = it
                pickingEndDate = false
            }
        )
    }

    deleteCandidate?.let { entry ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text(strings.confirmDeleteTitle) },
            text = { Text(strings.confirmDeleteMilkMsg) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteEntry(entry)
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

    detailEntry?.let { entry ->
        AlertDialog(
            onDismissRequest = { detailEntry = null },
            title = { Text(DairyDate.formatIsoFullDisplay(entry.date)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Quantity: ${MoneyMath.formatLitres(entry.quantityMl)}")
                    Text("Rate: ${MoneyMath.formatRupees(entry.ratePaisePerLitre)}/L")
                    Text("Amount: ${MoneyMath.formatRupees(entry.amountPaise)}")
                    if (entry.notes.isNotBlank()) Text("Notes: ${entry.notes}")
                }
            },
            confirmButton = {
                TextButton(onClick = { detailEntry = null }) { Text("OK") }
            }
        )
    }
}
