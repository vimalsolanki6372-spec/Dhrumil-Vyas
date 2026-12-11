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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.PaymentMethod
import com.example.data.model.PaymentTransaction
import com.example.data.model.PaymentType
import com.example.data.model.ProductionEntry
import com.example.data.model.WorkerProfile
import com.example.data.model.Workshop
import com.example.data.model.WorkshopMember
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

@Composable
fun WorkerMyWorkScreen(
  worker: WorkerProfile?,
  entries: List<ProductionEntry>,
  currencySymbol: String,
) {
  val dark = isSystemInDarkTheme()
  val earnedColor = if (dark) SemanticEarnedDark else SemanticEarnedLight

  val totalPieces = remember(entries) { entries.sumOf { it.piecesCount } }
  val totalEarned = remember(entries) { entries.sumOf { it.totalAmount } }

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
          label = "My Total Pieces",
          value = "$totalPieces pcs",
          supporting = worker?.skillCategory ?: "View-Only Ledger",
          modifier = Modifier.weight(1f),
        )
        LedgerMetricCard(
          label = "Total Earned",
          value = formatCurrency(totalEarned, currencySymbol),
          supporting = "${entries.size} entries",
          valueColor = earnedColor,
          modifier = Modifier.weight(1f),
        )
      }
    }

    if (entries.isEmpty()) {
      item {
        EmptyStateCard(
          icon = Icons.Outlined.Checkroom,
          title = "No Stitching Entries Yet",
          description = "Your daily piece-rate entries logged by the supervisor or owner will appear here.",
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
            entries.forEachIndexed { idx, entry ->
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
}

@Composable
fun WorkerEarningsScreen(
  entries: List<ProductionEntry>,
  payments: List<PaymentTransaction>,
  currencySymbol: String,
) {
  val dark = isSystemInDarkTheme()
  val earnedColor = if (dark) SemanticEarnedDark else SemanticEarnedLight
  val advanceColor = if (dark) SemanticAdvanceDark else SemanticAdvanceLight
  val deductionColor = if (dark) SemanticDeductionDark else SemanticDeductionLight

  val totalEarned = remember(entries) { entries.sumOf { it.totalAmount } }
  val totalAdvances = remember(payments) {
    payments.filter { it.type == PaymentType.ADVANCE.name }.sumOf { it.amount }
  }
  val totalDeductions = remember(payments) {
    payments.filter { it.type == PaymentType.DEDUCTION.name }.sumOf { it.amount }
  }
  val totalPaid = remember(payments) {
    payments.filter { it.type == PaymentType.PAYOUT.name }.sumOf { it.amount }
  }
  val netDue = totalEarned - totalAdvances - totalDeductions - totalPaid

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      LedgerMetricCard(
        label = "My Net Payable Balance",
        value = formatCurrency(netDue, currencySymbol),
        supporting =
          "Earned ${formatCurrency(totalEarned, currencySymbol)} − Paid ${formatCurrency(totalPaid, currencySymbol)}",
        valueColor = if (netDue >= 0) earnedColor else deductionColor,
        modifier = Modifier.fillMaxWidth(),
      )
    }

    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        LedgerMetricCard(
          label = "Advances Taken",
          value = formatCurrency(totalAdvances, currencySymbol),
          valueColor = advanceColor,
          modifier = Modifier.weight(1f),
        )
        LedgerMetricCard(
          label = "Deductions",
          value = formatCurrency(totalDeductions, currencySymbol),
          valueColor = deductionColor,
          modifier = Modifier.weight(1f),
        )
      }
    }

    if (payments.isEmpty()) {
      item {
        EmptyStateCard(
          icon = Icons.Outlined.AccountBalanceWallet,
          title = "No Advances or Payouts Yet",
          description = "Your advances, deductions, and wage payouts will be listed here.",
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
            payments.forEachIndexed { idx, tx ->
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
                TabularAmountText(
                  text = formatCurrency(tx.amount, currencySymbol),
                  color = color,
                  fontSize = 15.sp,
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
fun WorkerAccountScreen(
  workshop: Workshop,
  member: WorkshopMember,
  worker: WorkerProfile?,
  onSignOut: () -> Unit,
) {
  Column(
    modifier = Modifier.fillMaxSize().padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    Surface(
      modifier = Modifier.fillMaxWidth(),
      shape = RoundedCornerShape(16.dp),
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
      Column(
        modifier = Modifier.padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(member.displayName, style = MaterialTheme.typography.titleLarge)
        Text(
          text = member.email,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        Text("Workshop: ${workshop.name}", style = MaterialTheme.typography.bodyLarge)
        Text(
          text = "Access Level: Worker (View-Only)",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.primary,
        )
        if (worker != null) {
          Text(
            text = "Specialty: ${worker.skillCategory}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Spacer(modifier = Modifier.height(6.dp))
        OutlinedButton(
          onClick = onSignOut,
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
          shape = RoundedCornerShape(12.dp),
        ) {
          Text("Sign Out", maxLines = 1, softWrap = false)
        }
      }
    }
  }
}
