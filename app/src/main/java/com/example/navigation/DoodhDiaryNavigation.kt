package com.example.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.automirrored.rounded.ListAlt
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.firebase.AuthManager
import com.example.models.MilkEntry
import com.example.models.PaymentRecord
import com.example.models.PeriodType
import com.example.repositories.DairyRepository
import com.example.ui.screens.AddEditMilkSheet
import com.example.ui.screens.AddEditPaymentSheet
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MoreScreen
import com.example.ui.screens.PaymentsScreen
import com.example.ui.screens.RecordsScreen
import com.example.ui.screens.ReportsScreen
import com.example.ui.theme.DoodhDiaryTheme
import com.example.utilities.ConnectivityMonitor
import com.example.utilities.LocalAppStrings
import com.example.utilities.PeriodSummary
import com.example.utilities.stringsFor
import com.example.viewmodels.DairyViewModel

object Routes {
    const val HOME = "home"
    const val RECORDS = "records"
    const val PAYMENTS = "payments"
    const val REPORTS = "reports"
    const val MORE = "more"
}

private data class BottomNavTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

@Composable
fun AuthenticatedDoodhDiaryApp(
    currentUserId: String,
    userDisplayName: String,
    userEmail: String,
    userPhotoUrl: String?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    // Keyed strictly by authenticated Firebase UID so signing out / switching accounts creates fresh ViewModel
    val viewModel: DairyViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                DairyViewModel(
                    repository = DairyRepository(app),
                    connectivityMonitor = ConnectivityMonitor(app),
                    currentUserId = currentUserId,
                    userDisplayName = userDisplayName,
                    userEmail = userEmail,
                    userPhotoUrl = userPhotoUrl
                )
            }
        }
    )

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val appStrings = remember(uiState.settings.language) {
        stringsFor(uiState.settings.resolvedLanguage())
    }

    DoodhDiaryTheme(themeMode = uiState.settings.resolvedTheme()) {
        CompositionLocalProvider(LocalAppStrings provides appStrings) {
            val navController = rememberNavController()
            val navBackStack by navController.currentBackStackEntryAsState()
            val currentRoute = navBackStack?.destination?.route ?: Routes.HOME
            val snackbarHostState = remember { SnackbarHostState() }

            var showMilkSheet by remember { mutableStateOf(false) }
            var editingMilkEntry by remember { mutableStateOf<MilkEntry?>(null) }
            var showPaymentSheet by remember { mutableStateOf(false) }
            var editingPayment by remember { mutableStateOf<PaymentRecord?>(null) }
            var preselectedPaymentPeriod by remember { mutableStateOf<PeriodSummary?>(null) }

            LaunchedEffect(uiState.feedbackMessage, uiState.errorMessage) {
                val msg = uiState.errorMessage ?: uiState.feedbackMessage
                if (!msg.isNullOrBlank()) {
                    snackbarHostState.showSnackbar(msg)
                    viewModel.clearFeedback()
                }
            }

            val tabs = listOf(
                BottomNavTab(Routes.HOME, appStrings.navHome, Icons.Rounded.Home, Icons.Outlined.Home),
                BottomNavTab(Routes.RECORDS, appStrings.navRecords, Icons.AutoMirrored.Rounded.ListAlt, Icons.AutoMirrored.Outlined.ListAlt),
                BottomNavTab(Routes.PAYMENTS, appStrings.navPayments, Icons.Rounded.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet),
                BottomNavTab(Routes.REPORTS, appStrings.navReports, Icons.Rounded.Assessment, Icons.Outlined.Assessment),
                BottomNavTab(Routes.MORE, appStrings.navMore, Icons.Rounded.Menu, Icons.Outlined.Menu)
            )

            fun navigateTab(route: String) {
                navController.navigate(route) {
                    popUpTo(navController.graph.findStartDestination().id) {
                        saveState = true
                    }
                    launchSingleTop = true
                    restoreState = true
                }
            }

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isExpandedWidth = maxWidth >= 840.dp
                val isTopLevelRoute = true

                Row(modifier = Modifier.fillMaxSize()) {
                    if (isExpandedWidth && isTopLevelRoute) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            tabs.forEach { tab ->
                                val selected = currentRoute == tab.route
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTab(tab.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    },
                                    label = { Text(tab.label) },
                                    modifier = Modifier.testTag("nav_tab_${tab.route}")
                                )
                            }
                        }
                    }

                    Scaffold(
                        modifier = Modifier.weight(1f),
                        containerColor = MaterialTheme.colorScheme.background,
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        bottomBar = {
                            if (!isExpandedWidth && isTopLevelRoute) {
                                NavigationBar(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    tonalElevation = 2.dp
                                ) {
                                    tabs.forEach { tab ->
                                        val selected = currentRoute == tab.route
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = { navigateTab(tab.route) },
                                            icon = {
                                                Icon(
                                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                    contentDescription = tab.label
                                                )
                                            },
                                            label = { Text(tab.label, maxLines = 1) },
                                            modifier = Modifier.testTag("nav_tab_${tab.route}")
                                        )
                                    }
                                }
                            }
                        },
                        floatingActionButton = {
                            if (currentRoute == Routes.HOME || currentRoute == Routes.RECORDS) {
                                ExtendedFloatingActionButton(
                                    onClick = {
                                        editingMilkEntry = null
                                        showMilkSheet = true
                                    },
                                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                                    text = { Text(appStrings.addMilkEntry) },
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.testTag("fab_add_milk_entry")
                                )
                            } else if (currentRoute == Routes.PAYMENTS || currentRoute == Routes.MORE) {
                                FloatingActionButton(
                                    onClick = {
                                        editingMilkEntry = null
                                        showMilkSheet = true
                                    },
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.testTag("fab_add_milk_compact")
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = appStrings.addMilkEntry)
                                }
                            }
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            NavHost(
                                navController = navController,
                                startDestination = Routes.HOME,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .widthIn(max = 760.dp)
                            ) {
                                composable(Routes.HOME) {
                                    HomeScreen(
                                        uiState = uiState,
                                        onSelectPeriodType = viewModel::setPeriodType,
                                        onPreviousPeriod = viewModel::previousPeriod,
                                        onNextPeriod = viewModel::nextPeriod,
                                        onJumpToDate = viewModel::jumpToDate,
                                        onSyncNow = viewModel::syncNow,
                                        onOpenProfile = { navigateTab(Routes.MORE) },
                                        onSeeAllRecords = { navigateTab(Routes.RECORDS) },
                                        onOpenPayments = { navigateTab(Routes.PAYMENTS) },
                                        onEditMilkEntry = { entry ->
                                            editingMilkEntry = entry
                                            showMilkSheet = true
                                        },
                                        onResolveConflictKeepCloud = viewModel::resolveConflictKeepCloud,
                                        onResolveConflictApplyLocal = viewModel::resolveConflictApplyLocal,
                                        contentPadding = innerPadding
                                    )
                                }

                                composable(Routes.RECORDS) {
                                    RecordsScreen(
                                        uiState = uiState,
                                        onFilterChanged = viewModel::updateRecordsFilter,
                                        onLoadMore = viewModel::loadMoreMilkEntries,
                                        onEditEntry = { entry ->
                                            editingMilkEntry = entry
                                            showMilkSheet = true
                                        },
                                        onDeleteEntry = viewModel::deleteMilkEntry,
                                        contentPadding = innerPadding
                                    )
                                }

                                composable(Routes.PAYMENTS) {
                                    PaymentsScreen(
                                        uiState = uiState,
                                        onSelectPeriodType = viewModel::setPeriodType,
                                        onPreviousPeriod = viewModel::previousPeriod,
                                        onNextPeriod = viewModel::nextPeriod,
                                        onJumpToDate = viewModel::jumpToDate,
                                        onShiftCycleMonth = viewModel::shiftCycleMonth,
                                        onSelectCustomRange = viewModel::selectCustomRange,
                                        onApplyQuickPreset = viewModel::applyQuickPreset,
                                        onSaveCustomPeriod = { name, start, end, cycleId ->
                                            viewModel.saveCustomPeriod(
                                                periodName = name,
                                                start = start,
                                                end = end,
                                                recurringCycleId = cycleId
                                            )
                                        },
                                        onDeleteCustomPeriod = viewModel::deleteCustomPeriod,
                                        onUpdateCycleConfig = viewModel::updateCustomCycleConfig,
                                        onAddPayment = {
                                            editingPayment = null
                                            preselectedPaymentPeriod = if (uiState.selectedPeriodType == PeriodType.CUSTOM) {
                                                uiState.selectedPeriodSummary
                                            } else {
                                                null
                                            }
                                            showPaymentSheet = true
                                        },
                                        onAddPaymentForPeriod = { targetPeriod ->
                                            editingPayment = null
                                            preselectedPaymentPeriod = targetPeriod
                                            showPaymentSheet = true
                                        },
                                        onEditPayment = { pay ->
                                            editingPayment = pay
                                            preselectedPaymentPeriod = null
                                            showPaymentSheet = true
                                        },
                                        onDeletePayment = viewModel::deletePayment,
                                        onEditMilkEntry = { entry ->
                                            editingMilkEntry = entry
                                            showMilkSheet = true
                                        },
                                        onDeleteMilkEntry = viewModel::deleteMilkEntry,
                                        onLoadMorePayments = viewModel::loadMorePayments,
                                        contentPadding = innerPadding
                                    )
                                }

                                composable(Routes.REPORTS) {
                                    ReportsScreen(
                                        uiState = uiState,
                                        onGenerateReport = viewModel::loadReportAnalytics,
                                        onExportPdf = { start, end, onReady ->
                                            viewModel.exportReportPdf(context, start, end, onReady)
                                        },
                                        onExportMilkCsv = { start, end, onReady ->
                                            viewModel.exportMilkCsv(context, start, end, onReady)
                                        },
                                        onExportPaymentsCsv = { start, end, onReady ->
                                            viewModel.exportPaymentsCsv(context, start, end, onReady)
                                        },
                                        contentPadding = innerPadding
                                    )
                                }

                                composable(Routes.MORE) {
                                    MoreScreen(
                                        uiState = uiState,
                                        onOpenReports = { navigateTab(Routes.REPORTS) },
                                        onSyncNow = viewModel::syncNow,
                                        onUpdateLanguage = viewModel::updateLanguage,
                                        onUpdateTheme = viewModel::updateTheme,
                                        onUpdatePaymentSchedule = viewModel::updatePaymentSchedule,
                                        onUpdateWeekStartDay = viewModel::updateWeekStartDay,
                                        onUpdateCustomCycleConfig = viewModel::updateCustomCycleConfig,
                                        onUpdateDefaultRate = viewModel::updateDefaultRate,
                                        onDeleteAllCloudData = {
                                            viewModel.deleteAllCloudData {
                                                AuthManager.signOut(credentialManager, scope)
                                            }
                                        },
                                        onSignOut = {
                                            AuthManager.signOut(credentialManager, scope)
                                        },
                                        contentPadding = innerPadding
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (showMilkSheet) {
                AddEditMilkSheet(
                    editingEntry = editingMilkEntry,
                    defaultRatePaise = uiState.settings.lastUsedMilkRatePaise,
                    existingEntries = uiState.milkEntries,
                    onDismiss = {
                        showMilkSheet = false
                        editingMilkEntry = null
                    },
                    onSaveNew = { dateIso, qtyMl, ratePaise, notes ->
                        viewModel.addMilkEntry(
                            date = dateIso,
                            quantityMl = qtyMl,
                            ratePaisePerLitre = ratePaise,
                            notes = notes
                        ) {
                            showMilkSheet = false
                        }
                    },
                    onSaveEdit = { existing, dateIso, qtyMl, ratePaise, notes ->
                        viewModel.updateMilkEntry(
                            existing = existing,
                            newDate = dateIso,
                            newQuantityMl = qtyMl,
                            newRatePaisePerLitre = ratePaise,
                            newNotes = notes
                        ) {
                            showMilkSheet = false
                            editingMilkEntry = null
                        }
                    }
                )
            }

            if (showPaymentSheet) {
                val editAllocs = editingPayment?.let { pay ->
                    uiState.allocations.filter { it.paymentId == pay.paymentId }
                }.orEmpty()
                AddEditPaymentSheet(
                    editingPayment = editingPayment,
                    existingAllocationsForPayment = editAllocs,
                    defaultPeriodType = uiState.selectedPeriodType,
                    defaultAnchorDate = if (uiState.selectedPeriodType == PeriodType.CUSTOM) {
                        uiState.customRangeStart
                    } else {
                        uiState.anchorDate
                    },
                    preselectedCustomPeriod = preselectedPaymentPeriod,
                    cycleMonthSummaries = uiState.cycleMonthSummaries,
                    savedCustomPeriods = uiState.customPeriods,
                    weekStartDay = uiState.settings.resolvedWeekStart(),
                    cutOffEndDays = uiState.settings.resolvedCycleEndDays(),
                    recurringCycleId = uiState.settings.activeRecurringCycleId,
                    computePeriodSummary = viewModel::computePeriodSummaryFor,
                    computeCustomSummary = viewModel::computeCustomSummaryFor,
                    suggestSplits = viewModel::suggestSplitsForPayment,
                    onDismiss = {
                        showPaymentSheet = false
                        editingPayment = null
                        preselectedPaymentPeriod = null
                    },
                    onSave = { existing, payDateIso, amtPaise, note, allocs ->
                        viewModel.savePayment(
                            existingPayment = existing,
                            paymentDate = payDateIso,
                            amountPaise = amtPaise,
                            note = note,
                            allocations = allocs
                        ) {
                            showPaymentSheet = false
                            editingPayment = null
                            preselectedPaymentPeriod = null
                        }
                    }
                )
            }
        }
    }
}
