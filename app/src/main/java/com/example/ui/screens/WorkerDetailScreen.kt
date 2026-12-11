package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.PaymentMethod
import com.example.data.model.PaymentTransaction
import com.example.data.model.PaymentType
import com.example.data.model.ProductionEntry
import com.example.data.model.UserRole
import com.example.data.model.WorkerLedgerSummary
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.LedgerMetricCard
import com.example.ui.components.TabularAmountText
import com.example.ui.components.formatCurrency
import com.example.ui.theme.SemanticAdvanceDark
import com.example.ui.theme.SemanticAdvanceLight
import com.example.ui.theme.SemanticDeductionDark
import com.example.ui.theme.SemanticDeductionLight
import com.example.ui.theme.SemanticEarnedDark
import com.example.ui.theme.SemanticEarnedLight

private enum class WorkerDetailTab(val label: String) {
  PRODUCTION("Production"),
  ADVANCES("Advances & Deductions"),
  PAYOUTS("Payouts"),
}

@Composable
fun WorkerDetailScreen(
  summary: WorkerLedgerSummary,
  productionEntries: List<ProductionEntry>,
  payments: List<PaymentTransaction>,
  currencySymbol: String,
  role: UserRole,
  onLogProductionForWorker: () -> Unit,
  onGiveAdvance: () -> Unit,
  onSettlePayout: () -> Unit,
  onDeletePayment: (String) -> Unit,
) {
  var selectedTab by remember { mutableStateOf(WorkerDetailTab.PRODUCTION) }
  var pendingDeletePayment by remember { mutableStateOf<PaymentTransaction?>(null) }

  val dark = isSystemInDarkTheme()
  val earnedColor = if (dark) SemanticEarnedDark else SemanticEarnedLight
  val advanceColor = if (dark) SemanticAdvanceDark else SemanticAdvanceLight
  val deductionColor = if (dark) SemanticDeductionDark else SemanticDeductionLight

  val workerProd = remember(productionEntries, summary.worker.id) {
    productionEntries.filter { it.workerId == summary.worker.id }
  }
  val workerAdvances = remember(payments, summary.worker.id) {
    payments.filter {
      it.workerId == summary.worker.id &&
        (it.type == PaymentType.ADVANCE.name || it.type == PaymentType.DEDUCTION.name)
    }
  }
  val workerPayouts = remember(payments, summary.worker.id) {
    payments.filter { it.workerId == summary.worker.id && it.type == PaymentType.PAYOUT.name }
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 36.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Column {
        Text(text = summary.worker.name, style = MaterialTheme.typography.headlineSmall)
        val phonePart = if (summary.worker.phone.isNotBlank()) " · ${summary.worker.phone}" else ""
        Text(
          text = "${summary.worker.skillCategory}$phonePart · ${summary.totalPieces} pcs",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        LedgerMetricCard(
          label = "Net Payable Balance",
          value = formatCurrency(summary.netPayable, currencySymbol),
          supporting =
            "Earned ${formatCurrency(summary.totalEarned, currencySymbol)} − Paid ${formatCurrency(summary.totalPaid, currencySymbol)}",
          valueColor = if (summary.netPayable >= 0) earnedColor else deductionColor,
          modifier = Modifier.weight(1f),
        )
      }
    }

    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        LedgerMetricCard(
          label = "Advances",
          value = formatCurrency(summary.totalAdvances, currencySymbol),
          valueColor = advanceColor,
          modifier = Modifier.weight(1f),
        )
        LedgerMetricCard(
          label = "Deductions",
          value = formatCurrency(summary.totalDeductions, currencySymbol),
          valueColor = deductionColor,
          modifier = Modifier.weight(1f),
        )
      }
    }

    if (role == UserRole.OWNER || role == UserRole.SUPERVISOR) {
      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedButton(
            onClick = onLogProductionForWorker,
            modifier = Modifier.weight(1f).heightIn(min = 46.dp),
            shape = RoundedCornerShape(10.dp),
          ) {
            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Text("Log Work", maxLines = 1, softWrap = false)
          }
          if (role == UserRole.OWNER) {
            OutlinedButton(
              onClick = onGiveAdvance,
              modifier = Modifier.weight(1f).heightIn(min = 46.dp),
              shape = RoundedCornerShape(10.dp),
            ) {
              Text("Advance", maxLines = 1, softWrap = false)
            }
            Button(
              onClick = onSettlePayout,
              modifier = Modifier.weight(1f).heightIn(min = 46.dp),
              shape = RoundedCornerShape(10.dp),
            ) {
              Text("Settle", maxLines = 1, softWrap = false)
            }
          }
        }
      }
    }

    item {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WorkerDetailTab.entries.forEach { tab ->
          FilterChip(
            selected = selectedTab == tab,
            onClick = { selectedTab = tab },
            label = { Text(tab.label, maxLines = 1, softWrap = false) },
            modifier = Modifier.heightIn(min = 44.dp),
          )
        }
      }
    }

    when (selectedTab) {
      WorkerDetailTab.PRODUCTION -> {
        if (workerProd.isEmpty()) {
          item {
            EmptyStateCard(
              icon = Icons.Outlined.Add,
              title = "No Production History",
              description = "Completed stitching entries for ${summary.worker.name} will appear here.",
            )
          }
        } else {
          item {
            Surface(
              modifier = Modifier.fillMaxWidth(),
              shape = RoundedCornerShape(16.dp),
              color = MaterialTheme.colorScheme.surface,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
              Column {
                workerProd.forEachIndexed { idx, entry ->
                  if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                  Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                      Text(entry.garmentName, style = MaterialTheme.typography.titleMedium)
                      Text(
                        text =
                          "${entry.piecesCount} pcs × ${formatCurrency(entry.unitRate, currencySymbol)} · ${entry.workDate}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                      if (entry.batchNote.isNotBlank()) {
                        Text(
                          text = entry.batchNote,
                          style = MaterialTheme.typography.labelSmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                      }
                    }
                    TabularAmountText(
                      text = formatCurrency(entry.totalAmount, currencySymbol),
                      color = earnedColor,
                      fontSize = 15.sp,
                    )
                  }
                }
              }
            }
          }
        }
      }

      WorkerDetailTab.ADVANCES,
      WorkerDetailTab.PAYOUTS -> {
        val list = if (selectedTab == WorkerDetailTab.ADVANCES) workerAdvances else workerPayouts
        if (list.isEmpty()) {
          item {
            EmptyStateCard(
              icon = Icons.Outlined.AccountBalanceWallet,
              title =
                if (selectedTab == WorkerDetailTab.ADVANCES) "No Advances or Deductions"
                else "No Payouts Recorded",
              description = "Recorded transactions for ${summary.worker.name} will show here.",
            )
          }
        } else {
          item {
            Surface(
              modifier = Modifier.fillMaxWidth(),
              shape = RoundedCornerShape(16.dp),
              color = MaterialTheme.colorScheme.surface,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
              Column {
                list.forEachIndexed { idx, tx ->
                  if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                  val type = PaymentType.fromString(tx.type)
                  val color =
                    when (type) {
                      PaymentType.ADVANCE -> advanceColor
                      PaymentType.DEDUCTION -> deductionColor
                      PaymentType.PAYOUT -> earnedColor
                    }
                  Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                      Text(
                        text = "${type.label} · ${PaymentMethod.fromString(tx.paymentMethod).label}",
                        style = MaterialTheme.typography.titleMedium,
                      )
                      Text(
                        text =
                          "${tx.transactionDate}${if (tx.note.isNotBlank()) " · ${tx.note}" else ""}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                      TabularAmountText(
                        text = formatCurrency(tx.amount, currencySymbol),
                        color = color,
                        fontSize = 15.sp,
                      )
                      if (role == UserRole.OWNER) {
                        IconButton(
                          onClick = { pendingDeletePayment = tx },
                          modifier = Modifier.size(44.dp),
                        ) {
                          Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Delete transaction",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                          )
                        }
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }

  pendingDeletePayment?.let { tx ->
    ConfirmActionDialog(
      title = "Delete Transaction?",
      message =
        "Remove ${PaymentType.fromString(tx.type).label} of ${formatCurrency(tx.amount, currencySymbol)} for ${tx.workerName}?",
      confirmLabel = "Delete",
      isDestructive = true,
      onConfirm = {
        onDeletePayment(tx.id)
        pendingDeletePayment = null
      },
      onDismiss = { pendingDeletePayment = null },
    )
  }
}
