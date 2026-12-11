package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import com.example.data.model.GarmentRate
import com.example.data.model.UserRole
import com.example.data.model.WorkerLedgerSummary
import com.example.data.model.WorkerProfile
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.TabularAmountText
import com.example.ui.components.formatCurrency
import com.example.ui.theme.SemanticDeductionDark
import com.example.ui.theme.SemanticDeductionLight
import com.example.ui.theme.SemanticEarnedDark
import com.example.ui.theme.SemanticEarnedLight

private enum class RosterTab(val label: String) {
  WORKERS("Workers"),
  RATES("Piece Rates"),
}

@Composable
fun WorkersRosterScreen(
  summaries: List<WorkerLedgerSummary>,
  rates: List<GarmentRate>,
  currencySymbol: String,
  role: UserRole,
  onWorkerClick: (WorkerProfile) -> Unit,
  onAddWorker: () -> Unit,
  onEditWorker: (WorkerProfile) -> Unit,
  onAddRate: () -> Unit,
  onEditRate: (GarmentRate) -> Unit,
) {
  var selectedTab by remember { mutableStateOf(RosterTab.WORKERS) }
  var searchQuery by remember { mutableStateOf("") }

  val dark = isSystemInDarkTheme()
  val earnedColor = if (dark) SemanticEarnedDark else SemanticEarnedLight
  val deductionColor = if (dark) SemanticDeductionDark else SemanticDeductionLight

  val filteredWorkers =
    remember(summaries, searchQuery) {
      val q = searchQuery.trim().lowercase()
      if (q.isEmpty()) summaries
      else
        summaries.filter {
          it.worker.name.lowercase().contains(q) ||
            it.worker.skillCategory.lowercase().contains(q)
        }
    }

  val filteredRates =
    remember(rates, searchQuery) {
      val q = searchQuery.trim().lowercase()
      if (q.isEmpty()) rates
      else
        rates.filter {
          it.garmentName.lowercase().contains(q) || it.operationLabel.lowercase().contains(q)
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
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          RosterTab.entries.forEach { tab ->
            FilterChip(
              selected = selectedTab == tab,
              onClick = { selectedTab = tab },
              label = { Text(tab.label, maxLines = 1, softWrap = false) },
              modifier = Modifier.heightIn(min = 44.dp),
            )
          }
        }
        if (role == UserRole.OWNER) {
          OutlinedButton(
            onClick = { if (selectedTab == RosterTab.WORKERS) onAddWorker() else onAddRate() },
            modifier = Modifier.heightIn(min = 44.dp),
            shape = RoundedCornerShape(10.dp),
          ) {
            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
              text = if (selectedTab == RosterTab.WORKERS) "Worker" else "Rate",
              maxLines = 1,
              softWrap = false,
            )
          }
        }
      }
    }

    item {
      OutlinedTextField(
        value = searchQuery,
        onValueChange = { searchQuery = it.take(60) },
        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
        placeholder = {
          Text(
            if (selectedTab == RosterTab.WORKERS) "Search workers or specialty..."
            else "Search garments or operations..."
          )
        },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
      )
    }

    if (selectedTab == RosterTab.WORKERS) {
      if (filteredWorkers.isEmpty()) {
        item {
          EmptyStateCard(
            icon = Icons.Outlined.Group,
            title = if (summaries.isEmpty()) "No Job Workers Yet" else "No Matching Workers",
            description =
              if (summaries.isEmpty())
                "Add tailors and stitching workers to track piece output, advances, and payouts."
              else "Try clearing or changing your search filter.",
            actionLabel = if (role == UserRole.OWNER && summaries.isEmpty()) "Add Job Worker" else null,
            onAction = if (role == UserRole.OWNER && summaries.isEmpty()) onAddWorker else null,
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
              filteredWorkers.forEachIndexed { idx, summary ->
                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                val worker = summary.worker
                val due = summary.netPayable
                Row(
                  modifier =
                    Modifier.fillMaxWidth()
                      .clickable { onWorkerClick(worker) }
                      .padding(horizontal = 16.dp, vertical = 14.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    val statusSuffix = if (!worker.active) " · Inactive" else ""
                    Text(
                      text = "${worker.name}$statusSuffix",
                      style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                      text = "${worker.skillCategory} · ${summary.totalPieces} pcs total",
                      style = MaterialTheme.typography.bodyMedium,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                      text =
                        "Earned ${formatCurrency(summary.totalEarned, currencySymbol)} · Adv ${formatCurrency(summary.totalAdvances, currencySymbol)}",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }

                  Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(horizontalAlignment = Alignment.End) {
                      Text(
                        text = if (due >= 0) "Net Due" else "Advance Bal",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                      TabularAmountText(
                        text = formatCurrency(due, currencySymbol),
                        color = if (due >= 0) earnedColor else deductionColor,
                        fontSize = 15.sp,
                      )
                    }
                    if (role == UserRole.OWNER) {
                      IconButton(
                        onClick = { onEditWorker(worker) },
                        modifier = Modifier.size(44.dp),
                      ) {
                        Icon(
                          imageVector = Icons.Outlined.Edit,
                          contentDescription = "Edit worker",
                          modifier = Modifier.size(18.dp),
                        )
                      }
                    } else {
                      Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }
    } else {
      if (filteredRates.isEmpty()) {
        item {
          EmptyStateCard(
            icon = Icons.Outlined.Style,
            title = if (rates.isEmpty()) "No Garment Piece Rates" else "No Matching Rates",
            description =
              if (rates.isEmpty())
                "Define per-piece stitching rates for shirts, kurtis, trousers, or specific operations."
              else "Try adjusting your search.",
            actionLabel = if (role == UserRole.OWNER && rates.isEmpty()) "Add Piece Rate" else null,
            onAction = if (role == UserRole.OWNER && rates.isEmpty()) onAddRate else null,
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
              filteredRates.forEachIndexed { idx, rate ->
                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Row(
                  modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    val activeTag = if (!rate.active) " · Archived" else ""
                    Text(
                      text = "${rate.garmentName}$activeTag",
                      style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                      text = rate.operationLabel,
                      style = MaterialTheme.typography.bodyMedium,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    TabularAmountText(
                      text = "${formatCurrency(rate.ratePerPiece, currencySymbol)}/pc",
                      color = MaterialTheme.colorScheme.primary,
                    )
                    if (role == UserRole.OWNER) {
                      IconButton(
                        onClick = { onEditRate(rate) },
                        modifier = Modifier.size(44.dp),
                      ) {
                        Icon(
                          imageVector = Icons.Outlined.Edit,
                          contentDescription = "Edit rate",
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
