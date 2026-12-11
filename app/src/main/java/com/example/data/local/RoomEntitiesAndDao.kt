package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.data.model.GarmentRate
import com.example.data.model.PaymentTransaction
import com.example.data.model.ProductionEntry
import com.example.data.model.WorkerProfile
import com.example.data.model.Workshop
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "workshops")
data class WorkshopEntity(
  @PrimaryKey val id: String,
  val name: String,
  val currencySymbol: String,
  val ownerUid: String,
  val ownerEmail: String,
  val inviteCode: String,
  val lastBackupIso: String,
  val updatedAtMillis: Long,
) {
  fun toDomain(): Workshop =
    Workshop(
      id = id,
      name = name,
      currencySymbol = currencySymbol,
      ownerUid = ownerUid,
      ownerEmail = ownerEmail,
      inviteCode = inviteCode,
      lastBackupIso = lastBackupIso,
      updatedAtMillis = updatedAtMillis,
    )

  companion object {
    fun fromDomain(w: Workshop): WorkshopEntity =
      WorkshopEntity(
        id = w.id,
        name = w.name,
        currencySymbol = w.currencySymbol,
        ownerUid = w.ownerUid,
        ownerEmail = w.ownerEmail,
        inviteCode = w.inviteCode,
        lastBackupIso = w.lastBackupIso,
        updatedAtMillis = w.updatedAtMillis,
      )
  }
}

@Entity(tableName = "workers")
data class WorkerEntity(
  @PrimaryKey val id: String,
  val workshopId: String,
  val name: String,
  val phone: String,
  val skillCategory: String,
  val email: String,
  val active: Boolean,
) {
  fun toDomain(): WorkerProfile =
    WorkerProfile(
      id = id,
      workshopId = workshopId,
      name = name,
      phone = phone,
      skillCategory = skillCategory,
      email = email,
      active = active,
    )

  companion object {
    fun fromDomain(w: WorkerProfile): WorkerEntity =
      WorkerEntity(
        id = w.id,
        workshopId = w.workshopId,
        name = w.name,
        phone = w.phone,
        skillCategory = w.skillCategory,
        email = w.email,
        active = w.active,
      )
  }
}

@Entity(tableName = "garment_rates")
data class GarmentRateEntity(
  @PrimaryKey val id: String,
  val workshopId: String,
  val garmentName: String,
  val operationLabel: String,
  val ratePerPiece: Double,
  val active: Boolean,
) {
  fun toDomain(): GarmentRate =
    GarmentRate(
      id = id,
      workshopId = workshopId,
      garmentName = garmentName,
      operationLabel = operationLabel,
      ratePerPiece = ratePerPiece,
      active = active,
    )

  companion object {
    fun fromDomain(r: GarmentRate): GarmentRateEntity =
      GarmentRateEntity(
        id = r.id,
        workshopId = r.workshopId,
        garmentName = r.garmentName,
        operationLabel = r.operationLabel,
        ratePerPiece = r.ratePerPiece,
        active = r.active,
      )
  }
}

@Entity(tableName = "production_entries")
data class ProductionEntity(
  @PrimaryKey val id: String,
  val workshopId: String,
  val workerId: String,
  val workerName: String,
  val garmentRateId: String,
  val garmentName: String,
  val piecesCount: Int,
  val unitRate: Double,
  val totalAmount: Double,
  val batchNote: String,
  val workDate: String,
  val loggedByUid: String,
  val loggedByName: String,
  val createdAtMillis: Long,
) {
  fun toDomain(): ProductionEntry =
    ProductionEntry(
      id = id,
      workshopId = workshopId,
      workerId = workerId,
      workerName = workerName,
      garmentRateId = garmentRateId,
      garmentName = garmentName,
      piecesCount = piecesCount,
      unitRate = unitRate,
      totalAmount = totalAmount,
      batchNote = batchNote,
      workDate = workDate,
      loggedByUid = loggedByUid,
      loggedByName = loggedByName,
      createdAtMillis = createdAtMillis,
    )

  companion object {
    fun fromDomain(p: ProductionEntry): ProductionEntity =
      ProductionEntity(
        id = p.id,
        workshopId = p.workshopId,
        workerId = p.workerId,
        workerName = p.workerName,
        garmentRateId = p.garmentRateId,
        garmentName = p.garmentName,
        piecesCount = p.piecesCount,
        unitRate = p.unitRate,
        totalAmount = p.totalAmount,
        batchNote = p.batchNote,
        workDate = p.workDate,
        loggedByUid = p.loggedByUid,
        loggedByName = p.loggedByName,
        createdAtMillis = p.createdAtMillis,
      )
  }
}

