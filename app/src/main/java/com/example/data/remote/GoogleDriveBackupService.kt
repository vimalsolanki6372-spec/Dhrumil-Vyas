package com.example.data.remote

import com.example.data.model.BackupSnapshot
import com.example.data.model.DriveBackupFile
import com.example.data.model.DriveFileListResponse
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class GoogleDriveBackupService {
  private val client =
    OkHttpClient.Builder()
      .connectTimeout(25, TimeUnit.SECONDS)
      .readTimeout(35, TimeUnit.SECONDS)
      .writeTimeout(35, TimeUnit.SECONDS)
      .build()

  private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
  private val listAdapter = moshi.adapter(DriveFileListResponse::class.java)
  private val snapshotAdapter = moshi.adapter(BackupSnapshot::class.java)

  suspend fun findOrCreateBackupFolder(accessToken: String): Result<String> =
    withContext(Dispatchers.IO) {
      runCatching {
        val query =
          "name = '$BACKUP_FOLDER_NAME' and mimeType = 'application/vnd.google-apps.folder' and trashed = false"
        val encodedQuery = URLEncoder.encode(query, "UTF-8")
        val searchUrl =
          "https://www.googleapis.com/drive/v3/files?q=$encodedQuery&fields=files(id,name)&spaces=drive"
        val searchRequest =
          Request.Builder()
            .url(searchUrl)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        client.newCall(searchRequest).execute().use { response ->
          val body = response.body?.string().orEmpty()
          if (!response.isSuccessful) {
            throw IOException("Drive folder lookup failed (${response.code}): $body")
          }
          val parsed = listAdapter.fromJson(body)
          val existingId = parsed?.files?.firstOrNull()?.id
          if (!existingId.isNullOrBlank()) {
            return@runCatching existingId
          }
        }

        val folderMeta =
          JSONObject().apply {
            put("name", BACKUP_FOLDER_NAME)
            put("mimeType", "application/vnd.google-apps.folder")
          }
        val createRequest =
          Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files?fields=id")
            .header("Authorization", "Bearer $accessToken")
            .post(folderMeta.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        client.newCall(createRequest).execute().use { response ->
          val body = response.body?.string().orEmpty()
          if (!response.isSuccessful) {
            throw IOException("Drive folder creation failed (${response.code}): $body")
          }
          val createdId = JSONObject(body).optString("id")
          if (createdId.isBlank()) {
            throw IOException("Drive folder creation returned empty ID.")
          }
          createdId
        }
      }
    }

  suspend fun listBackups(accessToken: String): Result<List<DriveBackupFile>> =
    withContext(Dispatchers.IO) {
      runCatching {
        val folderId = findOrCreateBackupFolder(accessToken).getOrThrow()
        val query = "'$folderId' in parents and trashed = false and mimeType = 'application/json'"
        val encodedQuery = URLEncoder.encode(query, "UTF-8")
        val url =
          "https://www.googleapis.com/drive/v3/files?q=$encodedQuery&orderBy=modifiedTime%20desc&pageSize=20&fields=files(id,name,modifiedTime,size)"
        val request =
          Request.Builder().url(url).header("Authorization", "Bearer $accessToken").get().build()

        client.newCall(request).execute().use { response ->
          val body = response.body?.string().orEmpty()
          if (!response.isSuccessful) {
            throw IOException("Failed to list Drive backups (${response.code}): $body")
          }
          listAdapter.fromJson(body)?.files ?: emptyList()
        }
      }
    }

  suspend fun uploadBackup(
    accessToken: String,
    fileName: String,
    snapshot: BackupSnapshot,
  ): Result<DriveBackupFile> =
    withContext(Dispatchers.IO) {
      runCatching {
        val folderId = findOrCreateBackupFolder(accessToken).getOrThrow()
        val jsonPayload = snapshotAdapter.toJson(snapshot)

        val metadata =
          JSONObject().apply {
            put("name", fileName)
            put("mimeType", "application/json")
            put("parents", JSONArray().put(folderId))
          }

        val multipartBody =
          MultipartBody.Builder()
            .setType("multipart/related".toMediaType())
            .addPart(metadata.toString().toRequestBody(JSON_MEDIA_TYPE))
            .addPart(jsonPayload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val request =
          Request.Builder()
            .url(
              "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name,modifiedTime,size"
            )
            .header("Authorization", "Bearer $accessToken")
            .post(multipartBody)
            .build()

        client.newCall(request).execute().use { response ->
          val body = response.body?.string().orEmpty()
          if (!response.isSuccessful) {
            throw IOException("Google Drive upload failed (${response.code}): $body")
          }
          val obj = JSONObject(body)
          DriveBackupFile(
            id = obj.optString("id"),
            name = obj.optString("name", fileName),
            modifiedTime = obj.optString("modifiedTime"),
            size = obj.optString("size"),
          )
        }
      }
    }

  suspend fun downloadBackup(accessToken: String, fileId: String): Result<BackupSnapshot> =
    withContext(Dispatchers.IO) {
      runCatching {
        val request =
          Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/$fileId?alt=media")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        client.newCall(request).execute().use { response ->
          val body = response.body?.string().orEmpty()
          if (!response.isSuccessful) {
            throw IOException("Google Drive download failed (${response.code}): $body")
          }
          snapshotAdapter.fromJson(body)
            ?: throw IOException("Backup file could not be parsed as a valid StitchLedger snapshot.")
        }
      }
    }

  fun serializeSnapshot(snapshot: BackupSnapshot): String = snapshotAdapter.toJson(snapshot)

  companion object {
    private const val BACKUP_FOLDER_NAME = "StitchLedger Backups"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
  }
}
