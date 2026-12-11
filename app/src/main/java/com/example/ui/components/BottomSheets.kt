package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.GarmentRate
import com.example.data.model.PaymentMethod
import com.example.data.model.PaymentType
import com.example.data.model.ProductionEntry
import com.example.data.model.UserRole
import com.example.data.model.WorkerProfile

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogProductionSheet(
  workers: List<WorkerProfile>,
  rates: List<GarmentRate>,
  currencySymbol: String,
  editingEntry: ProductionEntry? = null,
  preselectedWorkerId: String? = null,
  onSaveNew: (WorkerProfile, GarmentRate, Int, String, String) -> Unit,
  onSaveEdit: (ProductionEntry, Int, String, String) -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val activeWorkers = remember(workers) { workers.filter { it.active } }
  val activeRates = remember(rates) { rates.filter { it.active } }

  var selectedWorker by remember {
    mutableStateOf(
      activeWorkers.firstOrNull { it.id == (editingEntry?.workerId ?: preselectedWorkerId) }
        ?: activeWorkers.firstOrNull()
    )
  }
  var selectedRate by remember {
    mutableStateOf(
      activeRates.firstOrNull { it.id == editingEntry?.garmentRateId } ?: activeRates.firstOrNull()
    )
  }
  var workerMenuExpanded by remember { mutableStateOf(false) }
  var rateMenuExpanded by remember { mutableStateOf(false) }

  var piecesText by remember { mutableStateOf(editingEntry?.piecesCount?.toString() ?: "10") }
  var workDate by remember { mutableStateOf(editingEntry?.workDate ?: todayIsoDate()) }
  var batchNote by remember { mutableStateOf(editingEntry?.batchNote ?: "") }

  val piecesCount = piecesText.toIntOrNull()?.coerceAtLeast(0) ?: 0
  val unitRate = editingEntry?.unitRate ?: selectedRate?.ratePerPiece ?: 0.0
  val previewTotal = piecesCount * unitRate

  ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp)
          .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Text(
        text = if (editingEntry == null) "Log Stitching Production" else "Edit Production Entry",
        style = MaterialTheme.typography.titleLarge,
      )

      if (editingEntry == null) {
        ExposedDropdownMenuBox(
          expanded = workerMenuExpanded,
          onExpandedChange = { workerMenuExpanded = !workerMenuExpanded },
        ) {
          OutlinedTextField(
            value = selectedWorker?.name ?: "Select Worker",
            onValueChange = {},
            readOnly = true,
            label = { Text("Job Worker") },
            trailingIcon = {
              ExposedDropdownMenuDefaults.TrailingIcon(expanded = workerMenuExpanded)
            },
            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
          )
          ExposedDropdownMenu(
            expanded = workerMenuExpanded,
            onDismissRequest = { workerMenuExpanded = false },
          ) {
            activeWorkers.forEach { w ->
              DropdownMenuItem(
                text = { Text("${w.name} · ${w.skillCategory}") },
                onClick = {
                  selectedWorker = w
                  workerMenuExpanded = false
                },
              )
            }
          }
        }

        ExposedDropdownMenuBox(
          expanded = rateMenuExpanded,
          onExpandedChange = { rateMenuExpanded = !rateMenuExpanded },
        ) {
          OutlinedTextField(
            value =
              selectedRate?.let {
                "${it.garmentName} (${formatCurrency(it.ratePerPiece, currencySymbol)}/pc)"
              } ?: "Select Garment Rate",
            onValueChange = {},
            readOnly = true,
            label = { Text("Garment & Piece Rate") },
            trailingIcon = {
              ExposedDropdownMenuDefaults.TrailingIcon(expanded = rateMenuExpanded)
            },
            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
          )
          ExposedDropdownMenu(
            expanded = rateMenuExpanded,
            onDismissRequest = { rateMenuExpanded = false },
          ) {
            activeRates.forEach { r ->
              DropdownMenuItem(
                text = {
                  Text(
                    "${r.garmentName} · ${r.operationLabel} · ${formatCurrency(r.ratePerPiece, currencySymbol)}"
                  )
                },
                onClick = {
                  selectedRate = r
                  rateMenuExpanded = false
                },
              )
            }
          }
        }
      } else {
        Text(
          text =
            "${editingEntry.workerName} · ${editingEntry.garmentName} (${formatCurrency(editingEntry.unitRate, currencySymbol)}/pc)",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      OutlinedTextField(
        value = piecesText,
        onValueChange = { input -> piecesText = input.filter { it.isDigit() }.take(6) },
        label = { Text("Pieces Completed") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(1, 5, 10, 25).forEach { step ->
          OutlinedButton(
            onClick = { piecesText = (piecesCount + step).toString() },
            modifier = Modifier.weight(1f).heightIn(min = 44.dp),
            shape = RoundedCornerShape(10.dp),
          ) {
            Text("+$step", maxLines = 1, softWrap = false)
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Calculated Wage",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TabularAmountText(
          text = formatCurrency(previewTotal, currencySymbol),
          color = MaterialTheme.colorScheme.primary,
        )
      }

      OutlinedTextField(
        value = workDate,
        onValueChange = { workDate = it.take(10) },
        label = { Text("Work Date (YYYY-MM-DD)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )

      OutlinedTextField(
        value = batchNote,
        onValueChange = { batchNote = it.take(200) },
        label = { Text("Lot / Batch Note (Optional)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )

      val canSave =
        piecesCount > 0 &&
          Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(workDate) &&
          (editingEntry != null || (selectedWorker != null && selectedRate != null))

      Button(
        onClick = {
          if (editingEntry != null) {
            onSaveEdit(editingEntry, piecesCount, batchNote, workDate)
          } else {
            val w = selectedWorker
            val r = selectedRate
            if (w != null && r != null) {
              onSaveNew(w, r, piecesCount, workDate, batchNote)
            }
          }
        },
        enabled = canSave,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = RoundedCornerShape(12.dp),
      ) {
        Text(
          text = if (editingEntry == null) "Save Production Entry" else "Update Entry",
          maxLines = 1,
          softWrap = false,
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditWorkerSheet(
  existing: WorkerProfile? = null,
  onSave: (name: String, phone: String, skill: String, email: String, active: Boolean) -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var name by remember { mutableStateOf(existing?.name ?: "") }
  var phone by remember { mutableStateOf(existing?.phone ?: "") }
  var skill by remember { mutableStateOf(existing?.skillCategory ?: "Single Needle") }
  var email by remember { mutableStateOf(existing?.email ?: "") }
  var active by remember { mutableStateOf(existing?.active ?: true) }

  ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp)
          .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        text = if (existing == null) "Add Job Worker" else "Edit Job Worker",
        style = MaterialTheme.typography.titleLarge,
      )
      OutlinedTextField(
        value = name,
        onValueChange = { name = it.take(100) },
        label = { Text("Worker Full Name") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
      OutlinedTextField(
        value = skill,
        onValueChange = { skill = it.take(60) },
        label = { Text("Machine / Specialty (e.g. Overlock, Master)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
      OutlinedTextField(
        value = phone,
        onValueChange = { phone = it.take(24) },
        label = { Text("Phone Number (Optional)") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
      OutlinedTextField(
        value = email,
        onValueChange = { email = it.take(200) },
        label = { Text("Google Email for View-Only Ledger (Optional)") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
      if (existing != null) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Worker Active", style = MaterialTheme.typography.bodyLarge)
          Switch(checked = active, onCheckedChange = { active = it })
        }
      }
      Spacer(modifier = Modifier.height(4.dp))
      Button(
        onClick = { onSave(name, phone, skill, email, active) },
        enabled = name.isNotBlank(),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = RoundedCornerShape(12.dp),
      ) {
        Text(if (existing == null) "Save Worker" else "Update Worker", maxLines = 1)
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditGarmentRateSheet(
  existing: GarmentRate? = null,
  currencySymbol: String,
  onSave: (garmentName: String, operationLabel: String, rate: Double, active: Boolean) -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var garmentName by remember { mutableStateOf(existing?.garmentName ?: "") }
  var operationLabel by remember { mutableStateOf(existing?.operationLabel ?: "Full Stitching") }
  var rateText by remember {
    mutableStateOf(
      existing?.ratePerPiece?.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() }
        ?: ""
    )
  }
  var active by remember { mutableStateOf(existing?.active ?: true) }
  val parsedRate = rateText.toDoubleOrNull()

  ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp)
          .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        text = if (existing == null) "Add Garment Piece Rate" else "Edit Garment Piece Rate",
        style = MaterialTheme.typography.titleLarge,
      )
      OutlinedTextField(
        value = garmentName,
        onValueChange = { garmentName = it.take(100) },
        label = { Text("Garment / Style Name (e.g. Cotton Kurti)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
      OutlinedTextField(
        value = operationLabel,
        onValueChange = { operationLabel = it.take(80) },
        label = { Text("Work Scope (e.g. Full Stitching, Collar)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
      OutlinedTextField(
        value = rateText,
        onValueChange = { input ->
          rateText = input.filter { it.isDigit() || it == '.' }.take(12)
        },
        label = { Text("Rate Per Piece ($currencySymbol)") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
      if (existing != null) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Rate Active", style = MaterialTheme.typography.bodyLarge)
          Switch(checked = active, onCheckedChange = { active = it })
        }
      }
      Button(
        onClick = { if (parsedRate != null) onSave(garmentName, operationLabel, parsedRate, active) },
        enabled = garmentName.isNotBlank() && parsedRate != null && parsedRate >= 0.0,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = RoundedCornerShape(12.dp),
      ) {
        Text(if (existing == null) "Save Rate" else "Update Rate", maxLines = 1)
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordPaymentSheet(
  workers: List<WorkerProfile>,
  preselectedWorker: WorkerProfile? = null,
  initialType: PaymentType = PaymentType.PAYOUT,
  suggestedNetPayable: Double? = null,
  currencySymbol: String,
  onConfirmSubmit: (WorkerProfile, PaymentType, Double, PaymentMethod, String, String) -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val activeWorkers = remember(workers) { workers.filter { it.active } }
  var selectedWorker by remember {
    mutableStateOf(preselectedWorker ?: activeWorkers.firstOrNull())
  }
  var workerExpanded by remember { mutableStateOf(false) }
  var type by remember { mutableStateOf(initialType) }
  var method by remember { mutableStateOf(PaymentMethod.CASH) }
  var amountText by remember {
    mutableStateOf(
      if (initialType == PaymentType.PAYOUT && suggestedNetPayable != null && suggestedNetPayable > 0) {
        if (suggestedNetPayable % 1.0 == 0.0) suggestedNetPayable.toInt().toString()
        else String.format(java.util.Locale.US, "%.2f", suggestedNetPayable)
      } else ""
    )
  }
  var dateText by remember { mutableStateOf(todayIsoDate()) }
  var note by remember { mutableStateOf("") }
  var showConfirmModal by remember { mutableStateOf(false) }

  val parsedAmount = amountText.toDoubleOrNull() ?: 0.0

  ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp)
          .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text("Record Worker Payment", style = MaterialTheme.typography.titleLarge)

      if (preselectedWorker == null) {
        ExposedDropdownMenuBox(
          expanded = workerExpanded,
          onExpandedChange = { workerExpanded = !workerExpanded },
        ) {
          OutlinedTextField(
            value = selectedWorker?.name ?: "Select Worker",
            onValueChange = {},
            readOnly = true,
            label = { Text("Worker") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = workerExpanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
          )
          ExposedDropdownMenu(
            expanded = workerExpanded,
            onDismissRequest = { workerExpanded = false },
          ) {
            activeWorkers.forEach { w ->
              DropdownMenuItem(
                text = { Text(w.name) },
                onClick = {
                  selectedWorker = w
                  workerExpanded = false
                },
              )
            }
          }
        }
      } else {
        Text(
          text = "Worker: ${preselectedWorker.name}",
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.primary,
        )
      }

      Text("Transaction Type", style = MaterialTheme.typography.labelMedium)
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PaymentType.entries.forEach { pt ->
          FilterChip(
            selected = type == pt,
            onClick = { type = pt },
            label = { Text(pt.label, maxLines = 1, softWrap = false) },
            modifier = Modifier.heightIn(min = 44.dp),
          )
        }
      }

      OutlinedTextField(
        value = amountText,
        onValueChange = { input -> amountText = input.filter { it.isDigit() || it == '.' }.take(12) },
        label = { Text("Amount ($currencySymbol)") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )

      if (type == PaymentType.PAYOUT && suggestedNetPayable != null && suggestedNetPayable > 0) {
        TextButton(
          onClick = {
            amountText =
              if (suggestedNetPayable % 1.0 == 0.0) suggestedNetPayable.toInt().toString()
              else String.format(java.util.Locale.US, "%.2f", suggestedNetPayable)
          },
          modifier = Modifier.heightIn(min = 44.dp),
        ) {
          Text(
            "Fill full due balance (${formatCurrency(suggestedNetPayable, currencySymbol)})",
            maxLines = 1,
          )
        }
      }

      Text("Payment Method", style = MaterialTheme.typography.labelMedium)
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PaymentMethod.entries.forEach { pm ->
          FilterChip(
            selected = method == pm,
            onClick = { method = pm },
            label = { Text(pm.label, maxLines = 1, softWrap = false) },
            modifier = Modifier.heightIn(min = 44.dp),
          )
        }
      }

      OutlinedTextField(
        value = dateText,
        onValueChange = { dateText = it.take(10) },
        label = { Text("Date (YYYY-MM-DD)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )

      OutlinedTextField(
        value = note,
        onValueChange = { note = it.take(200) },
        label = { Text("Reason / Note (Optional)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )

      val canSubmit =
        selectedWorker != null &&
          parsedAmount > 0.0 &&
          Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(dateText)

      Button(
        onClick = { showConfirmModal = true },
        enabled = canSubmit,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = RoundedCornerShape(12.dp),
      ) {
        Text("Review & Save ${type.label}", maxLines = 1, softWrap = false)
      }
    }
  }

  if (showConfirmModal && selectedWorker != null) {
    ConfirmActionDialog(
      title = "Confirm ${type.label}",
      message =
        "Record ${type.label.lowercase()} of ${formatCurrency(parsedAmount, currencySymbol)} for ${selectedWorker!!.name} via ${method.label} on $dateText?",
      confirmLabel = "Confirm ${type.label}",
      onConfirm = {
        showConfirmModal = false
        onConfirmSubmit(selectedWorker!!, type, parsedAmount, method, note, dateText)
      },
      onDismiss = { showConfirmModal = false },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InviteMemberSheet(
  workers: List<WorkerProfile>,
  onInvite: (email: String, displayName: String, role: UserRole, linkedWorkerId: String) -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var email by remember { mutableStateOf("") }
  var displayName by remember { mutableStateOf("") }
  var selectedRole by remember { mutableStateOf(UserRole.SUPERVISOR) }
  var selectedWorker by remember { mutableStateOf(workers.firstOrNull()) }
  var workerExpanded by remember { mutableStateOf(false) }

  ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp)
          .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text("Invite Workshop Member", style = MaterialTheme.typography.titleLarge)

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(UserRole.SUPERVISOR, UserRole.WORKER).forEach { r ->
          FilterChip(
            selected = selectedRole == r,
            onClick = { selectedRole = r },
            label = { Text(r.label, maxLines = 1, softWrap = false) },
            modifier = Modifier.heightIn(min = 44.dp),
          )
        }
      }

      if (selectedRole == UserRole.WORKER && workers.isNotEmpty()) {
        ExposedDropdownMenuBox(
          expanded = workerExpanded,
          onExpandedChange = { workerExpanded = !workerExpanded },
        ) {
          OutlinedTextField(
            value = selectedWorker?.name ?: "Link Worker Profile",
            onValueChange = {},
            readOnly = true,
            label = { Text("Linked Worker Profile") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = workerExpanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
          )
          ExposedDropdownMenu(
            expanded = workerExpanded,
            onDismissRequest = { workerExpanded = false },
          ) {
            workers.forEach { w ->
              DropdownMenuItem(
                text = { Text("${w.name} · ${w.skillCategory}") },
                onClick = {
                  selectedWorker = w
                  if (displayName.isBlank()) displayName = w.name
                  if (email.isBlank() && w.email.isNotBlank()) email = w.email
                  workerExpanded = false
                },
              )
            }
          }
        }
      }

      OutlinedTextField(
        value = displayName,
        onValueChange = { displayName = it.take(100) },
        label = { Text("Member Name") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
      OutlinedTextField(
        value = email,
        onValueChange = { email = it.take(200) },
        label = { Text("Google Account Email") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )

      val canInvite =
        email.trim().contains("@") &&
          displayName.isNotBlank() &&
          (selectedRole == UserRole.SUPERVISOR || selectedWorker != null)

      Button(
        onClick = {
          onInvite(
            email.trim(),
            displayName.trim(),
            selectedRole,
            if (selectedRole == UserRole.WORKER) selectedWorker?.id.orEmpty() else "",
          )
        },
        enabled = canInvite,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = RoundedCornerShape(12.dp),
      ) {
        Text("Send Workshop Access", maxLines = 1, softWrap = false)
      }
    }
  }
}
