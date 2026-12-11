package com.example.data.model

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
  CREATE("create"),
  UPDATE("update"),
  DELETE("delete"),
  LIST("list"),
  GET("get"),
  WRITE("write"),
}

class FirestoreOperationException(message: String, cause: Throwable? = null) :
  Exception(message, cause)

object FirestoreErrorHandler {
  private const val TAG = "StitchLedgerFirestore"

  suspend fun testConnection(db: FirebaseFirestore) {
    try {
      db.collection("test").document("connection").get(Source.SERVER).await()
    } catch (e: Exception) {
      val msg = e.message.orEmpty()
      if (msg.contains("offline", ignoreCase = true)) {
        Log.e(TAG, "Firestore client appears offline. Verify Firebase configuration.", e)
      }
    }
  }

  fun handleFirestoreError(
    error: Throwable,
    operationType: OperationType,
    path: String?,
    auth: FirebaseAuth,
  ): Nothing {
    val currentUser = auth.currentUser
    val providerArray = JSONArray()
    currentUser?.providerData?.forEach { info ->
      providerArray.put(
        JSONObject().apply {
          put("providerId", info.providerId)
          put("email", info.email ?: JSONObject.NULL)
        }
      )
    }

    val payload =
      JSONObject().apply {
        put("error", error.message ?: error.toString())
        put("operationType", operationType.value)
        put("path", path ?: JSONObject.NULL)
        put(
          "authInfo",
          JSONObject().apply {
            put("userId", currentUser?.uid ?: JSONObject.NULL)
            put("email", currentUser?.email ?: JSONObject.NULL)
            put("emailVerified", currentUser?.isEmailVerified ?: JSONObject.NULL)
            put("isAnonymous", currentUser?.isAnonymous ?: JSONObject.NULL)
            put("tenantId", currentUser?.tenantId ?: JSONObject.NULL)
            put("providerInfo", providerArray)
          },
        )
      }

    val json = payload.toString()
    Log.e(TAG, "Firestore Error: $json", error)
    throw FirestoreOperationException(json, error)
  }
}
