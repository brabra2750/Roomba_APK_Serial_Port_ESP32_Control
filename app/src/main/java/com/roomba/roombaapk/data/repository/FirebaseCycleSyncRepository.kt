package com.roomba.roombaapk.data.repository

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.roomba.roombaapk.data.local.CleaningCycleEntity
import com.roomba.roombaapk.data.local.CleaningCycleRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

data class CycleSyncResult(val message: String, val transferred: Int = 0)

data class RemoteCycleSnapshot(
    val entries: List<CleaningCycleEntity>,
    val resetAtMillis: Long
)

class FirebaseCycleSyncRepository(context: Context) {
    private val appContext = context.applicationContext
    private val cycles = CleaningCycleRepository(appContext)

    val isConfigured: Boolean
        get() = runCatching { FirebaseApp.getApps(appContext).isNotEmpty() }.getOrDefault(false)

    val currentEmail: String?
        get() = runCatching { firebaseAuth()?.currentUser?.email }.getOrNull()

    private fun firebaseAuth(): FirebaseAuth? =
        if (isConfigured) FirebaseAuth.getInstance() else null

    suspend fun signIn(email: String, password: String): Result<String> = runCatching {
        val auth = firebaseAuth() ?: error("Hmm... Il semble y avoir une erreur avec la synchronisation... Réessayer plus tard.")
        auth.signInWithEmailAndPassword(email.trim(), password).await()
        auth.currentUser?.email ?: email.trim()
    }

    suspend fun createAccount(email: String, password: String): Result<String> = runCatching {
        val auth = firebaseAuth() ?: error("Hmm... Il semble y avoir une erreur avec la synchronisation... Réessayer plus tard.")
        auth.createUserWithEmailAndPassword(email.trim(), password).await()
        auth.currentUser?.email ?: email.trim()
    }

    fun signOut() {
        firebaseAuth()?.signOut()
    }

