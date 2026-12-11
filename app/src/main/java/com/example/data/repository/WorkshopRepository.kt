package com.example.data.repository

import com.example.data.local.GarmentRateEntity
import com.example.data.local.PaymentEntity
import com.example.data.local.ProductionEntity
import com.example.data.local.StitchLedgerDao
import com.example.data.local.WorkerEntity
import com.example.data.local.WorkshopEntity
import com.example.data.model.BackupSnapshot
import com.example.data.model.FirestoreErrorHandler
import com.example.data.model.GarmentRate
import com.example.data.model.OperationType
import com.example.data.model.PaymentMethod
import com.example.data.model.PaymentTransaction
import com.example.data.model.PaymentType
import com.example.data.model.ProductionEntry
import com.example.data.model.UserRole
import com.example.data.model.WorkerProfile
import com.example.data.model.Workshop
import com.example.data.model.WorkshopInvite
import com.example.data.model.WorkshopMember
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.WriteBatch
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

data class ResolvedSession(
  val workshop: Workshop?,
  val member: WorkshopMember?,
  val pendingInvites: List<WorkshopInvite> = emptyList(),
)

class WorkshopRepository(
  private val auth: FirebaseAuth,
  private val db: FirebaseFirestore,
  private val dao: StitchLedgerDao,
) {

  suspend fun runStartupConnectionCheck() {
    FirestoreErrorHandler.testConnection(db)
  }

  suspend fun resolveUserSession(user: FirebaseUser): ResolvedSession =
    withContext(Dispatchers.IO) {
      val uid = user.uid
      val email = (user.email ?: "").trim().lowercase(Locale.ROOT)
      val displayName =
        (user.displayName?.takeIf { it.isNotBlank() } ?: email.substringBefore("@").ifBlank { "User" })
          .take(100)

      val userRef = db.collection("users").document(uid)
      val userSnap =
        try {
          userRef.get().await()
        } catch (e: Exception) {
          FirestoreErrorHandler.handleFirestoreError(e, OperationType.GET, "users/$uid", auth)
        }

      var activeWorkshopId = ""
      if (!userSnap.exists()) {
        val profileData =
          mapOf(
            "uid" to uid,
            "email" to email,
            "displayName" to displayName,
            "activeWorkshopId" to "",
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        try {
          userRef.set(profileData).await()
        } catch (e: Exception) {
          FirestoreErrorHandler.handleFirestoreError(e, OperationType.CREATE, "users/$uid", auth)
        }
      } else {
        activeWorkshopId = userSnap.getString("activeWorkshopId").orEmpty()
      }

      // Check active workshop if set
      if (activeWorkshopId.isNotBlank()) {
        val resolved = loadWorkshopAndMember(activeWorkshopId, uid)
        if (resolved != null) {
          return@withContext resolved
        }
      }

      // Check if user owns any workshop
      val ownedWorkshops =
        try {
          db.collection("workshops").whereEqualTo("ownerUid", uid).limit(5).get().await()
        } catch (e: Exception) {
          FirestoreErrorHandler.handleFirestoreError(e, OperationType.LIST, "workshops", auth)
        }

      if (!ownedWorkshops.isEmpty) {
        val firstWorkshopId = ownedWorkshops.documents.first().id
        updateActiveWorkshopId(uid, firstWorkshopId)
        val resolved = loadWorkshopAndMember(firstWorkshopId, uid)
        if (resolved != null) {
          return@withContext resolved
        }
      }

      // Otherwise check pending invites by verified email
      val invites =
        if (email.isNotBlank()) {
          try {
            db.collection("workshopInvites")
              .whereEqualTo("email", email)
              .whereEqualTo("active", true)
              .limit(10)
              .get()
              .await()
              .documents
              .mapNotNull { doc ->
                WorkshopInvite(
                  id = doc.getString("id") ?: doc.id,
                  workshopId = doc.getString("workshopId").orEmpty(),
                  workshopName = doc.getString("workshopName").orEmpty(),
                  ownerUid = doc.getString("ownerUid").orEmpty(),
                  email = doc.getString("email").orEmpty(),
                  displayName = doc.getString("displayName").orEmpty(),
                  role = doc.getString("role") ?: UserRole.WORKER.name,
                  linkedWorkerId = doc.getString("linkedWorkerId").orEmpty(),
                  active = doc.getBoolean("active") ?: true,
                )
              }
          } catch (e: Exception) {
            FirestoreErrorHandler.handleFirestoreError(
              e,
              OperationType.LIST,
              "workshopInvites",
              auth,
            )
          }
        } else {
          emptyList()
        }

      ResolvedSession(workshop = null, member = null, pendingInvites = invites)
    }

  private suspend fun loadWorkshopAndMember(workshopId: String, uid: String): ResolvedSession? {
    val memberPath = "workshops/$workshopId/members/$uid"
    val memberSnap =
      try {
        db.collection("workshops").document(workshopId).collection("members").document(uid).get()
          .await()
      } catch (_: Exception) {
        null
      } ?: return null

    if (!memberSnap.exists() || memberSnap.getBoolean("active") != true) {
      return null
    }

    val workshopSnap =
      try {
        db.collection("workshops").document(workshopId).get().await()
      } catch (_: Exception) {
        null
      } ?: return null

    if (!workshopSnap.exists()) return null

    val workshop =
      Workshop(
        id = workshopSnap.getString("id") ?: workshopSnap.id,
        name = workshopSnap.getString("name").orEmpty(),
        currencySymbol = workshopSnap.getString("currencySymbol") ?: "₹",
        ownerUid = workshopSnap.getString("ownerUid").orEmpty(),
        ownerEmail = workshopSnap.getString("ownerEmail").orEmpty(),
        inviteCode = workshopSnap.getString("inviteCode").orEmpty(),
        lastBackupIso = workshopSnap.getString("lastBackupIso").orEmpty(),
        updatedAtMillis =
          (workshopSnap.getTimestamp("updatedAt") ?: Timestamp.now()).toDate().time,
      )
    dao.upsertWorkshop(WorkshopEntity.fromDomain(workshop))

    val member =
      WorkshopMember(
        uid = memberSnap.getString("uid") ?: uid,
        workshopId = memberSnap.getString("workshopId") ?: workshopId,
        email = memberSnap.getString("email").orEmpty(),
        displayName = memberSnap.getString("displayName").orEmpty(),
        role = memberSnap.getString("role") ?: UserRole.WORKER.name,
        linkedWorkerId = memberSnap.getString("linkedWorkerId").orEmpty(),
        inviteId = memberSnap.getString("inviteId").orEmpty(),
        active = memberSnap.getBoolean("active") ?: true,
      )

    return ResolvedSession(workshop = workshop, member = member, pendingInvites = emptyList())
  }

  private suspend fun updateActiveWorkshopId(uid: String, workshopId: String) {
    val userRef = db.collection("users").document(uid)
    try {
      userRef
        .update(
          mapOf(
            "activeWorkshopId" to workshopId,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
    } catch (e: Exception) {
      FirestoreErrorHandler.handleFirestoreError(e, OperationType.UPDATE, "users/$uid", auth)
    }
  }

  suspend fun createWorkshop(
    user: FirebaseUser,
    workshopName: String,
    currencySymbol: String,
  ): ResolvedSession =
    withContext(Dispatchers.IO) {
      val cleanName = workshopName.trim().take(100)
      require(cleanName.isNotEmpty()) { "Workshop name is required." }
      val cleanCurrency = currencySymbol.trim().ifEmpty { "₹" }.take(8)
      val workshopId = "ws_${UUID.randomUUID().toString().replace("-", "").take(16)}"
      val inviteCode = "ST${UUID.randomUUID().toString().replace("-", "").take(6).uppercase(Locale.ROOT)}"
      val email = (user.email ?: "").trim().lowercase(Locale.ROOT)
      val displayName =
        (user.displayName?.takeIf { it.isNotBlank() } ?: email.substringBefore("@").ifBlank { "Owner" })
          .take(100)

      val workshopRef = db.collection("workshops").document(workshopId)
      val memberRef = workshopRef.collection("members").document(user.uid)

      val workshopPayload =
        mapOf(
          "id" to workshopId,
          "name" to cleanName,
          "currencySymbol" to cleanCurrency,
          "ownerUid" to user.uid,
          "ownerEmail" to email,
          "inviteCode" to inviteCode,
          "lastBackupIso" to "",
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      try {
        workshopRef.set(workshopPayload).await()
      } catch (e: Exception) {
        FirestoreErrorHandler.handleFirestoreError(
          e,
          OperationType.CREATE,
          "workshops/$workshopId",
          auth,
        )
      }

      val memberPayload =
        mapOf(
          "uid" to user.uid,
          "workshopId" to workshopId,
          "email" to email,
          "displayName" to displayName,
          "role" to UserRole.OWNER.name,
          "linkedWorkerId" to "",
          "inviteId" to "",
          "active" to true,
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      try {
        memberRef.set(memberPayload).await()
      } catch (e: Exception) {
        FirestoreErrorHandler.handleFirestoreError(
          e,
          OperationType.CREATE,
          "workshops/$workshopId/members/${user.uid}",
          auth,
        )
      }

      updateActiveWorkshopId(user.uid, workshopId)

      val workshop =
        Workshop(
          id = workshopId,
          name = cleanName,
          currencySymbol = cleanCurrency,
          ownerUid = user.uid,
          ownerEmail = email,
          inviteCode = inviteCode,
          lastBackupIso = "",
          updatedAtMillis = System.currentTimeMillis(),
        )
      dao.upsertWorkshop(WorkshopEntity.fromDomain(workshop))

      val member =
        WorkshopMember(
          uid = user.uid,
          workshopId = workshopId,
          email = email,
          displayName = displayName,
          role = UserRole.OWNER.name,
          linkedWorkerId = "",
          inviteId = "",
          active = true,
        )
      ResolvedSession(workshop = workshop, member = member)
    }

  suspend fun acceptInvite(user: FirebaseUser, invite: WorkshopInvite): ResolvedSession =
    withContext(Dispatchers.IO) {
      val email = (user.email ?: "").trim().lowercase(Locale.ROOT)
      val displayName =
        (user.displayName?.takeIf { it.isNotBlank() } ?: invite.displayName.ifBlank { "Member" })
          .take(100)
      val memberRef =
        db.collection("workshops").document(invite.workshopId).collection("members").document(user.uid)

      val payload =
        mapOf(
          "uid" to user.uid,
          "workshopId" to invite.workshopId,
          "email" to email,
          "displayName" to displayName,
          "role" to invite.role,
          "linkedWorkerId" to invite.linkedWorkerId,
          "inviteId" to invite.id,
          "active" to true,
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      try {
        memberRef.set(payload).await()
      } catch (e: Exception) {
        FirestoreErrorHandler.handleFirestoreError(
          e,
          OperationType.CREATE,
          "workshops/${invite.workshopId}/members/${user.uid}",
          auth,
        )
      }

      updateActiveWorkshopId(user.uid, invite.workshopId)
      loadWorkshopAndMember(invite.workshopId, user.uid)
        ?: error("Joined workshop, but could not load workshop details.")
    }

  // ---------------------------------------------------------------------------
  // Room Offline Cache Streams
  // ---------------------------------------------------------------------------
  fun observeCachedWorkers(workshopId: String): Flow<List<WorkerProfile>> =
    dao.observeWorkers(workshopId).map { list -> list.map { it.toDomain() } }

  fun observeCachedRates(workshopId: String): Flow<List<GarmentRate>> =
    dao.observeGarmentRates(workshopId).map { list -> list.map { it.toDomain() } }

  fun observeCachedProduction(workshopId: String): Flow<List<ProductionEntry>> =
    dao.observeProduction(workshopId).map { list -> list.map { it.toDomain() } }

  fun observeCachedPayments(workshopId: String): Flow<List<PaymentTransaction>> =
    dao.observePayments(workshopId).map { list -> list.map { it.toDomain() } }

  // ---------------------------------------------------------------------------
  // Live Firestore Listeners (Role-Scoped & Bounded)
  // ---------------------------------------------------------------------------
  fun observeWorkshopLive(workshopId: String): Flow<Workshop?> = callbackFlow {
    val reg =
      db.collection("workshops").document(workshopId).addSnapshotListener { snap, error ->
        if (error != null) {
          try {
            FirestoreErrorHandler.handleFirestoreError(
              error,
              OperationType.GET,
              "workshops/$workshopId",
              auth,
            )
          } catch (e: Exception) {
            close(e)
          }
          return@addSnapshotListener
        }
        if (snap != null && snap.exists()) {
          val ws =
            Workshop(
              id = snap.getString("id") ?: snap.id,
              name = snap.getString("name").orEmpty(),
              currencySymbol = snap.getString("currencySymbol") ?: "₹",
              ownerUid = snap.getString("ownerUid").orEmpty(),
              ownerEmail = snap.getString("ownerEmail").orEmpty(),
              inviteCode = snap.getString("inviteCode").orEmpty(),
              lastBackupIso = snap.getString("lastBackupIso").orEmpty(),
              updatedAtMillis = (snap.getTimestamp("updatedAt") ?: Timestamp.now()).toDate().time,
            )
          CoroutineScope(Dispatchers.IO).launch {
            dao.upsertWorkshop(WorkshopEntity.fromDomain(ws))
          }
          trySend(ws)
        }
      }
    awaitClose { reg.remove() }
  }

  fun observeWorkersLive(workshopId: String, member: WorkshopMember): Flow<List<WorkerProfile>> =
    callbackFlow {
      val role = UserRole.fromString(member.role)
      val reg: ListenerRegistration =
        if (role == UserRole.WORKER) {
          val workerId = member.linkedWorkerId
          if (workerId.isBlank()) {
            trySend(emptyList())
            awaitClose {}
            return@callbackFlow
          }
          db.collection("workshops")
            .document(workshopId)
            .collection("workers")
            .document(workerId)
            .addSnapshotListener { doc, error ->
              if (error != null) {
                try {
                  FirestoreErrorHandler.handleFirestoreError(
                    error,
                    OperationType.GET,
                    "workshops/$workshopId/workers/$workerId",
                    auth,
                  )
                } catch (e: Exception) {
                  close(e)
                }
                return@addSnapshotListener
              }
              val list =
                if (doc != null && doc.exists()) {
                  listOf(
                    WorkerProfile(
                      id = doc.getString("id") ?: doc.id,
                      workshopId = doc.getString("workshopId") ?: workshopId,
                      name = doc.getString("name").orEmpty(),
                      phone = doc.getString("phone").orEmpty(),
                      skillCategory = doc.getString("skillCategory") ?: "Single Needle",
                      email = doc.getString("email").orEmpty(),
                      active = doc.getBoolean("active") ?: true,
                    )
                  )
                } else {
                  emptyList()
                }
              CoroutineScope(Dispatchers.IO).launch {
                dao.clearWorkers(workshopId)
                dao.upsertWorkers(list.map { WorkerEntity.fromDomain(it) })
              }
              trySend(list)
            }
        } else {
          db.collection("workshops")
            .document(workshopId)
            .collection("workers")
            .orderBy("name", Query.Direction.ASCENDING)
            .limit(300)
            .addSnapshotListener { snap, error ->
              if (error != null) {
                try {
                  FirestoreErrorHandler.handleFirestoreError(
                    error,
                    OperationType.LIST,
                    "workshops/$workshopId/workers",
                    auth,
                  )
                } catch (e: Exception) {
                  close(e)
                }
                return@addSnapshotListener
              }
              val list =
                snap?.documents?.map { doc ->
                  WorkerProfile(
                    id = doc.getString("id") ?: doc.id,
                    workshopId = doc.getString("workshopId") ?: workshopId,
                    name = doc.getString("name").orEmpty(),
                    phone = doc.getString("phone").orEmpty(),
                    skillCategory = doc.getString("skillCategory") ?: "Single Needle",
                    email = doc.getString("email").orEmpty(),
                    active = doc.getBoolean("active") ?: true,
                  )
                } ?: emptyList()
              CoroutineScope(Dispatchers.IO).launch {
                dao.clearWorkers(workshopId)
                dao.upsertWorkers(list.map { WorkerEntity.fromDomain(it) })
              }
              trySend(list)
            }
        }
      awaitClose { reg.remove() }
    }

  fun observeGarmentRatesLive(workshopId: String): Flow<List<GarmentRate>> = callbackFlow {
    val reg =
      db.collection("workshops")
        .document(workshopId)
        .collection("garmentRates")
        .orderBy("garmentName", Query.Direction.ASCENDING)
        .limit(200)
        .addSnapshotListener { snap, error ->
          if (error != null) {
            try {
              FirestoreErrorHandler.handleFirestoreError(
                error,
                OperationType.LIST,
                "workshops/$workshopId/garmentRates",
                auth,
              )
            } catch (e: Exception) {
              close(e)
            }
            return@addSnapshotListener
          }
          val list =
            snap?.documents?.map { doc ->
              GarmentRate(
                id = doc.getString("id") ?: doc.id,
                workshopId = doc.getString("workshopId") ?: workshopId,
                garmentName = doc.getString("garmentName").orEmpty(),
                operationLabel = doc.getString("operationLabel") ?: "Full Stitching",
                ratePerPiece = doc.getDouble("ratePerPiece") ?: 0.0,
                active = doc.getBoolean("active") ?: true,
              )
            } ?: emptyList()
          CoroutineScope(Dispatchers.IO).launch {
            dao.clearGarmentRates(workshopId)
            dao.upsertGarmentRates(list.map { GarmentRateEntity.fromDomain(it) })
          }
          trySend(list)
        }
    awaitClose { reg.remove() }
  }

  fun observeProductionLive(workshopId: String, member: WorkshopMember): Flow<List<ProductionEntry>> =
    callbackFlow {
      val role = UserRole.fromString(member.role)
      val baseCol = db.collection("workshops").document(workshopId).collection("production")
      val query =
        if (role == UserRole.WORKER) {
          if (member.linkedWorkerId.isBlank()) {
            trySend(emptyList())
            awaitClose {}
            return@callbackFlow
          }
          baseCol.whereEqualTo("workerId", member.linkedWorkerId).limit(300)
        } else {
          baseCol.orderBy("workDate", Query.Direction.DESCENDING).limit(500)
        }

      val reg =
        query.addSnapshotListener { snap, error ->
          if (error != null) {
            try {
              FirestoreErrorHandler.handleFirestoreError(
                error,
                OperationType.LIST,
                "workshops/$workshopId/production",
                auth,
              )
            } catch (e: Exception) {
              close(e)
            }
            return@addSnapshotListener
          }
          val list =
            snap?.documents
              ?.map { doc ->
                ProductionEntry(
                  id = doc.getString("id") ?: doc.id,
                  workshopId = doc.getString("workshopId") ?: workshopId,
                  workerId = doc.getString("workerId").orEmpty(),
                  workerName = doc.getString("workerName").orEmpty(),
                  garmentRateId = doc.getString("garmentRateId").orEmpty(),
                  garmentName = doc.getString("garmentName").orEmpty(),
                  piecesCount = (doc.getLong("piecesCount") ?: 0L).toInt(),
                  unitRate = doc.getDouble("unitRate") ?: 0.0,
                  totalAmount = doc.getDouble("totalAmount") ?: 0.0,
                  batchNote = doc.getString("batchNote").orEmpty(),
                  workDate = doc.getString("workDate").orEmpty(),
                  loggedByUid = doc.getString("loggedByUid").orEmpty(),
                  loggedByName = doc.getString("loggedByName").orEmpty(),
                  createdAtMillis = (doc.getTimestamp("createdAt") ?: Timestamp.now()).toDate().time,
                )
              }
              ?.sortedWith(compareByDescending<ProductionEntry> { it.workDate }.thenByDescending { it.createdAtMillis })
              ?: emptyList()

          CoroutineScope(Dispatchers.IO).launch {
            dao.clearProduction(workshopId)
            dao.upsertProduction(list.map { ProductionEntity.fromDomain(it) })
          }
          trySend(list)
        }
      awaitClose { reg.remove() }
    }

  fun observePaymentsLive(
    workshopId: String,
    member: WorkshopMember,
  ): Flow<List<PaymentTransaction>> = callbackFlow {
    val role = UserRole.fromString(member.role)
    val baseCol = db.collection("workshops").document(workshopId).collection("payments")
    val query =
      if (role == UserRole.WORKER) {
        if (member.linkedWorkerId.isBlank()) {
          trySend(emptyList())
          awaitClose {}
          return@callbackFlow
        }
        baseCol.whereEqualTo("workerId", member.linkedWorkerId).limit(300)
      } else {
        baseCol.orderBy("transactionDate", Query.Direction.DESCENDING).limit(500)
      }

    val reg =
      query.addSnapshotListener { snap, error ->
        if (error != null) {
          try {
            FirestoreErrorHandler.handleFirestoreError(
              error,
              OperationType.LIST,
              "workshops/$workshopId/payments",
              auth,
            )
          } catch (e: Exception) {
            close(e)
          }
          return@addSnapshotListener
        }
        val list =
          snap?.documents
            ?.map { doc ->
              PaymentTransaction(
                id = doc.getString("id") ?: doc.id,
                workshopId = doc.getString("workshopId") ?: workshopId,
                workerId = doc.getString("workerId").orEmpty(),
                workerName = doc.getString("workerName").orEmpty(),
                type = doc.getString("type") ?: PaymentType.PAYOUT.name,
                amount = doc.getDouble("amount") ?: 0.0,
                paymentMethod = doc.getString("paymentMethod") ?: PaymentMethod.CASH.name,
                note = doc.getString("note").orEmpty(),
                transactionDate = doc.getString("transactionDate").orEmpty(),
                recordedByUid = doc.getString("recordedByUid").orEmpty(),
                recordedByName = doc.getString("recordedByName").orEmpty(),
                createdAtMillis = (doc.getTimestamp("createdAt") ?: Timestamp.now()).toDate().time,
              )
            }
            ?.sortedWith(
              compareByDescending<PaymentTransaction> { it.transactionDate }
                .thenByDescending { it.createdAtMillis }
            ) ?: emptyList()

        CoroutineScope(Dispatchers.IO).launch {
          dao.clearPayments(workshopId)
          dao.upsertPayments(list.map { PaymentEntity.fromDomain(it) })
        }
        trySend(list)
      }
    awaitClose { reg.remove() }
  }

  fun observeInvitesLive(workshopId: String, ownerUid: String): Flow<List<WorkshopInvite>> =
    callbackFlow {
      val reg =
        db.collection("workshopInvites")
          .whereEqualTo("ownerUid", ownerUid)
          .limit(100)
          .addSnapshotListener { snap, error ->
            if (error != null) {
              try {
                FirestoreErrorHandler.handleFirestoreError(
                  error,
                  OperationType.LIST,
                  "workshopInvites",
                  auth,
                )
              } catch (e: Exception) {
                close(e)
              }
              return@addSnapshotListener
            }
            val list =
              snap?.documents
                ?.map { doc ->
                  WorkshopInvite(
                    id = doc.getString("id") ?: doc.id,
                    workshopId = doc.getString("workshopId").orEmpty(),
                    workshopName = doc.getString("workshopName").orEmpty(),
                    ownerUid = doc.getString("ownerUid").orEmpty(),
                    email = doc.getString("email").orEmpty(),
                    displayName = doc.getString("displayName").orEmpty(),
                    role = doc.getString("role") ?: UserRole.WORKER.name,
                    linkedWorkerId = doc.getString("linkedWorkerId").orEmpty(),
                    active = doc.getBoolean("active") ?: true,
                  )
                }
                ?.filter { it.workshopId == workshopId } ?: emptyList()
            trySend(list)
          }
      awaitClose { reg.remove() }
    }

  fun observeMembersLive(workshopId: String): Flow<List<WorkshopMember>> = callbackFlow {
    val reg =
      db.collection("workshops")
        .document(workshopId)
        .collection("members")
        .limit(100)
        .addSnapshotListener { snap, error ->
          if (error != null) {
            try {
              FirestoreErrorHandler.handleFirestoreError(
                error,
                OperationType.LIST,
                "workshops/$workshopId/members",
                auth,
              )
            } catch (e: Exception) {
              close(e)
            }
            return@addSnapshotListener
          }
          val list =
            snap?.documents?.map { doc ->
              WorkshopMember(
                uid = doc.getString("uid") ?: doc.id,
                workshopId = doc.getString("workshopId") ?: workshopId,
                email = doc.getString("email").orEmpty(),
                displayName = doc.getString("displayName").orEmpty(),
                role = doc.getString("role") ?: UserRole.WORKER.name,
                linkedWorkerId = doc.getString("linkedWorkerId").orEmpty(),
                inviteId = doc.getString("inviteId").orEmpty(),
                active = doc.getBoolean("active") ?: true,
              )
            } ?: emptyList()
          trySend(list)
        }
    awaitClose { reg.remove() }
  }

  // ---------------------------------------------------------------------------
  // Mutations (Strict Blueprint Validation)
  // ---------------------------------------------------------------------------
  suspend fun saveWorker(
    workshop: Workshop,
    existingWorker: WorkerProfile?,
    name: String,
    phone: String,
    skillCategory: String,
    email: String,
    active: Boolean,
  ) =
    withContext(Dispatchers.IO) {
      val cleanName = name.trim().take(100)
      require(cleanName.isNotEmpty()) { "Worker name cannot be empty." }
      val cleanPhone = phone.trim().take(24)
      val cleanSkill = skillCategory.trim().ifEmpty { "Single Needle" }.take(60)
      val cleanEmail = email.trim().lowercase(Locale.ROOT).take(200)
      val workerId =
        existingWorker?.id?.takeIf { it.isNotBlank() }
          ?: "wk_${UUID.randomUUID().toString().replace("-", "").take(14)}"
      val docRef =
        db.collection("workshops").document(workshop.id).collection("workers").document(workerId)

      if (existingWorker == null) {
        val payload =
          mapOf(
            "id" to workerId,
            "workshopId" to workshop.id,
            "name" to cleanName,
            "phone" to cleanPhone,
            "skillCategory" to cleanSkill,
            "email" to cleanEmail,
            "active" to active,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        try {
          docRef.set(payload).await()
        } catch (e: Exception) {
          FirestoreErrorHandler.handleFirestoreError(
            e,
            OperationType.CREATE,
            "workshops/${workshop.id}/workers/$workerId",
            auth,
          )
        }
      } else {
        val updatePayload =
          mapOf(
            "name" to cleanName,
            "phone" to cleanPhone,
            "skillCategory" to cleanSkill,
            "email" to cleanEmail,
            "active" to active,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        try {
          docRef.update(updatePayload).await()
        } catch (e: Exception) {
          FirestoreErrorHandler.handleFirestoreError(
            e,
            OperationType.UPDATE,
            "workshops/${workshop.id}/workers/$workerId",
            auth,
          )
        }
      }

      if (cleanEmail.contains("@") && active) {
        createOrUpdateInvite(
          workshop = workshop,
          email = cleanEmail,
          displayName = cleanName,
          role = UserRole.WORKER,
          linkedWorkerId = workerId,
        )
      }
    }

  suspend fun saveGarmentRate(
    workshopId: String,
    existingRate: GarmentRate?,
    garmentName: String,
    operationLabel: String,
    ratePerPiece: Double,
    active: Boolean,
  ) =
    withContext(Dispatchers.IO) {
      val cleanGarment = garmentName.trim().take(100)
      val cleanOp = operationLabel.trim().ifEmpty { "Full Stitching" }.take(80)
      require(cleanGarment.isNotEmpty()) { "Garment name is required." }
      require(ratePerPiece >= 0.0 && ratePerPiece <= 1_000_000.0) { "Enter a valid piece rate." }

      val rateId =
        existingRate?.id?.takeIf { it.isNotBlank() }
          ?: "rt_${UUID.randomUUID().toString().replace("-", "").take(14)}"
      val docRef =
        db.collection("workshops").document(workshopId).collection("garmentRates").document(rateId)

      if (existingRate == null) {
        val payload =
          mapOf(
            "id" to rateId,
            "workshopId" to workshopId,
            "garmentName" to cleanGarment,
            "operationLabel" to cleanOp,
            "ratePerPiece" to ratePerPiece,
            "active" to active,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        try {
          docRef.set(payload).await()
        } catch (e: Exception) {
          FirestoreErrorHandler.handleFirestoreError(
            e,
            OperationType.CREATE,
            "workshops/$workshopId/garmentRates/$rateId",
            auth,
          )
        }
      } else {
        val payload =
          mapOf(
            "garmentName" to cleanGarment,
            "operationLabel" to cleanOp,
            "ratePerPiece" to ratePerPiece,
            "active" to active,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        try {
          docRef.update(payload).await()
        } catch (e: Exception) {
          FirestoreErrorHandler.handleFirestoreError(
            e,
            OperationType.UPDATE,
            "workshops/$workshopId/garmentRates/$rateId",
            auth,
          )
        }
      }
    }

  suspend fun logProductionEntry(
    workshopId: String,
    worker: WorkerProfile,
    rate: GarmentRate,
    piecesCount: Int,
    workDate: String,
    batchNote: String,
    user: FirebaseUser,
  ) =
    withContext(Dispatchers.IO) {
      require(piecesCount in 1..100_000) { "Piece count must be between 1 and 100,000." }
      val cleanDate = workDate.trim().take(16)
      require(Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(cleanDate)) {
        "Date must be YYYY-MM-DD."
      }
      val cleanNote = batchNote.trim().take(200)
      val totalAmount = piecesCount * rate.ratePerPiece
      val entryId = "pr_${UUID.randomUUID().toString().replace("-", "").take(14)}"
      val loggedByName =
        (user.displayName?.takeIf { it.isNotBlank() }
            ?: user.email?.substringBefore("@")
            ?: "Supervisor")
          .take(100)

      val payload =
        mapOf(
          "id" to entryId,
          "workshopId" to workshopId,
          "workerId" to worker.id,
          "workerName" to worker.name.take(100),
          "garmentRateId" to rate.id,
          "garmentName" to rate.garmentName.take(100),
          "piecesCount" to piecesCount,
          "unitRate" to rate.ratePerPiece,
          "totalAmount" to totalAmount,
          "batchNote" to cleanNote,
          "workDate" to cleanDate,
          "loggedByUid" to user.uid,
          "loggedByName" to loggedByName,
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      val docRef =
        db.collection("workshops").document(workshopId).collection("production").document(entryId)
      try {
        docRef.set(payload).await()
      } catch (e: Exception) {
        FirestoreErrorHandler.handleFirestoreError(
          e,
          OperationType.CREATE,
          "workshops/$workshopId/production/$entryId",
          auth,
        )
      }
    }

  suspend fun updateProductionEntry(
    workshopId: String,
    entry: ProductionEntry,
    newPiecesCount: Int,
    newBatchNote: String,
    newWorkDate: String,
  ) =
    withContext(Dispatchers.IO) {
      require(newPiecesCount in 1..100_000) { "Piece count must be between 1 and 100,000." }
      val cleanNote = newBatchNote.trim().take(200)
      val cleanDate = newWorkDate.trim().take(16)
      val totalAmount = newPiecesCount * entry.unitRate
      val docRef =
        db.collection("workshops").document(workshopId).collection("production").document(entry.id)
      try {
        docRef
          .update(
            mapOf(
              "piecesCount" to newPiecesCount,
              "totalAmount" to totalAmount,
              "batchNote" to cleanNote,
              "workDate" to cleanDate,
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
          .await()
      } catch (e: Exception) {
        FirestoreErrorHandler.handleFirestoreError(
          e,
          OperationType.UPDATE,
          "workshops/$workshopId/production/${entry.id}",
          auth,
        )
      }
    }

  suspend fun deleteProductionEntry(workshopId: String, entryId: String) =
    withContext(Dispatchers.IO) {
      val docRef =
        db.collection("workshops").document(workshopId).collection("production").document(entryId)
      try {
        docRef.delete().await()
      } catch (e: Exception) {
        FirestoreErrorHandler.handleFirestoreError(
          e,
          OperationType.DELETE,
          "workshops/$workshopId/production/$entryId",
          auth,
        )
      }
    }

  suspend fun recordPaymentTransaction(
    workshopId: String,
    worker: WorkerProfile,
    type: PaymentType,
    amount: Double,
    paymentMethod: PaymentMethod,
    note: String,
    transactionDate: String,
    user: FirebaseUser,
  ) =
    withContext(Dispatchers.IO) {
      require(amount > 0.0 && amount <= 100_000_000.0) { "Amount must be greater than zero." }
      val cleanDate = transactionDate.trim().take(16)
      require(Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(cleanDate)) { "Date must be YYYY-MM-DD." }
      val cleanNote = note.trim().take(200)
      val paymentId = "pm_${UUID.randomUUID().toString().replace("-", "").take(14)}"
      val recordedByName =
        (user.displayName?.takeIf { it.isNotBlank() }
            ?: user.email?.substringBefore("@")
            ?: "Owner")
          .take(100)

      val payload =
        mapOf(
          "id" to paymentId,
          "workshopId" to workshopId,
          "workerId" to worker.id,
          "workerName" to worker.name.take(100),
          "type" to type.name,
          "amount" to amount,
          "paymentMethod" to paymentMethod.name,
          "note" to cleanNote,
          "transactionDate" to cleanDate,
          "recordedByUid" to user.uid,
          "recordedByName" to recordedByName,
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      val docRef =
        db.collection("workshops").document(workshopId).collection("payments").document(paymentId)
      try {
        docRef.set(payload).await()
      } catch (e: Exception) {
        FirestoreErrorHandler.handleFirestoreError(
          e,
          OperationType.CREATE,
          "workshops/$workshopId/payments/$paymentId",
          auth,
        )
      }
    }

  suspend fun deletePaymentTransaction(workshopId: String, paymentId: String) =
    withContext(Dispatchers.IO) {
      val docRef =
        db.collection("workshops").document(workshopId).collection("payments").document(paymentId)
      try {
        docRef.delete().await()
      } catch (e: Exception) {
        FirestoreErrorHandler.handleFirestoreError(
          e,
          OperationType.DELETE,
          "workshops/$workshopId/payments/$paymentId",
          auth,
        )
      }
    }

  suspend fun createOrUpdateInvite(
    workshop: Workshop,
    email: String,
    displayName: String,
    role: UserRole,
    linkedWorkerId: String,
  ) =
    withContext(Dispatchers.IO) {
      require(role != UserRole.OWNER) { "Cannot invite another Owner." }
      val cleanEmail = email.trim().lowercase(Locale.ROOT).take(200)
      require(cleanEmail.contains("@")) { "Valid email address is required." }
      val cleanName = displayName.trim().ifEmpty { cleanEmail.substringBefore("@") }.take(100)
      val inviteId = deterministicInviteId(workshop.id, cleanEmail)
      val docRef = db.collection("workshopInvites").document(inviteId)

      val existing =
        try {
          docRef.get().await()
        } catch (e: Exception) {
          FirestoreErrorHandler.handleFirestoreError(
            e,
            OperationType.GET,
            "workshopInvites/$inviteId",
            auth,
          )
        }

      if (!existing.exists()) {
        val payload =
          mapOf(
            "id" to inviteId,
            "workshopId" to workshop.id,
            "workshopName" to workshop.name.take(100),
            "ownerUid" to workshop.ownerUid,
            "email" to cleanEmail,
            "displayName" to cleanName,
            "role" to role.name,
            "linkedWorkerId" to linkedWorkerId.take(128),
            "active" to true,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        try {
          docRef.set(payload).await()
        } catch (e: Exception) {
          FirestoreErrorHandler.handleFirestoreError(
            e,
            OperationType.CREATE,
            "workshopInvites/$inviteId",
            auth,
          )
        }
      } else {
        try {
          docRef
            .update(
              mapOf(
                "displayName" to cleanName,
                "role" to role.name,
                "linkedWorkerId" to linkedWorkerId.take(128),
                "active" to true,
                "workshopName" to workshop.name.take(100),
                "updatedAt" to FieldValue.serverTimestamp(),
              )
            )
            .await()
        } catch (e: Exception) {
          FirestoreErrorHandler.handleFirestoreError(
            e,
            OperationType.UPDATE,
            "workshopInvites/$inviteId",
            auth,
          )
        }
      }
    }

  suspend fun toggleMemberActive(workshopId: String, member: WorkshopMember, active: Boolean) =
    withContext(Dispatchers.IO) {
      val docRef =
        db.collection("workshops").document(workshopId).collection("members").document(member.uid)
      try {
        docRef
          .update(
            mapOf(
              "active" to active,
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
          .await()
      } catch (e: Exception) {
        FirestoreErrorHandler.handleFirestoreError(
          e,
          OperationType.UPDATE,
          "workshops/$workshopId/members/${member.uid}",
          auth,
        )
      }
    }

  suspend fun revokeInvite(inviteId: String) =
    withContext(Dispatchers.IO) {
      val docRef = db.collection("workshopInvites").document(inviteId)
      try {
        docRef.delete().await()
      } catch (e: Exception) {
        FirestoreErrorHandler.handleFirestoreError(
          e,
          OperationType.DELETE,
          "workshopInvites/$inviteId",
          auth,
        )
      }
    }

  suspend fun updateWorkshopLastBackup(workshopId: String, isoTimestamp: String) =
    withContext(Dispatchers.IO) {
      val docRef = db.collection("workshops").document(workshopId)
      try {
        docRef
          .update(
            mapOf(
              "lastBackupIso" to isoTimestamp.take(40),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
          .await()
      } catch (e: Exception) {
        FirestoreErrorHandler.handleFirestoreError(
          e,
          OperationType.UPDATE,
          "workshops/$workshopId",
          auth,
        )
      }
    }

  // ---------------------------------------------------------------------------
  // Google Drive Snapshot Restore
  // ---------------------------------------------------------------------------
  suspend fun restoreWorkshopSnapshot(
    targetWorkshop: Workshop,
    snapshot: BackupSnapshot,
    currentUser: FirebaseUser,
  ) =
    withContext(Dispatchers.IO) {
      val workshopId = targetWorkshop.id
      val wsRef = db.collection("workshops").document(workshopId)

      // 1. Delete existing child collections in dependency-safe order (production/payments first)
      deleteAllInCollection(wsRef.collection("production"), "workshops/$workshopId/production")
      deleteAllInCollection(wsRef.collection("payments"), "workshops/$workshopId/payments")
      deleteAllInCollection(wsRef.collection("workers"), "workshops/$workshopId/workers")
      deleteAllInCollection(wsRef.collection("garmentRates"), "workshops/$workshopId/garmentRates")

      // 2. Update workshop metadata
      try {
        wsRef
          .update(
            mapOf(
              "name" to snapshot.workshop.name.ifBlank { targetWorkshop.name }.take(100),
              "currencySymbol" to
                snapshot.workshop.currencySymbol.ifBlank { targetWorkshop.currencySymbol }.take(8),
              "lastBackupIso" to snapshot.exportedAtIso.take(40),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
          .await()
      } catch (e: Exception) {
        FirestoreErrorHandler.handleFirestoreError(
          e,
          OperationType.UPDATE,
          "workshops/$workshopId",
          auth,
        )
      }

      // 3. Re-create Workers & GarmentRates FIRST so Firestore exists() checks pass
      val workerBatches = snapshot.workers.chunked(350)
      for (chunk in workerBatches) {
        val batch: WriteBatch = db.batch()
        for (w in chunk) {
          val wId = sanitizeId(w.id)
          val payload =
            mapOf(
              "id" to wId,
              "workshopId" to workshopId,
              "name" to w.name.ifBlank { "Worker" }.take(100),
              "phone" to w.phone.take(24),
              "skillCategory" to w.skillCategory.ifBlank { "Single Needle" }.take(60),
              "email" to w.email.take(200),
              "active" to w.active,
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          batch.set(wsRef.collection("workers").document(wId), payload)
        }
        try {
          batch.commit().await()
        } catch (e: Exception) {
          FirestoreErrorHandler.handleFirestoreError(
            e,
            OperationType.WRITE,
            "workshops/$workshopId/workers",
            auth,
          )
        }
      }

      val rateBatches = snapshot.garmentRates.chunked(350)
      for (chunk in rateBatches) {
        val batch = db.batch()
        for (r in chunk) {
          val rId = sanitizeId(r.id)
          val payload =
            mapOf(
              "id" to rId,
              "workshopId" to workshopId,
              "garmentName" to r.garmentName.ifBlank { "Garment" }.take(100),
              "operationLabel" to r.operationLabel.ifBlank { "Stitching" }.take(80),
              "ratePerPiece" to r.ratePerPiece.coerceAtLeast(0.0),
              "active" to r.active,
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          batch.set(wsRef.collection("garmentRates").document(rId), payload)
        }
        try {
          batch.commit().await()
        } catch (e: Exception) {
          FirestoreErrorHandler.handleFirestoreError(
            e,
            OperationType.WRITE,
            "workshops/$workshopId/garmentRates",
            auth,
          )
        }
      }

      // 4. Re-create Production & Payments referencing committed Workers & Rates
      val validWorkerIds = snapshot.workers.map { sanitizeId(it.id) }.toSet()
      val validRateIds = snapshot.garmentRates.map { sanitizeId(it.id) }.toSet()

      val prodBatches =
        snapshot.productionEntries
          .filter { sanitizeId(it.workerId) in validWorkerIds && sanitizeId(it.garmentRateId) in validRateIds }
          .chunked(350)
      for (chunk in prodBatches) {
        val batch = db.batch()
        for (p in chunk) {
          val pId = sanitizeId(p.id)
          val payload =
            mapOf(
              "id" to pId,
              "workshopId" to workshopId,
              "workerId" to sanitizeId(p.workerId),
              "workerName" to p.workerName.ifBlank { "Worker" }.take(100),
              "garmentRateId" to sanitizeId(p.garmentRateId),
              "garmentName" to p.garmentName.ifBlank { "Garment" }.take(100),
              "piecesCount" to p.piecesCount.coerceIn(1, 100_000),
              "unitRate" to p.unitRate.coerceAtLeast(0.0),
              "totalAmount" to p.totalAmount.coerceAtLeast(0.0),
              "batchNote" to p.batchNote.take(200),
              "workDate" to normalizeDate(p.workDate),
              "loggedByUid" to currentUser.uid,
              "loggedByName" to p.loggedByName.ifBlank { "Restored" }.take(100),
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          batch.set(wsRef.collection("production").document(pId), payload)
        }
        try {
          batch.commit().await()
        } catch (e: Exception) {
          FirestoreErrorHandler.handleFirestoreError(
            e,
            OperationType.WRITE,
            "workshops/$workshopId/production",
            auth,
          )
        }
      }

      val payBatches =
        snapshot.paymentTransactions
          .filter { sanitizeId(it.workerId) in validWorkerIds && it.amount > 0.0 }
          .chunked(350)
      for (chunk in payBatches) {
        val batch = db.batch()
        for (pm in chunk) {
          val pmId = sanitizeId(pm.id)
          val payload =
            mapOf(
              "id" to pmId,
              "workshopId" to workshopId,
              "workerId" to sanitizeId(pm.workerId),
              "workerName" to pm.workerName.ifBlank { "Worker" }.take(100),
              "type" to PaymentType.fromString(pm.type).name,
              "amount" to pm.amount.coerceAtLeast(0.01),
              "paymentMethod" to PaymentMethod.fromString(pm.paymentMethod).name,
              "note" to pm.note.take(200),
              "transactionDate" to normalizeDate(pm.transactionDate),
              "recordedByUid" to currentUser.uid,
              "recordedByName" to pm.recordedByName.ifBlank { "Restored" }.take(100),
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          batch.set(wsRef.collection("payments").document(pmId), payload)
        }
        try {
          batch.commit().await()
        } catch (e: Exception) {
          FirestoreErrorHandler.handleFirestoreError(
            e,
            OperationType.WRITE,
            "workshops/$workshopId/payments",
            auth,
          )
        }
      }
    }

  private suspend fun deleteAllInCollection(
    colRef: com.google.firebase.firestore.CollectionReference,
    path: String,
  ) {
    val snap =
      try {
        colRef.limit(500).get().await()
      } catch (e: Exception) {
        FirestoreErrorHandler.handleFirestoreError(e, OperationType.LIST, path, auth)
      }
    for (chunk in snap.documents.chunked(350)) {
      val batch = db.batch()
      chunk.forEach { batch.delete(it.reference) }
      try {
        batch.commit().await()
      } catch (e: Exception) {
        FirestoreErrorHandler.handleFirestoreError(e, OperationType.DELETE, path, auth)
      }
    }
  }

  private fun deterministicInviteId(workshopId: String, email: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(email.toByteArray())
    val hex = digest.joinToString("") { "%02x".format(it) }.take(16)
    return "inv_${sanitizeId(workshopId).take(32)}_$hex"
  }

  private fun sanitizeId(raw: String): String =
    raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").ifBlank { "id_${UUID.randomUUID().toString().take(8)}" }
      .take(128)

  private fun normalizeDate(raw: String): String {
    if (Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(raw)) return raw
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
  }
}
