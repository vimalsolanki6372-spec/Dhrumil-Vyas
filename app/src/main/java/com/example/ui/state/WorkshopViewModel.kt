package com.example.ui.state

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.activity.result.IntentSenderRequest
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.StitchLedgerDatabase
import com.example.data.model.BackupSnapshot
import com.example.data.model.DriveBackupFile
import com.example.data.model.GarmentRate
import com.example.data.model.PaymentMethod
import com.example.data.model.PaymentTransaction
import com.example.data.model.PaymentType
import com.example.data.model.ProductionEntry
import com.example.data.model.UserRole
import com.example.data.model.WorkerLedgerSummary
import com.example.data.model.WorkerProfile
import com.example.data.model.Workshop
import com.example.data.model.WorkshopInvite
import com.example.data.model.WorkshopMember
import com.example.data.remote.DriveAuthOutcome
import com.example.data.remote.FirebaseInitializer
import com.example.data.remote.GoogleAuthManager
import com.example.data.remote.GoogleDriveBackupService
import com.example.data.repository.WorkshopRepository
import com.google.firebase.auth.FirebaseUser
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class StitchUiState(
  val isLoadingAuth: Boolean = true,
  val isBusy: Boolean = false,
  val user: FirebaseUser? = null,
  val workshop: Workshop? = null,
  val member: WorkshopMember? = null,
  val pendingInvites: List<WorkshopInvite> = emptyList(),
  val workers: List<WorkerProfile> = emptyList(),
  val garmentRates: List<GarmentRate> = emptyList(),
  val productionEntries: List<ProductionEntry> = emptyList(),
  val paymentTransactions: List<PaymentTransaction> = emptyList(),
  val teamMembers: List<WorkshopMember> = emptyList(),
  val sentInvites: List<WorkshopInvite> = emptyList(),
  val isOnline: Boolean = true,
  val isDriveConnected: Boolean = false,
  val isDriveBusy: Boolean = false,
  val driveBackups: List<DriveBackupFile> = emptyList(),
  val pendingDriveConsentRequest: IntentSenderRequest? = null,
  val pendingDriveActionAfterConsent: String? = null, // "BACKUP" | "LIST"
  val errorMessage: String? = null,
  val statusMessage: String? = null,
) {
  val role: UserRole
    get() = UserRole.fromString(member?.role)

  val workerSummaries: List<WorkerLedgerSummary>
    get() =
      workers.map { worker ->
        val prod = productionEntries.filter { it.workerId == worker.id }
        val pays = paymentTransactions.filter { it.workerId == worker.id }
        WorkerLedgerSummary(
          worker = worker,
          totalPieces = prod.sumOf { it.piecesCount },
          totalEarned = prod.sumOf { it.totalAmount },
          totalAdvances =
            pays.filter { it.type == PaymentType.ADVANCE.name }.sumOf { it.amount },
          totalDeductions =
            pays.filter { it.type == PaymentType.DEDUCTION.name }.sumOf { it.amount },
          totalPaid = pays.filter { it.type == PaymentType.PAYOUT.name }.sumOf { it.amount },
        )
      }
}

class WorkshopViewModel(application: Application) : AndroidViewModel(application) {
  private val firebaseServices = FirebaseInitializer.getOrInit(application)
  private val db = StitchLedgerDatabase.getInstance(application)
  private val repository =
    WorkshopRepository(firebaseServices.auth, firebaseServices.firestore, db.dao())
  private val authManager =
    GoogleAuthManager(
      context = application,
      firebaseAuth = firebaseServices.auth,
      serverClientId = firebaseServices.config.oAuthClientId,
    )
  private val driveService = GoogleDriveBackupService()

  private val _uiState = MutableStateFlow(StitchUiState())
  val uiState: StateFlow<StitchUiState> = _uiState.asStateFlow()

  private var syncJobs: MutableList<Job> = mutableListOf()
  private var connectivityCallback: ConnectivityManager.NetworkCallback? = null

  init {
    observeNetworkStatus(application)
    viewModelScope.launch { repository.runStartupConnectionCheck() }
    val currentUser = firebaseServices.auth.currentUser
    if (currentUser != null) {
      refreshSession(currentUser)
    } else {
      _uiState.update { it.copy(isLoadingAuth = false) }
    }
  }

