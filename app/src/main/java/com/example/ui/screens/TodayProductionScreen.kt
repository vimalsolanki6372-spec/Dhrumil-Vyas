package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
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
import com.example.data.model.GarmentRate
import com.example.data.model.ProductionEntry
import com.example.data.model.UserRole
import com.example.data.model.WorkerProfile
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.LedgerMetricCard
import com.example.ui.components.TabularAmountText
import com.example.ui.components.formatCurrency
import com.example.ui.components.todayIsoDate
import com.example.ui.theme.SemanticEarnedDark
import com.example.ui.theme.SemanticEarnedLight
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private enum class DateRangeFilter(val label: String) {
  TODAY("Today"),
  YESTERDAY("Yesterday"),
  ALL("All Recent"),
}

@Composable
fun TodayProductionScreen(
  entries: List<ProductionEntry>,
  workers: List<WorkerProfile>,
  rates: List<GarmentRate>,
  currencySymbol: String,
  role: UserRole,
  currentUid: String,
  onOpenLogSheet: () -> Unit,
  onEditEntry: (ProductionEntry) -> Unit,
  onDeleteEntry: (String) -> Unit,
  onOpenWorkersTab: () -> Unit,
  onOpenRatesSheet: () -> Unit,
) {
  var dateFilter by remember { mutableStateOf(DateRangeFilter.TODAY) }
  var pendingDeleteEntry by remember { mutableStateOf<ProductionEntry?>(null) }

  val todayDate = remember { todayIsoDate() }
  val yesterdayDate = remember {
    val cal = Calendar.getInstance()
    cal.add(Calendar.DAY_OF_YEAR, -1)
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
  }

  val filteredEntries =
    remember(entries, dateFilter, todayDate, yesterdayDate) {
      when (dateFilter) {
        DateRangeFilter.TODAY -> entries.filter { it.workDate == todayDate }
        DateRangeFilter.YESTERDAY -> entries.filter { it.workDate == yesterdayDate }
        DateRangeFilter.ALL -> entries
      }
    }

  val totalPieces = remember(filteredEntries) { filteredEntries.sumOf { it.piecesCount } }
  val totalWages = remember(filteredEntries) { filteredEntries.sumOf { it.totalAmount } }
  val earnedColor =
    if (androidx.compose.foundation.isSystemInDarkTheme()) SemanticEarnedDark
    else SemanticEarnedLight

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DateRangeFilter.entries.forEach { filter ->
          FilterChip(
            selected = dateFilter == filter,
            onClick = { dateFilter = filter },
            label = { Text(filter.label, maxLines = 1, softWrap = false) },
            modifier = Modifier.heightIn(min = 44.dp),
          )
        }
      }
    }

    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        LedgerMetricCard(
          label = "${dateFilter.label} Output",
          value = "$totalPieces pcs",
          supporting = "${filteredEntries.size} log entries",
          modifier = Modifier.weight(1f),
        )
        LedgerMetricCard(
          label = "${dateFilter.label} Wages",
          value = formatCurrency(totalWages, currencySymbol),
          supporting = "${workers.count { it.active }} active workers",
          valueColor = earnedColor,
          modifier = Modifier.weight(1f),
        )
      }
    }

    if (workers.none { it.active } || rates.none { it.active }) {
      item {
        val missingWorkers = workers.none { it.active }
        EmptyStateCard(
          icon = Icons.Outlined.ContentCut,
          title =
            if (missingWorkers) "Add Your First Job Worker"
            else "Add Garment Piece Rates",
          description =
            if (missingWorkers)
              "Before logging daily stitching pieces, add your workshop tailors and stitchers."
            else
              "Add at least one garment style and piece rate so daily earnings calculate automatically.",
          actionLabel =
            if (missingWorkers && role == UserRole.OWNER) "Go to Workers"
            else if (!missingWorkers && role == UserRole.OWNER) "Add Garment Rate"
            else null,
          onAction =
            if (role == UserRole.OWNER) {
              { if (missingWorkers) onOpenWorkersTab() else onOpenRatesSheet() }
            } else null,
        )
      }
    } else if (filteredEntries.isEmpty()) {
      item {
        EmptyStateCard(
          icon = Icons.Outlined.Add,
          title = "No production logged for ${dateFilter.label.lowercase()}",
          description = "Tap Log Work below to record completed garment pieces for any worker.",
          actionLabel = "Log Work",
          onAction = onOpenLogSheet,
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
            filteredEntries.forEachIndexed { idx, entry ->
              if (idx > 0) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
              }
              val canDelete = role == UserRole.OWNER || entry.loggedByUid == currentUid
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                  Text(
                    text = entry.workerName,
                    style = MaterialTheme.typography.titleMedium,
                  )
                  Spacer(modifier = Modifier.height(2.dp))
                  Text(
                    text =
                      "${entry.garmentName} · ${entry.piecesCount} pcs × ${formatCurrency(entry.unitRate, currencySymbol)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  val notePart =
                    if (entry.batchNote.isNotBlank()) " · ${entry.batchNote}" else ""
                  Text(
                    text = "${entry.workDate} · by ${entry.loggedByName}$notePart",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }

                Column(horizontalAlignment = Alignment.End) {
                  TabularAmountText(
                    text = formatCurrency(entry.totalAmount, currencySymbol),
                    color = earnedColor,
                    fontSize = 16.sp,
                  )
                  Row {
                    IconButton(
                      onClick = { onEditEntry(entry) },
                      modifier = Modifier.size(44.dp),
                    ) {
                      Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = "Edit entry",
                        modifier = Modifier.size(18.dp),
                      )
                    }
                    if (canDelete) {
                      IconButton(
                        onClick = { pendingDeleteEntry = entry },
                        modifier = Modifier.size(44.dp),
                      ) {
                        Icon(
                          imageVector = Icons.Outlined.DeleteOutline,
                          contentDescription = "Delete entry",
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

  pendingDeleteEntry?.let { entry ->
    ConfirmActionDialog(
      title = "Delete Production Entry?",
      message =
        "Remove ${entry.piecesCount} pcs of ${entry.garmentName} (${formatCurrency(entry.totalAmount, currencySymbol)}) for ${entry.workerName}?",
      confirmLabel = "Delete",
      isDestructive = true,
      onConfirm = {
        onDeleteEntry(entry.id)
        pendingDeleteEntry = null
      },
      onDismiss = { pendingDeleteEntry = null },
    )
  }
}