@Entity(tableName = "payment_transactions")
data class PaymentEntity(
  @PrimaryKey val id: String,
  val workshopId: String,
  val workerId: String,
  val workerName: String,
  val type: String,
  val amount: Double,
  val paymentMethod: String,
  val note: String,
  val transactionDate: String,
  val recordedByUid: String,
  val recordedByName: String,
  val createdAtMillis: Long,
) {
  fun toDomain(): PaymentTransaction =
    PaymentTransaction(
      id = id,
      workshopId = workshopId,
      workerId = workerId,
      workerName = workerName,
      type = type,
      amount = amount,
      paymentMethod = paymentMethod,
      note = note,
      transactionDate = transactionDate,
      recordedByUid = recordedByUid,
      recordedByName = recordedByName,
      createdAtMillis = createdAtMillis,
    )

  companion object {
    fun fromDomain(p: PaymentTransaction): PaymentEntity =
      PaymentEntity(
        id = p.id,
        workshopId = p.workshopId,
        workerId = p.workerId,
        workerName = p.workerName,
        type = p.type,
        amount = p.amount,
        paymentMethod = p.paymentMethod,
        note = p.note,
        transactionDate = p.transactionDate,
        recordedByUid = p.recordedByUid,
        recordedByName = p.recordedByName,
        createdAtMillis = p.createdAtMillis,
      )
  }
}

@Dao
interface StitchLedgerDao {
  @Query("SELECT * FROM workshops WHERE id = :workshopId LIMIT 1")
  fun observeWorkshop(workshopId: String): Flow<WorkshopEntity?>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertWorkshop(workshop: WorkshopEntity)

  @Query("SELECT * FROM workers WHERE workshopId = :workshopId ORDER BY name ASC")
  fun observeWorkers(workshopId: String): Flow<List<WorkerEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertWorkers(items: List<WorkerEntity>)

  @Query("DELETE FROM workers WHERE workshopId = :workshopId")
  suspend fun clearWorkers(workshopId: String)

  @Query("SELECT * FROM garment_rates WHERE workshopId = :workshopId ORDER BY garmentName ASC")
  fun observeGarmentRates(workshopId: String): Flow<List<GarmentRateEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertGarmentRates(items: List<GarmentRateEntity>)

  @Query("DELETE FROM garment_rates WHERE workshopId = :workshopId")
  suspend fun clearGarmentRates(workshopId: String)

  @Query(
    "SELECT * FROM production_entries WHERE workshopId = :workshopId ORDER BY workDate DESC, createdAtMillis DESC"
  )
  fun observeProduction(workshopId: String): Flow<List<ProductionEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertProduction(items: List<ProductionEntity>)

  @Query("DELETE FROM production_entries WHERE workshopId = :workshopId")
  suspend fun clearProduction(workshopId: String)

  @Query(
    "SELECT * FROM payment_transactions WHERE workshopId = :workshopId ORDER BY transactionDate DESC, createdAtMillis DESC"
  )
  fun observePayments(workshopId: String): Flow<List<PaymentEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertPayments(items: List<PaymentEntity>)

  @Query("DELETE FROM payment_transactions WHERE workshopId = :workshopId")
  suspend fun clearPayments(workshopId: String)
}

@Database(
  entities =
    [
      WorkshopEntity::class,
      WorkerEntity::class,
      GarmentRateEntity::class,
      ProductionEntity::class,
      PaymentEntity::class,
    ],
  version = 1,
  exportSchema = false,
)
abstract class StitchLedgerDatabase : RoomDatabase() {
  abstract fun dao(): StitchLedgerDao

  companion object {
    @Volatile private var instance: StitchLedgerDatabase? = null

    fun getInstance(context: Context): StitchLedgerDatabase =
      instance
        ?: synchronized(this) {
          instance
            ?: Room.databaseBuilder(
                context.applicationContext,
                StitchLedgerDatabase::class.java,
                "stitchledger_cache.db",
              )
              .fallbackToDestructiveMigration(dropAllTables = true)
              .build()
              .also { instance = it }
        }
  }
}
