package com.example.data.remote

import android.content.Context
import com.example.data.model.FirebaseAppletConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.PersistentCacheSettings
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

class FirebaseServices(
  val app: FirebaseApp,
  val auth: FirebaseAuth,
  val firestore: FirebaseFirestore,
  val config: FirebaseAppletConfig,
)

object FirebaseInitializer {
  @Volatile private var cached: FirebaseServices? = null

  fun getOrInit(context: Context): FirebaseServices {
    cached?.let { return it }
    return synchronized(this) {
      cached?.let { return it }
      val appContext = context.applicationContext
      val json =
        appContext.assets.open("firebase-applet-config.json").bufferedReader().use { it.readText() }
      val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
      val config =
        moshi.adapter(FirebaseAppletConfig::class.java).fromJson(json)
          ?: error("Invalid firebase-applet-config.json")

      val existingApp = FirebaseApp.getApps(appContext).firstOrNull { it.name == "[DEFAULT]" }
      val app =
        existingApp
          ?: FirebaseApp.initializeApp(
            appContext,
            FirebaseOptions.Builder()
              .setProjectId(config.projectId)
              .setApplicationId(config.appId)
              .setApiKey(config.apiKey)
              .setStorageBucket(config.storageBucket)
              .setGcmSenderId(config.messagingSenderId)
              .build(),
          )

      val db =
        if (config.firestoreDatabaseId.isNotBlank()) {
          FirebaseFirestore.getInstance(app, config.firestoreDatabaseId)
        } else {
          FirebaseFirestore.getInstance(app)
        }
      db.firestoreSettings =
        FirebaseFirestoreSettings.Builder()
          .setLocalCacheSettings(PersistentCacheSettings.newBuilder().build())
          .build()

      val auth = FirebaseAuth.getInstance(app)
      FirebaseServices(app = app, auth = auth, firestore = db, config = config).also {
        cached = it
      }
    }
  }
}