  private fun observeNetworkStatus(context: Context) {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
    val active = cm.activeNetwork
    val caps = cm.getNetworkCapabilities(active)
    val initialOnline = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    _uiState.update { it.copy(isOnline = initialOnline) }

    val callback =
      object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
          _uiState.update { it.copy(isOnline = true) }
        }

        override fun onLost(network: Network) {
          _uiState.update { it.copy(isOnline = false) }
        }
      }
    connectivityCallback = callback
    try {
      cm.registerDefaultNetworkCallback(callback)
    } catch (_: Exception) {
      // Fallback safely
    }
  }

  override fun onCleared() {
    super.onCleared()
    val cm =
      getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE)
        as? ConnectivityManager
    connectivityCallback?.let { cb ->
      try {
        cm?.unregisterNetworkCallback(cb)
      } catch (_: Exception) {}
    }
  }

  fun signInWithGoogle(activity: Activity) {
    viewModelScope.launch {
      _uiState.update { it.copy(isBusy = true, errorMessage = null) }
      val result = authManager.signInWithGoogle(activity)
      result.fold(
        onSuccess = { user -> refreshSession(user) },
        onFailure = { err ->
          _uiState.update {
            it.copy(
              isBusy = false,
              isLoadingAuth = false,
              errorMessage = err.message ?: "Google Sign-In failed.",
            )
          }
        },
      )
    }
  }

  fun refreshSession(user: FirebaseUser? = _uiState.value.user) {
    if (user == null) return
    viewModelScope.launch {
      _uiState.update { it.copy(isLoadingAuth = true, user = user, errorMessage = null) }
      try {
        val resolved = repository.resolveUserSession(user)
        _uiState.update {
          it.copy(
            isLoadingAuth = false,
            isBusy = false,
            user = user,
            workshop = resolved.workshop,
            member = resolved.member,
            pendingInvites = resolved.pendingInvites,
          )
        }
        val ws = resolved.workshop
        val mem = resolved.member
        if (ws != null && mem != null) {
          startWorkshopListeners(ws, mem)
        } else {
          stopWorkshopListeners()
        }
      } catch (e: Exception) {
        _uiState.update {
          it.copy(
            isLoadingAuth = false,
            isBusy = false,
            errorMessage = "Could not load workshop access: ${e.message}",
          )
        }
      }
    }
  }

  fun createWorkshop(name: String, currencySymbol: String) {
    val user = _uiState.value.user ?: return
    viewModelScope.launch {
      _uiState.update { it.copy(isBusy = true, errorMessage = null) }
      try {
        val resolved = repository.createWorkshop(user, name, currencySymbol)
        _uiState.update {
          it.copy(
            isBusy = false,
            workshop = resolved.workshop,
            member = resolved.member,
            pendingInvites = emptyList(),
            statusMessage = "Workshop created.",
          )
        }
        val ws = resolved.workshop
        val mem = resolved.member
        if (ws != null && mem != null) {
          startWorkshopListeners(ws, mem)
        }
      } catch (e: Exception) {
        _uiState.update { it.copy(isBusy = false, errorMessage = e.message) }
      }
    }
  }

  fun acceptInvite(invite: WorkshopInvite) {
    val user = _uiState.value.user ?: return
    viewModelScope.launch {
      _uiState.update { it.copy(isBusy = true, errorMessage = null) }
      try {
        val resolved = repository.acceptInvite(user, invite)
        _uiState.update {
          it.copy(
            isBusy = false,
            workshop = resolved.workshop,
            member = resolved.member,
            pendingInvites = emptyList(),
            statusMessage = "Joined ${invite.workshopName} as ${UserRole.fromString(invite.role).label}.",
          )
        }
        val ws = resolved.workshop
        val mem = resolved.member
        if (ws != null && mem != null) {
          startWorkshopListeners(ws, mem)
        }
      } catch (e: Exception) {
        _uiState.update { it.copy(isBusy = false, errorMessage = e.message) }
      }
    }
  }

  private fun stopWorkshopListeners() {
    syncJobs.forEach { it.cancel() }
    syncJobs.clear()
  }

  private fun startWorkshopListeners(workshop: Workshop, member: WorkshopMember) {
    stopWorkshopListeners()
    val workshopId = workshop.id

    // Seed immediately from Room offline cache
    syncJobs +=
      viewModelScope.launch {
        repository.observeCachedWorkers(workshopId).collect { list ->
          _uiState.update { state -> if (state.workers.isEmpty()) state.copy(workers = list) else state }
        }
      }
    syncJobs +=
      viewModelScope.launch {
        repository.observeCachedRates(workshopId).collect { list ->
          _uiState.update { state ->
            if (state.garmentRates.isEmpty()) state.copy(garmentRates = list) else state
          }
        }
      }
    syncJobs +=
      viewModelScope.launch {
        repository.observeCachedProduction(workshopId).collect { list ->
          _uiState.update { state ->
            if (state.productionEntries.isEmpty()) state.copy(productionEntries = list) else state
          }
        }
      }
    syncJobs +=
      viewModelScope.launch {
        repository.observeCachedPayments(workshopId).collect { list ->
          _uiState.update { state ->
            if (state.paymentTransactions.isEmpty()) state.copy(paymentTransactions = list)
            else state
          }
        }
      }

    // Attach live Firestore streams
    syncJobs +=
      viewModelScope.launch {
        repository
          .observeWorkshopLive(workshopId)
          .catch { err -> _uiState.update { it.copy(errorMessage = err.message) } }
          .collect { ws -> if (ws != null) _uiState.update { it.copy(workshop = ws) } }
      }
    syncJobs +=
      viewModelScope.launch {
        repository
          .observeWorkersLive(workshopId, member)
          .catch { err -> _uiState.update { it.copy(errorMessage = err.message) } }
          .collect { list -> _uiState.update { it.copy(workers = list) } }
      }
    syncJobs +=
      viewModelScope.launch {
        repository
          .observeGarmentRatesLive(workshopId)
          .catch { err -> _uiState.update { it.copy(errorMessage = err.message) } }
          .collect { list -> _uiState.update { it.copy(garmentRates = list) } }
      }
    syncJobs +=
      viewModelScope.launch {
        repository
          .observeProductionLive(workshopId, member)
          .catch { err -> _uiState.update { it.copy(errorMessage = err.message) } }
          .collect { list -> _uiState.update { it.copy(productionEntries = list) } }
      }
    syncJobs +=
      viewModelScope.launch {
        repository
          .observePaymentsLive(workshopId, member)
          .catch { err -> _uiState.update { it.copy(errorMessage = err.message) } }
          .collect { list -> _uiState.update { it.copy(paymentTransactions = list) } }
      }

    if (UserRole.fromString(member.role) == UserRole.OWNER) {
      syncJobs +=
        viewModelScope.launch {
          repository
            .observeMembersLive(workshopId)
            .catch { err -> _uiState.update { it.copy(errorMessage = err.message) } }
            .collect { list -> _uiState.update { it.copy(teamMembers = list) } }
        }
      syncJobs +=
        viewModelScope.launch {
          repository
            .observeInvitesLive(workshopId, workshop.ownerUid)
            .catch { err -> _uiState.update { it.copy(errorMessage = err.message) } }
            .collect { list -> _uiState.update { it.copy(sentInvites = list) } }
        }
    }
  }

  // ---------------------------------------------------------------------------
  // CRUD Actions
  // ---------------------------------------------------------------------------
  fun saveWorker(
    existing: WorkerProfile?,
    name: String,
    phone: String,
    skill: String,
    email: String,
    active: Boolean,
  ) {
    val ws = _uiState.value.workshop ?: return
    viewModelScope.launch {
      _uiState.update { it.copy(isBusy = true, errorMessage = null) }
      try {
        repository.saveWorker(ws, existing, name, phone, skill, email, active)
        _uiState.update {
          it.copy(
            isBusy = false,
            statusMessage = if (existing == null) "Worker added." else "Worker updated.",
          )
        }
      } catch (e: Exception) {
        _uiState.update { it.copy(isBusy = false, errorMessage = e.message) }
      }
    }
  }

  fun saveGarmentRate(
    existing: GarmentRate?,
    garmentName: String,
    operationLabel: String,
    ratePerPiece: Double,
    active: Boolean,
  ) {
    val ws = _uiState.value.workshop ?: return
    viewModelScope.launch {
      _uiState.update { it.copy(isBusy = true, errorMessage = null) }
      try {
        repository.saveGarmentRate(ws.id, existing, garmentName, operationLabel, ratePerPiece, active)
        _uiState.update {
          it.copy(
            isBusy = false,
            statusMessage = if (existing == null) "Garment rate added." else "Rate updated.",
          )
        }
      } catch (e: Exception) {
        _uiState.update { it.copy(isBusy = false, errorMessage = e.message) }
      }
    }
  }

  fun logProduction(
    worker: WorkerProfile,
    rate: GarmentRate,
    piecesCount: Int,
    workDate: String,
    batchNote: String,
  ) {
    val ws = _uiState.value.workshop ?: return
    val user = _uiState.value.user ?: return
    viewModelScope.launch {
      _uiState.update { it.copy(isBusy = true, errorMessage = null) }
      try {
        repository.logProductionEntry(ws.id, worker, rate, piecesCount, workDate, batchNote, user)
        _uiState.update {
          it.copy(
            isBusy = false,
            statusMessage = "Logged $piecesCount pcs for ${worker.name}.",
          )
        }
      } catch (e: Exception) {
        _uiState.update { it.copy(isBusy = false, errorMessage = e.message) }
      }
    }
  }

  fun updateProduction(
    entry: ProductionEntry,
    newPiecesCount: Int,
    newBatchNote: String,
    newWorkDate: String,
  ) {
    val ws = _uiState.value.workshop ?: return
    viewModelScope.launch {
      _uiState.update { it.copy(isBusy = true, errorMessage = null) }
      try {
        repository.updateProductionEntry(ws.id, entry, newPiecesCount, newBatchNote, newWorkDate)
        _uiState.update { it.copy(isBusy = false, statusMessage = "Production entry updated.") }
      } catch (e: Exception) {
        _uiState.update { it.copy(isBusy = false, errorMessage = e.message) }
      }
    }
  }

  fun deleteProduction(entryId: String) {
    val ws = _uiState.value.workshop ?: return
    viewModelScope.launch {
      _uiState.update { it.copy(isBusy = true, errorMessage = null) }
      try {
        repository.deleteProductionEntry(ws.id, entryId)
        _uiState.update { it.copy(isBusy = false, statusMessage = "Production entry removed.") }
      } catch (e: Exception) {
        _uiState.update { it.copy(isBusy = false, errorMessage = e.message) }
      }
    }
  }

  fun recordPayment(
    worker: WorkerProfile,
    type: PaymentType,
    amount: Double,
    method: PaymentMethod,
    note: String,
    date: String,
  ) {
    val ws = _uiState.value.workshop ?: return
    val user = _uiState.value.user ?: return
    viewModelScope.launch {
      _uiState.update { it.copy(isBusy = true, errorMessage = null) }
      try {
        repository.recordPaymentTransaction(ws.id, worker, type, amount, method, note, date, user)
        _uiState.update {
          it.copy(
            isBusy = false,
            statusMessage = "${type.label} recorded for ${worker.name}.",
          )
        }
      } catch (e: Exception) {
        _uiState.update { it.copy(isBusy = false, errorMessage = e.message) }
      }
    }
  }

  fun deletePayment(paymentId: String) {
    val ws = _uiState.value.workshop ?: return
    viewModelScope.launch {
      _uiState.update { it.copy(isBusy = true, errorMessage = null) }
      try {
        repository.deletePaymentTransaction(ws.id, paymentId)
        _uiState.update { it.copy(isBusy = false, statusMessage = "Transaction deleted.") }
      } catch (e: Exception) {
        _uiState.update { it.copy(isBusy = false, errorMessage = e.message) }
      }
    }
  }

  fun inviteTeamMember(
    email: String,
    displayName: String,
    role: UserRole,
    linkedWorkerId: String,
  ) {
    val ws = _uiState.value.workshop ?: return
    viewModelScope.launch {
      _uiState.update { it.copy(isBusy = true, errorMessage = null) }
      try {
        repository.createOrUpdateInvite(ws, email, displayName, role, linkedWorkerId)
        _uiState.update {
          it.copy(isBusy = false, statusMessage = "Invite sent for $email (${role.label}).")
        }
      } catch (e: Exception) {
        _uiState.update { it.copy(isBusy = false, errorMessage = e.message) }
      }
    }
  }

  fun toggleMemberActive(member: WorkshopMember, active: Boolean) {
    val ws = _uiState.value.workshop ?: return
    viewModelScope.launch {
      try {
        repository.toggleMemberActive(ws.id, member, active)
        _uiState.update {
          it.copy(
            statusMessage =
              if (active) "Restored access for ${member.displayName}."
              else "Revoked access for ${member.displayName}."
          )
        }
      } catch (e: Exception) {
        _uiState.update { it.copy(errorMessage = e.message) }
      }
    }
  }

  fun revokeInvite(inviteId: String) {
    viewModelScope.launch {
      try {
        repository.revokeInvite(inviteId)
        _uiState.update { it.copy(statusMessage = "Invite removed.") }
      } catch (e: Exception) {
        _uiState.update { it.copy(errorMessage = e.message) }
      }
    }
  }

  // ---------------------------------------------------------------------------
  // Manual Google Drive Backup & Restore
  // ---------------------------------------------------------------------------
  fun connectGoogleDrive(activity: Activity, afterAction: String = "LIST") {
    viewModelScope.launch {
      _uiState.update { it.copy(isDriveBusy = true, errorMessage = null) }
      val outcome = authManager.requestDriveAuthorization(activity)
      outcome.fold(
        onSuccess = { res ->
          when (res) {
            is DriveAuthOutcome.Authorized -> {
              _uiState.update { it.copy(isDriveConnected = true, isDriveBusy = false) }
              if (afterAction == "BACKUP") {
                performManualDriveBackup(res.accessToken)
              } else {
                refreshDriveBackups(res.accessToken)
              }
            }
            is DriveAuthOutcome.NeedsConsent -> {
              _uiState.update {
                it.copy(
                  isDriveBusy = false,
                  pendingDriveConsentRequest = res.intentSenderRequest,
                  pendingDriveActionAfterConsent = afterAction,
                )
              }
            }
          }
        },
        onFailure = { err ->
          _uiState.update {
            it.copy(
              isDriveBusy = false,
              errorMessage = err.message ?: "Could not connect Google Drive.",
            )
          }
        },
      )
    }
  }

  fun onDriveConsentResult(activity: Activity, data: Intent?) {
    val pendingAction = _uiState.value.pendingDriveActionAfterConsent ?: "LIST"
    _uiState.update {
      it.copy(pendingDriveConsentRequest = null, pendingDriveActionAfterConsent = null)
    }
    val res = authManager.handleDriveConsentResult(activity, data)
    res.fold(
      onSuccess = { token ->
        _uiState.update { it.copy(isDriveConnected = true) }
        if (pendingAction == "BACKUP") {
          performManualDriveBackup(token)
        } else {
          refreshDriveBackups(token)
        }
      },
      onFailure = { err ->
        _uiState.update {
          it.copy(errorMessage = err.message ?: "Google Drive permission declined.")
        }
      },
    )
  }

  fun refreshDriveBackups(explicitToken: String? = null) {
    val token = explicitToken ?: authManager.getCachedDriveToken()
    if (token.isNullOrBlank()) {
      _uiState.update { it.copy(isDriveConnected = false) }
      return
    }
    viewModelScope.launch {
      _uiState.update { it.copy(isDriveBusy = true, errorMessage = null) }
      driveService.listBackups(token).fold(
        onSuccess = { files ->
          _uiState.update {
            it.copy(isDriveBusy = false, isDriveConnected = true, driveBackups = files)
          }
        },
        onFailure = { err ->
          if (err.message?.contains("401") == true) {
            authManager.clearDriveToken()
            _uiState.update { it.copy(isDriveConnected = false) }
          }
          _uiState.update { it.copy(isDriveBusy = false, errorMessage = err.message) }
        },
      )
    }
  }

  fun triggerManualBackup(activity: Activity) {
    val token = authManager.getCachedDriveToken()
    if (token.isNullOrBlank()) {
      connectGoogleDrive(activity, afterAction = "BACKUP")
    } else {
      performManualDriveBackup(token)
    }
  }

  private fun performManualDriveBackup(token: String) {
    val state = _uiState.value
    val ws = state.workshop ?: return
    viewModelScope.launch {
      _uiState.update { it.copy(isDriveBusy = true, errorMessage = null) }
      val isoNow = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date())
      val fileStamp = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).format(Date())
      val safeWsName = ws.name.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(24)
      val fileName = "StitchLedger_${safeWsName}_$fileStamp.json"

      val snapshot = buildCurrentSnapshot(isoNow) ?: return@launch
      driveService.uploadBackup(token, fileName, snapshot).fold(
        onSuccess = { uploaded ->
          try {
            repository.updateWorkshopLastBackup(ws.id, isoNow)
          } catch (_: Exception) {
            // Backup itself succeeded
          }
          val updatedList = listOf(uploaded) + _uiState.value.driveBackups.filter { it.id != uploaded.id }
          _uiState.update {
            it.copy(
              isDriveBusy = false,
              isDriveConnected = true,
              driveBackups = updatedList,
              statusMessage = "Backed up to Google Drive ($fileName).",
            )
          }
        },
        onFailure = { err ->
          if (err.message?.contains("401") == true) {
            authManager.clearDriveToken()
            _uiState.update { it.copy(isDriveConnected = false) }
          }
          _uiState.update { it.copy(isDriveBusy = false, errorMessage = err.message) }
        },
      )
    }
  }

  fun restoreFromDriveBackup(file: DriveBackupFile) {
    val token = authManager.getCachedDriveToken()
    val ws = _uiState.value.workshop
    val user = _uiState.value.user
    if (token.isNullOrBlank() || ws == null || user == null) {
      _uiState.update { it.copy(errorMessage = "Please connect Google Drive first.") }
      return
    }
    viewModelScope.launch {
      _uiState.update { it.copy(isDriveBusy = true, errorMessage = null) }
      driveService.downloadBackup(token, file.id).fold(
        onSuccess = { snapshot ->
          try {
            repository.restoreWorkshopSnapshot(ws, snapshot, user)
            _uiState.update {
              it.copy(
                isDriveBusy = false,
                statusMessage =
                  "Restored ${snapshot.workers.size} workers, ${snapshot.productionEntries.size} production logs, and ${snapshot.paymentTransactions.size} payments.",
              )
            }
          } catch (e: Exception) {
            _uiState.update {
              it.copy(isDriveBusy = false, errorMessage = "Restore failed: ${e.message}")
            }
          }
        },
        onFailure = { err ->
          _uiState.update { it.copy(isDriveBusy = false, errorMessage = err.message) }
        },
      )
    }
  }

  fun buildCurrentSnapshotJson(): String? {
    val isoNow = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date())
    val snap = buildCurrentSnapshot(isoNow) ?: return null
    return driveService.serializeSnapshot(snap)
  }

  private fun buildCurrentSnapshot(isoNow: String): BackupSnapshot? {
    val state = _uiState.value
    val ws = state.workshop ?: return null
    return BackupSnapshot(
      schemaVersion = 1,
      exportedAtIso = isoNow,
      workshop = ws,
      workers = state.workers,
      garmentRates = state.garmentRates,
      productionEntries = state.productionEntries,
      paymentTransactions = state.paymentTransactions,
      invites = state.sentInvites,
    )
  }

  fun signOut() {
    viewModelScope.launch {
      stopWorkshopListeners()
      authManager.signOut()
      _uiState.value = StitchUiState(isLoadingAuth = false, isOnline = _uiState.value.isOnline)
    }
  }

  fun clearMessages() {
    _uiState.update { it.copy(errorMessage = null, statusMessage = null) }
  }
}