    suspend fun clearRemoteCycles(): Result<Unit> = historyOperationMutex.withLock {
        runCatching {
            val userId = if (isConfigured) firebaseAuth()?.currentUser?.uid else null
            if (userId == null) return@runCatching
            val firestore = FirebaseFirestore.getInstance()
            val userDocument = firestore.collection("users").document(userId)
            val resetAt = System.currentTimeMillis()
            // Empêche un téléphone resté hors ligne de restaurer les anciens cycles.
            userDocument.collection("metadata").document("sync")
                .set(mapOf("historyResetAt" to resetAt)).await()

            val collection = userDocument.collection("cycles")
            while (true) {
                val page = collection.limit(450).get().await()
                if (page.isEmpty) break
                val batch = firestore.batch()
                page.documents.forEach { document -> batch.delete(document.reference) }
                batch.commit().await()
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeRemoteCycles(): Flow<RemoteCycleSnapshot> = callbackFlow {
        val user = firebaseAuth()?.currentUser
        if (user == null) {
            close()
            return@callbackFlow
        }
        val userDocument = FirebaseFirestore.getInstance().collection("users").document(user.uid)
        val cycleCollection = userDocument.collection("cycles")
        var hasCycleSnapshot = false
        var cycleEntries: List<CleaningCycleEntity> = emptyList()
        var resetAtMillis: Long? = null

        fun publishSnapshot() {
            val resetAt = resetAtMillis ?: return
            if (hasCycleSnapshot) {
                trySend(RemoteCycleSnapshot(cycleEntries.filter { it.timestampMillis > resetAt }, resetAt))
            }
        }

        val cyclesRegistration = cycleCollection.addSnapshotListener { snapshot, error ->
            if (error != null) {
                close(error)
            } else if (snapshot != null) {
                cycleEntries = snapshot.documents.mapNotNull { document ->
                    val time = document.getLong("timestampMillis") ?: return@mapNotNull null
                    CleaningCycleEntity(
                        id = document.id,
                        timestampMillis = time,
                        modeLabel = document.getString("modeLabel").orEmpty(),
                        durationSec = (document.getLong("durationSec") ?: 0L).toInt(),
                        areaM2 = (document.getDouble("areaM2") ?: 0.0).toFloat(),
                        batteryDelta = (document.getLong("batteryDelta") ?: 0L).toInt(),
                        statusLabel = document.getString("statusLabel").orEmpty(),
                        isSuccess = document.getBoolean("isSuccess") ?: true,
                        errorMessage = document.getString("errorMessage"),
                        isSynced = true
                    )
                }
                hasCycleSnapshot = true
                publishSnapshot()
            }
        }
        val metadataRegistration = userDocument.collection("metadata").document("sync")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                } else {
                    resetAtMillis = snapshot?.getLong("historyResetAt") ?: 0L
                    publishSnapshot()
                }
            }
        awaitClose {
            cyclesRegistration.remove()
            metadataRegistration.remove()
        }
    }

    suspend fun sync(): CycleSyncResult {
        if (!isConfigured) return CycleSyncResult("La synchonisation n’est pas encore configuré.")
        val user = firebaseAuth()?.currentUser ?: return CycleSyncResult("Connectez-vous pour synchroniser.")
        return historyOperationMutex.withLock {
            runCatching {
                val firestore = FirebaseFirestore.getInstance()
                val userDocument = firestore.collection("users").document(user.uid)
                val resetAtMillis = userDocument.collection("metadata").document("sync")
                    .get().await().getLong("historyResetAt") ?: 0L
                val collection = userDocument.collection("cycles")
                cycles.deleteAtOrBefore(resetAtMillis)
                var transferred = 0

                cycles.pendingSync().filter { it.timestampMillis > resetAtMillis }.forEach { local ->
                    val document = collection.document(local.id)
                    val existing = document.get().await()
                    if (!existing.exists()) document.set(local.toCloudMap()).await()
                    cycles.markSynced(local.id)
                    transferred++
                }

                val remoteSnapshot = collection.get().await()
                val staleDocuments = remoteSnapshot.documents.filter { document ->
                    (document.getLong("timestampMillis") ?: Long.MIN_VALUE) <= resetAtMillis
                }
                staleDocuments.chunked(450).forEach { stalePage ->
                    val batch = firestore.batch()
                    stalePage.forEach { document -> batch.delete(document.reference) }
                    batch.commit().await()
                }
                val remoteEntries = remoteSnapshot.documents.mapNotNull { document ->
                    val time = document.getLong("timestampMillis") ?: return@mapNotNull null
                    if (time <= resetAtMillis) return@mapNotNull null
                    CleaningCycleEntity(
                        id = document.id,
                        timestampMillis = time,
                        modeLabel = document.getString("modeLabel").orEmpty(),
                        durationSec = (document.getLong("durationSec") ?: 0L).toInt(),
                        areaM2 = (document.getDouble("areaM2") ?: 0.0).toFloat(),
                        batteryDelta = (document.getLong("batteryDelta") ?: 0L).toInt(),
                        statusLabel = document.getString("statusLabel").orEmpty(),
                        isSuccess = document.getBoolean("isSuccess") ?: true,
                        errorMessage = document.getString("errorMessage"),
                        isSynced = true
                    )
                }
                cycles.replaceSyncedRemote(remoteEntries, resetAtMillis)
                CycleSyncResult("Synchronisation terminée", transferred + remoteEntries.size)
            }.getOrElse { error ->
                CycleSyncResult("Échec de synchronisation : ${error.localizedMessage ?: "erreur réseau"}")
            }
        }
    }

    private fun CleaningCycleEntity.toCloudMap(): Map<String, Any?> = mapOf(
        "timestampMillis" to timestampMillis,
        "modeLabel" to modeLabel,
        "durationSec" to durationSec,
        "areaM2" to areaM2.toDouble(),
        "batteryDelta" to batteryDelta,
        "statusLabel" to statusLabel,
        "isSuccess" to isSuccess,
        "errorMessage" to errorMessage
    )

    private companion object {
        val historyOperationMutex = Mutex()
    }
}

class HistorySyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repository = FirebaseCycleSyncRepository(applicationContext)
        if (!repository.isConfigured || repository.currentEmail == null) return Result.success()
        val result = repository.sync()
        return if (result.message.startsWith("Échec")) Result.retry() else Result.success()
    }
}

object HistorySyncScheduler {
    private const val UNIQUE_WORK_NAME = "roomba_history_sync"

    fun schedule(context: Context, intervalMinutes: Int) {
        val interval = intervalMinutes.coerceAtLeast(15).toLong()
        val work = PeriodicWorkRequestBuilder<HistorySyncWorker>(interval, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            work
        )
    }

    fun syncSoon(context: Context) {
        val request = OneTimeWorkRequestBuilder<HistorySyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueue(request)
    }
}
