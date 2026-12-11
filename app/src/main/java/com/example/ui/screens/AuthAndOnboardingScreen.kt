package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.UserRole
import com.example.data.model.WorkshopInvite
import com.google.firebase.auth.FirebaseUser

@Composable
fun SignInScreen(
  isBusy: Boolean,
  errorMessage: String?,
  onSignInClick: () -> Unit,
) {
  Column(
    modifier =
      Modifier.fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(24.dp),
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Surface(
      modifier = Modifier.size(72.dp),
      shape = RoundedCornerShape(20.dp),
      color = MaterialTheme.colorScheme.primaryContainer,
    ) {
      Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Icon(
          imageVector = Icons.Outlined.Checkroom,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(36.dp),
        )
      }
    }

    Spacer(modifier = Modifier.height(20.dp))

    Text(
      text = "StitchLedger",
      style = MaterialTheme.typography.headlineMedium,
      color = MaterialTheme.colorScheme.onBackground,
    )
    Spacer(modifier = Modifier.height(8.dp))
    Text(
      text =
        "Piece-rate stitching production, job worker balances, payroll settlements, and Google Drive backups.",
      style = MaterialTheme.typography.bodyLarge,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Spacer(modifier = Modifier.height(28.dp))

    Surface(
      modifier = Modifier.fillMaxWidth(),
      shape = RoundedCornerShape(16.dp),
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
      Column(
        modifier = Modifier.padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(
          text = "Multi-User Workshop Access",
          style = MaterialTheme.typography.titleMedium,
        )
        Text(
          text =
            "Owners manage rates, payouts, and Drive backups. Supervisors log daily pieces. Workers view their own ledger.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Button(
          onClick = onSignInClick,
          enabled = !isBusy,
          modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
          shape = RoundedCornerShape(12.dp),
          colors =
            ButtonDefaults.buttonColors(
              containerColor = Color.White,
              contentColor = Color(0xFF1F1F1F),
            ),
          border = BorderStroke(1.dp, Color(0xFF747775)),
        ) {
          if (isBusy) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            Spacer(modifier = Modifier.width(10.dp))
            Text("Signing in...", maxLines = 1, softWrap = false)
          } else {
            Icon(
              imageVector = Icons.Outlined.AccountCircle,
              contentDescription = null,
              tint = Color(0xFF4285F4),
              modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
              text = "Sign in with Google",
              fontWeight = FontWeight.Medium,
              maxLines = 1,
              softWrap = false,
            )
          }
        }
      }
    }

    if (!errorMessage.isNullOrBlank()) {
      Spacer(modifier = Modifier.height(16.dp))
      Text(
        text = errorMessage,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
      )
    }
  }
}

@Composable
fun WorkshopOnboardingScreen(
  user: FirebaseUser,
  pendingInvites: List<WorkshopInvite>,
  isBusy: Boolean,
  errorMessage: String?,
  onAcceptInvite: (WorkshopInvite) -> Unit,
  onCreateWorkshop: (name: String, currencySymbol: String) -> Unit,
  onRefreshInvites: () -> Unit,
  onSignOut: () -> Unit,
) {
  var workshopName by remember { mutableStateOf("") }
  var currencySymbol by remember { mutableStateOf("₹") }

  Column(
    modifier =
      Modifier.fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(20.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Spacer(modifier = Modifier.height(12.dp))
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text("Welcome, ${user.displayName ?: "User"}", style = MaterialTheme.typography.headlineSmall)
        Text(
          text = user.email.orEmpty(),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      TextButton(onClick = onSignOut, modifier = Modifier.heightIn(min = 44.dp)) {
        Text("Sign Out", maxLines = 1)
      }
    }

    if (pendingInvites.isNotEmpty()) {
      Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
      ) {
        Column(
          modifier = Modifier.padding(18.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Text("Workshop Invitations Found", style = MaterialTheme.typography.titleMedium)
          pendingInvites.forEachIndexed { idx, invite ->
            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(invite.workshopName, style = MaterialTheme.typography.titleMedium)
                Text(
                  text = "Role: ${UserRole.fromString(invite.role).label}",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Button(
                onClick = { onAcceptInvite(invite) },
                enabled = !isBusy,
                modifier = Modifier.heightIn(min = 44.dp),
                shape = RoundedCornerShape(10.dp),
              ) {
                Text("Join", maxLines = 1, softWrap = false)
              }
            }
          }
        }
      }
    } else {
      OutlinedButton(
        onClick = onRefreshInvites,
        enabled = !isBusy,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = RoundedCornerShape(12.dp),
      ) {
        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text("Check for Supervisor / Worker Invites", maxLines = 1, softWrap = false)
      }
    }

    Surface(
      modifier = Modifier.fillMaxWidth(),
      shape = RoundedCornerShape(16.dp),
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
      Column(
        modifier = Modifier.padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text("Create New Stitching Workshop", style = MaterialTheme.typography.titleMedium)
        Text(
          text = "Set up a workshop as Owner to add job workers, piece rates, and supervisors.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
          value = workshopName,
          onValueChange = { workshopName = it.take(100) },
          label = { Text("Workshop Name (e.g. A1 Garment Unit)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Text("Currency", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf("₹", "$", "£", "€", "AED").forEach { sym ->
            FilterChip(
              selected = currencySymbol == sym,
              onClick = { currencySymbol = sym },
              label = { Text(sym, maxLines = 1) },
              modifier = Modifier.heightIn(min = 44.dp),
            )
          }
        }
        Button(
          onClick = { onCreateWorkshop(workshopName, currencySymbol) },
          enabled = !isBusy && workshopName.isNotBlank(),
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
          shape = RoundedCornerShape(12.dp),
        ) {
          Text("Create Workshop as Owner", maxLines = 1, softWrap = false)
        }
      }
    }

    if (!errorMessage.isNullOrBlank()) {
      Text(
        text = errorMessage,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
      )
    }
  }
}
