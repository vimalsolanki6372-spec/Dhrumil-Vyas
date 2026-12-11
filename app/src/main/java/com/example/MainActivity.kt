package com.example

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import com.example.data.model.GarmentRate
import com.example.data.model.PaymentType
import com.example.data.model.ProductionEntry
import com.example.data.model.UserRole
import com.example.data.model.WorkerProfile
import com.example.ui.components.AccountInfoDialog
import com.example.ui.components.AddEditGarmentRateSheet
import com.example.ui.components.AddEditWorkerSheet
import com.example.ui.components.InviteMemberSheet
import com.example.ui.components.LogProductionSheet
import com.example.ui.components.RecordPaymentSheet
import com.example.ui.components.StitchTopBar
import com.example.ui.screens.BackupAndTeamScreen
import com.example.ui.screens.PaymentsScreen
import com.example.ui.screens.SignInScreen
import com.example.ui.screens.TodayProductionScreen
import com.example.ui.screens.WorkerAccountScreen
import com.example.ui.screens.WorkerDetailScreen
import com.example.ui.screens.WorkerEarningsScreen
import com.example.ui.screens.WorkerMyWorkScreen
import com.example.ui.screens.WorkersRosterScreen
import com.example.ui.screens.WorkshopOnboardingScreen
import com.example.ui.state.StitchUiState
import com.example.ui.state.WorkshopViewModel
import com.example.ui.theme.StitchLedgerTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class AppTab(val label: String, val icon: ImageVector) {
  TODAY("Today", Icons.Outlined.Today),
  WORKERS("Workers", Icons.Outlined.Group),
  PAYMENTS("Payments", Icons.Outlined.AccountBalanceWallet),
  BACKUP("Backup", Icons.Outlined.Backup),
  MY_WORK("My Work", Icons.Outlined.Checkroom),
  EARNINGS("Earnings", Icons.Outlined.AccountBalanceWallet),
  ACCOUNT("Account", Icons.Outlined.Person),
}

class MainActivity : ComponentActivity() {
  private val viewModel: WorkshopViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      StitchLedgerTheme {
        StitchLedgerApp(viewModel = viewModel)
      }
    }
  }
}

@Composable
fun StitchLedgerApp(viewModel: WorkshopViewModel) {
  val uiState by viewModel.uiState.collectAsState()
  val context = LocalContext.current
  val activity = context as Activity
  val snackbarHostState = remember { SnackbarHostState() }

  val driveConsentLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { res ->
      viewModel.onDriveConsentResult(activity, res.data)
    }

  val exportJsonLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
      if (uri != null) {
        val json = viewModel.buildCurrentSnapshotJson()
        if (json != null) {
          try {
            context.contentResolver.openOutputStream(uri)?.use { out ->
              out.write(json.toByteArray(Charsets.UTF_8))
            }
          } catch (_: Exception) {
          }
        }
      }
    }

  LaunchedEffect(uiState.pendingDriveConsentRequest) {
    val req = uiState.pendingDriveConsentRequest
    if (req != null) {
      driveConsentLauncher.launch(req)
    }
  }

  LaunchedEffect(uiState.statusMessage, uiState.errorMessage) {
    val msg = uiState.errorMessage ?: uiState.statusMessage
    if (!msg.isNullOrBlank()) {
      snackbarHostState.showSnackbar(msg)
      viewModel.clearMessages()
    }
  }

  when {
    uiState.isLoadingAuth -> {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
        ) {
          CircularProgressIndicator()
        }
      }
    }

    uiState.user == null -> {
      Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
          SignInScreen(
            isBusy = uiState.isBusy,
            errorMessage = uiState.errorMessage,
            onSignInClick = { viewModel.signInWithGoogle(activity) },
          )
        }
      }
    }

    uiState.workshop == null || uiState.member == null -> {
      Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
          WorkshopOnboardingScreen(
            user = uiState.user!!,
            pendingInvites = uiState.pendingInvites,
            isBusy = uiState.isBusy,
            errorMessage = uiState.errorMessage,
            onAcceptInvite = { invite -> viewModel.acceptInvite(invite) },
            onCreateWorkshop = { name, currency -> viewModel.createWorkshop(name, currency) },
            onRefreshInvites = { viewModel.refreshSession() },
            onSignOut = { viewModel.signOut() },
          )
        }
      }
    }

    else -> {
      AuthenticatedWorkspace(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        viewModel = viewModel,
        activity = activity,
        onExportLocalJson = {
          val stamp = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).format(Date())
          exportJsonLauncher.launch("StitchLedger_Backup_$stamp.json")
        },
      )
    }
  }
}

