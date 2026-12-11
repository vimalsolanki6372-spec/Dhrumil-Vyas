package com.example.data.remote

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.activity.result.IntentSenderRequest
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.tasks.await

sealed interface DriveAuthOutcome {
  data class Authorized(val accessToken: String) : DriveAuthOutcome

  data class NeedsConsent(val intentSenderRequest: IntentSenderRequest) : DriveAuthOutcome
}

class GoogleAuthManager(
  private val context: Context,
  private val firebaseAuth: FirebaseAuth,
  private val serverClientId: String,
) {
  private val credentialManager = CredentialManager.create(context)

  // Strictly in-memory OAuth access token for Google Drive REST calls (never persisted to disk)
  @Volatile private var cachedDriveAccessToken: String? = null

  fun getCachedDriveToken(): String? = cachedDriveAccessToken

  fun clearDriveToken() {
    cachedDriveAccessToken = null
  }

  suspend fun signInWithGoogle(activity: Activity): Result<FirebaseUser> {
    return try {
      val googleIdOption =
        GetGoogleIdOption.Builder()
          .setFilterByAuthorizedAccounts(false)
          .setServerClientId(serverClientId)
          .setAutoSelectEnabled(false)
          .build()

      val request = GetCredentialRequest.Builder().addCredentialOption(googleIdOption).build()
      val result = credentialManager.getCredential(request = request, context = activity)
      val credential = result.credential
      if (credential is CustomCredential &&
          credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
      ) {
        val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
        val firebaseCred =
          GoogleAuthProvider.getCredential(googleIdTokenCredential.idToken, null)
        val authResult = firebaseAuth.signInWithCredential(firebaseCred).await()
        val user = authResult.user ?: error("Google Sign-In returned empty Firebase user.")
        Result.success(user)
      } else {
        Result.failure(IllegalStateException("Unsupported credential type returned."))
      }
    } catch (e: GetCredentialCancellationException) {
      Result.failure(Exception("Sign-in cancelled.", e))
    } catch (e: NoCredentialException) {
      Result.failure(
        Exception(
          "No Google account found on this device. Add a Google account in device Settings and try again.",
          e,
        )
      )
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  suspend fun requestDriveAuthorization(activity: Activity): Result<DriveAuthOutcome> {
    return try {
      val authRequest =
        AuthorizationRequest.builder()
          .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
          .build()
      val authResult = Identity.getAuthorizationClient(activity).authorize(authRequest).await()
      val pendingIntent = authResult.pendingIntent
      if (authResult.hasResolution() && pendingIntent != null) {
        Result.success(
          DriveAuthOutcome.NeedsConsent(
            IntentSenderRequest.Builder(pendingIntent.intentSender).build()
          )
        )
      } else {
        val token =
          authResult.accessToken
            ?: return Result.failure(IllegalStateException("Google Drive token unavailable."))
        cachedDriveAccessToken = token
        Result.success(DriveAuthOutcome.Authorized(token))
      }
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  fun handleDriveConsentResult(activity: Activity, data: Intent?): Result<String> {
    return try {
      val authResult =
        Identity.getAuthorizationClient(activity).getAuthorizationResultFromIntent(data)
      val token =
        authResult.accessToken
          ?: return Result.failure(IllegalStateException("Google Drive permission was not granted."))
      cachedDriveAccessToken = token
      Result.success(token)
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  suspend fun signOut() {
    cachedDriveAccessToken = null
    firebaseAuth.signOut()
    try {
      credentialManager.clearCredentialState(ClearCredentialStateRequest())
    } catch (_: Exception) {
      // Ignore if credential state already cleared
    }
  }

  companion object {
    const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
  }
}
