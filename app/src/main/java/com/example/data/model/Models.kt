package com.example.data.model

import com.squareup.moshi.JsonClass

enum class UserRole(val label: String) {
  OWNER("Owner"),
  SUPERVISOR("Supervisor"),
  WORKER("Worker (View-Only)");

  companion object {
    fun fromString(value: String?): UserRole =
      entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: WORKER
  }
}

enum class PaymentType(val label: String) {
  ADVANCE("Advance"),
  DEDUCTION("Deduction"),
  PAYOUT("Payout");

  companion object {
    fun fromString(value: String?): PaymentType =
      entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: PAYOUT
  }
}

enum class PaymentMethod(val label: String) {
  CASH("Cash"),
  UPI("UPI"),
  BANK("Bank");

  companion object {
    fun fromString(value: String?): PaymentMethod =
      entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: CASH
  }
}

@JsonClass(generateAdapter = true)
data class FirebaseAppletConfig(
  val projectId: String = "",
  val appId: String = "",
  val apiKey: String = "",
  val authDomain: String = "",
  val firestoreDatabaseId: String = "",
  val storageBucket: String = "",
  val messagingSenderId: String = "",
  val measurementId: String = "",
  val oAuthClientId: String = "",
  val recaptchaSiteKey: String = "",
)

@JsonClass(generateAdapter = true)
data class Workshop(
  val id: String = "",
  val name: String = "",
  val currencySymbol: String = "₹",
  val ownerUid: String = "",
  val ownerEmail: String = "",
  val inviteCode: String = "",
  val lastBackupIso: String = "",
  val updatedAtMillis: Long = 0L,
)

@JsonClass(generateAdapter = true)
data class WorkshopMember(
  val uid: String = "",
  val workshopId: String = "",
  val email: String = "",
  val displayName: String = "",
  val role: String = UserRole.WORKER.name,
  val linkedWorkerId: String = "",
  val inviteId: String = "",
  val active: Boolean = true,
)

@JsonClass(generateAdapter = true)
data class WorkshopInvite(
  val id: String = "",
  val workshopId: String = "",
  val workshopName: String = "",
  val ownerUid: String = "",
  val email: String = "",
  val displayName: String = "",
  val role: String = UserRole.SUPERVISOR.name,
  val linkedWorkerId: String = "",
  val active: Boolean = true,
)

@JsonClass(generateAdapter = true)
data class WorkerProfile(
  val id: String = "",
  val workshopId: String = "",
  val name: String = "",
  val phone: String = "",
  val skillCategory: String = "Single Needle",
  val email: String = "",
  val active: Boolean = true,
)

@JsonClass(generateAdapter = true)
data class GarmentRate(
  val id: String = "",
  val workshopId: String = "",
  val garmentName: String = "",
  val operationLabel: String = "Full Stitching",
  val ratePerPiece: Double = 0.0,
  val active: Boolean = true,
)

@JsonClass(generateAdapter = true)
data class ProductionEntry(
  val id: String = "",
  val workshopId: String = "",
  val workerId: String = "",
  val workerName: String = "",
  val garmentRateId: String = "",
  val garmentName: String = "",
  val piecesCount: Int = 0,
  val unitRate: Double = 0.0,
  val totalAmount: Double = 0.0,
  val batchNote: String = "",
  val workDate: String = "",
  val loggedByUid: String = "",
  val loggedByName: String = "",
  val createdAtMillis: Long = 0L,
)

@JsonClass(generateAdapter = true)
data class PaymentTransaction(
  val id: String = "",
  val workshopId: String = "",
  val workerId: String = "",
  val workerName: String = "",
  val type: String = PaymentType.PAYOUT.name,
  val amount: Double = 0.0,
  val paymentMethod: String = PaymentMethod.CASH.name,
  val note: String = "",
  val transactionDate: String = "",
  val recordedByUid: String = "",
  val recordedByName: String = "",
  val createdAtMillis: Long = 0L,
)

data class WorkerLedgerSummary(
  val worker: WorkerProfile,
  val totalPieces: Int,
  val totalEarned: Double,
  val totalAdvances: Double,
  val totalDeductions: Double,
  val totalPaid: Double,
) {
  val netPayable: Double
    get() = totalEarned - totalAdvances - totalDeductions - totalPaid
}

@JsonClass(generateAdapter = true)
data class DriveBackupFile(
  val id: String = "",
  val name: String = "",
  val modifiedTime: String = "",
  val size: String = "",
)

@JsonClass(generateAdapter = true)
data class DriveFileListResponse(
  val files: List<DriveBackupFile> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class BackupSnapshot(
  val schemaVersion: Int = 1,
  val exportedAtIso: String = "",
  val workshop: Workshop,
  val workers: List<WorkerProfile> = emptyList(),
  val garmentRates: List<GarmentRate> = emptyList(),
  val productionEntries: List<ProductionEntry> = emptyList(),
  val paymentTransactions: List<PaymentTransaction> = emptyList(),
  val invites: List<WorkshopInvite> = emptyList(),
)