@Composable
private fun AuthenticatedWorkspace(
  uiState: StitchUiState,
  snackbarHostState: SnackbarHostState,
  viewModel: WorkshopViewModel,
  activity: Activity,
  onExportLocalJson: () -> Unit,
) {
  val workshop = uiState.workshop!!
  val member = uiState.member!!
  val role = uiState.role

  val availableTabs =
    remember(role) {
      when (role) {
        UserRole.OWNER -> listOf(AppTab.TODAY, AppTab.WORKERS, AppTab.PAYMENTS, AppTab.BACKUP)
        UserRole.SUPERVISOR -> listOf(AppTab.TODAY, AppTab.WORKERS)
        UserRole.WORKER -> listOf(AppTab.MY_WORK, AppTab.EARNINGS, AppTab.ACCOUNT)
      }
    }

  var activeTab by remember(role) { mutableStateOf(availableTabs.first()) }
  var selectedWorkerDetailId by remember { mutableStateOf<String?>(null) }

  // Sheet & Dialog States
  var showLogSheet by remember { mutableStateOf(false) }
  var editingProduction by remember { mutableStateOf<ProductionEntry?>(null) }
  var preselectedWorkerIdForLog by remember { mutableStateOf<String?>(null) }

  var showWorkerSheet by remember { mutableStateOf(false) }
  var editingWorker by remember { mutableStateOf<WorkerProfile?>(null) }

  var showRateSheet by remember { mutableStateOf(false) }
  var editingRate by remember { mutableStateOf<GarmentRate?>(null) }

  var showPaymentSheet by remember { mutableStateOf(false) }
  var paymentPreselectedWorker by remember { mutableStateOf<WorkerProfile?>(null) }
  var paymentInitialType by remember { mutableStateOf(PaymentType.PAYOUT) }
  var paymentSuggestedNet by remember { mutableStateOf<Double?>(null) }

  var showInviteSheet by remember { mutableStateOf(false) }
  var showAccountDialog by remember { mutableStateOf(false) }

  val detailSummary =
    remember(selectedWorkerDetailId, uiState.workerSummaries) {
      uiState.workerSummaries.firstOrNull { it.worker.id == selectedWorkerDetailId }
    }

  Scaffold(
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      StitchTopBar(
        title = if (detailSummary != null) detailSummary.worker.name else workshop.name,
        role = role,
        isOnline = uiState.isOnline,
        showBack = detailSummary != null,
        onBack = { selectedWorkerDetailId = null },
        onAccountClick = { showAccountDialog = true },
      )
    },
    bottomBar = {
      if (detailSummary == null) {
        NavigationBar {
          availableTabs.forEach { tab ->
            NavigationBarItem(
              selected = activeTab == tab,
              onClick = { activeTab = tab },
              icon = { Icon(tab.icon, contentDescription = tab.label) },
              label = { Text(tab.label, maxLines = 1, softWrap = false) },
            )
          }
        }
      }
    },
    floatingActionButton = {
      if (
        detailSummary == null &&
          activeTab == AppTab.TODAY &&
          (role == UserRole.OWNER || role == UserRole.SUPERVISOR) &&
          uiState.workers.any { it.active } &&
          uiState.garmentRates.any { it.active }
      ) {
        ExtendedFloatingActionButton(
          onClick = {
            editingProduction = null
            preselectedWorkerIdForLog = null
            showLogSheet = true
          },
          containerColor = MaterialTheme.colorScheme.primary,
          contentColor = MaterialTheme.colorScheme.onPrimary,
          icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
          text = { Text("Log Work", maxLines = 1, softWrap = false) },
        )
      }
    },
  ) { innerPadding ->
    Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
      if (detailSummary != null && role != UserRole.WORKER) {
        WorkerDetailScreen(
          summary = detailSummary,
          productionEntries = uiState.productionEntries,
          payments = uiState.paymentTransactions,
          currencySymbol = workshop.currencySymbol,
          role = role,
          onLogProductionForWorker = {
            editingProduction = null
            preselectedWorkerIdForLog = detailSummary.worker.id
            showLogSheet = true
          },
          onGiveAdvance = {
            paymentPreselectedWorker = detailSummary.worker
            paymentInitialType = PaymentType.ADVANCE
            paymentSuggestedNet = null
            showPaymentSheet = true
          },
          onSettlePayout = {
            paymentPreselectedWorker = detailSummary.worker
            paymentInitialType = PaymentType.PAYOUT
            paymentSuggestedNet = detailSummary.netPayable
            showPaymentSheet = true
          },
          onDeletePayment = { id -> viewModel.deletePayment(id) },
        )
      } else {
        when (activeTab) {
          AppTab.TODAY ->
            TodayProductionScreen(
              entries = uiState.productionEntries,
              workers = uiState.workers,
              rates = uiState.garmentRates,
              currencySymbol = workshop.currencySymbol,
              role = role,
              currentUid = uiState.user?.uid.orEmpty(),
              onOpenLogSheet = {
                editingProduction = null
                preselectedWorkerIdForLog = null
                showLogSheet = true
              },
              onEditEntry = { entry ->
                editingProduction = entry
                showLogSheet = true
              },
              onDeleteEntry = { entryId -> viewModel.deleteProduction(entryId) },
              onOpenWorkersTab = { activeTab = AppTab.WORKERS },
              onOpenRatesSheet = {
                editingRate = null
                showRateSheet = true
              },
            )

          AppTab.WORKERS ->
            WorkersRosterScreen(
              summaries = uiState.workerSummaries,
              rates = uiState.garmentRates,
              currencySymbol = workshop.currencySymbol,
              role = role,
              onWorkerClick = { worker -> selectedWorkerDetailId = worker.id },
              onAddWorker = {
                editingWorker = null
                showWorkerSheet = true
              },
              onEditWorker = { worker ->
                editingWorker = worker
                showWorkerSheet = true
              },
              onAddRate = {
                editingRate = null
                showRateSheet = true
              },
              onEditRate = { rate ->
                editingRate = rate
                showRateSheet = true
              },
            )

          AppTab.PAYMENTS ->
            PaymentsScreen(
              summaries = uiState.workerSummaries,
              transactions = uiState.paymentTransactions,
              currencySymbol = workshop.currencySymbol,
              role = role,
              onOpenRecordPayment = {
                paymentPreselectedWorker = null
                paymentInitialType = PaymentType.PAYOUT
                paymentSuggestedNet = null
                showPaymentSheet = true
              },
              onDeletePayment = { id -> viewModel.deletePayment(id) },
            )

          AppTab.BACKUP ->
            BackupAndTeamScreen(
              workshop = workshop,
              workersCount = uiState.workers.size,
              ratesCount = uiState.garmentRates.size,
              productionCount = uiState.productionEntries.size,
              paymentsCount = uiState.paymentTransactions.size,
              teamMembers = uiState.teamMembers,
              sentInvites = uiState.sentInvites,
              isDriveConnected = uiState.isDriveConnected,
              isDriveBusy = uiState.isDriveBusy,
              driveBackups = uiState.driveBackups,
              onConnectDrive = { viewModel.connectGoogleDrive(activity, afterAction = "LIST") },
              onManualBackup = { viewModel.triggerManualBackup(activity) },
              onRefreshBackups = { viewModel.refreshDriveBackups() },
              onRestoreBackup = { file -> viewModel.restoreFromDriveBackup(file) },
              onExportLocalJson = onExportLocalJson,
              onOpenInviteSheet = { showInviteSheet = true },
              onToggleMemberActive = { mem, active -> viewModel.toggleMemberActive(mem, active) },
              onRevokeInvite = { id -> viewModel.revokeInvite(id) },
            )

          AppTab.MY_WORK ->
            WorkerMyWorkScreen(
              worker = uiState.workers.firstOrNull(),
              entries = uiState.productionEntries,
              currencySymbol = workshop.currencySymbol,
            )

          AppTab.EARNINGS ->
            WorkerEarningsScreen(
              entries = uiState.productionEntries,
              payments = uiState.paymentTransactions,
              currencySymbol = workshop.currencySymbol,
            )

          AppTab.ACCOUNT ->
            WorkerAccountScreen(
              workshop = workshop,
              member = member,
              worker = uiState.workers.firstOrNull(),
              onSignOut = { viewModel.signOut() },
            )
        }
      }
    }
  }

  if (showLogSheet) {
    LogProductionSheet(
      workers = uiState.workers,
      rates = uiState.garmentRates,
      currencySymbol = workshop.currencySymbol,
      editingEntry = editingProduction,
      preselectedWorkerId = preselectedWorkerIdForLog,
      onSaveNew = { worker, rate, pieces, date, note ->
        viewModel.logProduction(worker, rate, pieces, date, note)
        showLogSheet = false
      },
      onSaveEdit = { entry, pieces, note, date ->
        viewModel.updateProduction(entry, pieces, note, date)
        showLogSheet = false
      },
      onDismiss = { showLogSheet = false },
    )
  }

  if (showWorkerSheet) {
    AddEditWorkerSheet(
      existing = editingWorker,
      onSave = { name, phone, skill, email, active ->
        viewModel.saveWorker(editingWorker, name, phone, skill, email, active)
        showWorkerSheet = false
      },
      onDismiss = { showWorkerSheet = false },
    )
  }

  if (showRateSheet) {
    AddEditGarmentRateSheet(
      existing = editingRate,
      currencySymbol = workshop.currencySymbol,
      onSave = { garmentName, operation, rate, active ->
        viewModel.saveGarmentRate(editingRate, garmentName, operation, rate, active)
        showRateSheet = false
      },
      onDismiss = { showRateSheet = false },
    )
  }

  if (showPaymentSheet) {
    RecordPaymentSheet(
      workers = uiState.workers,
      preselectedWorker = paymentPreselectedWorker,
      initialType = paymentInitialType,
      suggestedNetPayable = paymentSuggestedNet,
      currencySymbol = workshop.currencySymbol,
      onConfirmSubmit = { worker, type, amount, method, note, date ->
        viewModel.recordPayment(worker, type, amount, method, note, date)
        showPaymentSheet = false
      },
      onDismiss = { showPaymentSheet = false },
    )
  }

  if (showInviteSheet) {
    InviteMemberSheet(
      workers = uiState.workers,
      onInvite = { email, name, inviteRole, linkedWorkerId ->
        viewModel.inviteTeamMember(email, name, inviteRole, linkedWorkerId)
        showInviteSheet = false
      },
      onDismiss = { showInviteSheet = false },
    )
  }

  if (showAccountDialog) {
    AccountInfoDialog(
      displayName = member.displayName,
      email = member.email,
      workshopName = workshop.name,
      role = role,
      inviteCode = workshop.inviteCode,
      onSignOut = {
        showAccountDialog = false
        viewModel.signOut()
      },
      onDismiss = { showAccountDialog = false },
    )
  }
}
