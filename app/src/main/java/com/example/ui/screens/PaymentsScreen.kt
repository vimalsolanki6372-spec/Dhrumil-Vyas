package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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

private enum class PaymentFilter(val label: String) {
  ALL("All"),
  ADVANCES("Advances"),
  DEDUCTIONS("Deductions"),
  PAYOUTS("Payouts"),
}

@Composable
fun PaymentsScreen(
  summaries: List<WorkerLedgerSummary>,
  transactions: List<PaymentTransaction>,
  currencySymbol: String,
  role: UserRole,
  onOpenRecordPayment: () -> Unit,
  onDeletePayment: (String) -> Unit,
) {
  var filter by remember { mutableStateOf(PaymentFilter.ALL) }
  var pendingDelete by remember { mutableStateOf<PaymentTransaction?>(null) }

  val dark = isSystemInDarkTheme()
  val earnedColor = if (dark) SemanticEarnedDark else SemanticEarnedLight
  val advanceColor = if (dark) SemanticAdvanceDark else SemanticAdvanceLight
  val deductionColor = if (dark) SemanticDeductionDark else SemanticDeductionLight

  val totalNetDue = remember(summaries) { summaries.sumOf { it.netPayable.coerceAtLeast(0.0) } }
  val totalAdvancesOut = remember(summaries) { summaries.sumOf { it.totalAdvances } }
  val totalSettled = remember(summaries) { summaries.sumOf { it.totalPaid } }

  val filteredTx =
    remember(transactions, filter) {
      when (filter) {
        PaymentFilter.ALL -> transactions
        PaymentFilter.ADVANCES -> transactions.filter { it.type == PaymentType.ADVANCE.name }
        PaymentFilter.DEDUCTIONS -> transactions.filter { it.type == PaymentType.DEDUCTION.name }
        PaymentFilter.PAYOUTS -> transactions.filter { it.type == PaymentType.PAYOUT.name }
      }
    }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        LedgerMetricCard(
          label = "Total Payable Due",
          value = formatCurrency(totalNetDue, currencySymbol),
          supporting = "Settled ${formatCurrency(totalSettled, currencySymbol)}",
          valueColor = earnedColor,
          modifier = Modifier.weight(1f),
        )
        LedgerMetricCard(
          label = "Advances Given",
          value = formatCurrency(totalAdvancesOut, currencySymbol),
          supporting = "${transactions.size} transactions",
          valueColor = advanceColor,
          modifier = Modifier.weight(1f),
        )
      }
    }

    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          PaymentFilter.entries.forEach { pf ->
            FilterChip(
              selected = filter == pf,
              onClick = { filter = pf },
              label = { Text(pf.label, maxLines = 1, softWrap = false) },
              modifier = Modifier.heightIn(min = 44.dp),
            )
          }
        }
      }
    }

    if (role == UserRole.OWNER && summaries.isNotEmpty()) {
      item {
        Button(
          onClick = onOpenRecordPayment,
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
          shape = RoundedCornerShape(12.dp),
        ) {
          Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
          Text("Record Advance, Deduction or Payout", maxLines = 1, softWrap = false)
        }
      }
    }

    if (filteredTx.isEmpty()) {
      item {
        EmptyStateCard(
          icon = Icons.Outlined.AccountBalanceWallet,
          title = "No Payment Records",
          description =
            "Record cash advances, fabric deductions, or wage settlements for your job workers.",
          actionLabel = if (role == UserRole.OWNER && summaries.isNotEmpty()) "Record Payment" else null,
          onAction = if (role == UserRole.OWNER && summaries.isNotEmpty()) onOpenRecordPayment else null,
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
            filteredTx.forEachIndexed { idx, tx ->
              if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline)
              val type = PaymentType.fromString(tx.type)
              val method = PaymentMethod.fromString(tx.paymentMethod)
              val color =
                when (type) {
                  PaymentType.ADVANCE -> advanceColor
                  PaymentType.DEDUCTION -> deductionColor
                  PaymentType.PAYOUT -> earnedColor
                }
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                  Text(tx.workerName, style = MaterialTheme.typography.titleMedium)
                  Text(
                    text = "${type.label} · ${method.label} · ${tx.transactionDate}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  if (tx.note.isNotBlank()) {
                    Text(
                      text = tx.note,
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                  TabularAmountText(
                    text = formatCurrency(tx.amount, currencySymbol),
                    color = color,
                    fontSize = 15.sp,
                  )
                  if (role == UserRole.OWNER) {
                    IconButton(
                      onClick = { pendingDelete = tx },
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

  pendingDelete?.let { tx ->
    ConfirmActionDialog(
      title = "Delete Transaction?",
      message =
        "Remove ${PaymentType.fromString(tx.type).label} of ${formatCurrency(tx.amount, currencySymbol)} for ${tx.workerName}?",
      confirmLabel = "Delete",
      isDestructive = true,
      onConfirm = {
        onDeletePayment(tx.id)
        pendingDelete = null
      },
      onDismiss = { pendingDelete = null },
    )
  }
}
