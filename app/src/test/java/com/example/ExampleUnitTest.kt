package com.example

import com.example.data.model.BackupSnapshot
import com.example.data.model.GarmentRate
import com.example.data.model.PaymentTransaction
import com.example.data.model.PaymentType
import com.example.data.model.ProductionEntry
import com.example.data.model.UserRole
import com.example.data.model.WorkerLedgerSummary
import com.example.data.model.WorkerProfile
import com.example.data.model.Workshop
import com.example.data.remote.GoogleDriveBackupService
import com.example.ui.components.formatCurrency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
  @Test
  fun workerLedgerSummary_calculatesNetPayableAccurately() {
    val worker =
      WorkerProfile(
        id = "wk_1",
        workshopId = "ws_1",
        name = "Ramesh Tailor",
        phone = "9876543210",
        skillCategory = "Single Needle",
        email = "ramesh@example.com",
        active = true,
      )
    val summary =
      WorkerLedgerSummary(
        worker = worker,
        totalPieces = 120,
        totalEarned = 6000.0,
        totalAdvances = 1500.0,
        totalDeductions = 250.0,
        totalPaid = 2000.0,
      )
    assertEquals(2250.0, summary.netPayable, 0.001)
  }

  @Test
  fun roleAndPaymentTypeParsing_defaultsSafely() {
    assertEquals(UserRole.OWNER, UserRole.fromString("OWNER"))
    assertEquals(UserRole.SUPERVISOR, UserRole.fromString("supervisor"))
    assertEquals(UserRole.WORKER, UserRole.fromString("unknown"))

    assertEquals(PaymentType.ADVANCE, PaymentType.fromString("ADVANCE"))
    assertEquals(PaymentType.DEDUCTION, PaymentType.fromString("deduction"))
    assertEquals(PaymentType.PAYOUT, PaymentType.fromString(null))
  }

  @Test
  fun currencyFormatter_formatsPositiveAndNegativeValues() {
    assertEquals("₹1,500", formatCurrency(1500.0, "₹"))
    assertEquals("-₹250.50", formatCurrency(-250.5, "₹"))
  }

  @Test
  fun backupSnapshot_serializesWorkshopData() {
    val service = GoogleDriveBackupService()
    val snapshot =
      BackupSnapshot(
        schemaVersion = 1,
        exportedAtIso = "2026-12-10T12:00:00Z",
        workshop = Workshop(id = "ws_1", name = "A1 Stitch", currencySymbol = "₹"),
        workers = listOf(WorkerProfile(id = "wk_1", workshopId = "ws_1", name = "Ramesh")),
        garmentRates =
          listOf(GarmentRate(id = "rt_1", workshopId = "ws_1", garmentName = "Kurti", ratePerPiece = 45.0)),
        productionEntries =
          listOf(
            ProductionEntry(
              id = "pr_1",
              workshopId = "ws_1",
              workerId = "wk_1",
              workerName = "Ramesh",
              garmentRateId = "rt_1",
              garmentName = "Kurti",
              piecesCount = 20,
              unitRate = 45.0,
              totalAmount = 900.0,
              workDate = "2026-12-10",
            )
          ),
        paymentTransactions =
          listOf(
            PaymentTransaction(
              id = "pm_1",
              workshopId = "ws_1",
              workerId = "wk_1",
              workerName = "Ramesh",
              type = PaymentType.ADVANCE.name,
              amount = 300.0,
              transactionDate = "2026-12-10",
            )
          ),
      )
    val json = service.serializeSnapshot(snapshot)
    assertTrue(json.contains("A1 Stitch"))
    assertTrue(json.contains("Ramesh"))
    assertTrue(json.contains("900.0"))
  }
}
