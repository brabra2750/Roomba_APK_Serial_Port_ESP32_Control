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
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

data class CycleSyncResult(val message: String, val transferred: Int = 0)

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
        val auth = firebaseAuth() ?: error("Ajoutez app/google-services.json pour configurer Firebase.")
        auth.signInWithEmailAndPassword(email.trim(), password).await()
        auth.currentUser?.email ?: email.trim()
    }

    suspend fun createAccount(email: String, password: String): Result<String> = runCatching {
        val auth = firebaseAuth() ?: error("Ajoutez app/google-services.json pour configurer Firebase.")
        auth.createUserWithEmailAndPassword(email.trim(), password).await()
        auth.currentUser?.email ?: email.trim()
    }

    fun signOut() {
        firebaseAuth()?.signOut()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeRemoteCycles(): Flow<List<CleaningCycleEntity>> = callbackFlow {
        val user = firebaseAuth()?.currentUser
        if (user == null) {
            close()
            return@callbackFlow
        }
        val registration = FirebaseFirestore.getInstance()
            .collection("users").document(user.uid).collection("cycles")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                } else if (snapshot != null) {
                    val entries = snapshot.documents.mapNotNull { document ->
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
                    trySend(entries)
                }
            }
        awaitClose { registration.remove() }
    }

    suspend fun sync(): CycleSyncResult {
        if (!isConfigured) return CycleSyncResult("Firebase n’est pas encore configuré.")
        val user = firebaseAuth()?.currentUser ?: return CycleSyncResult("Connectez-vous pour synchroniser.")
        return runCatching {
            val collection = FirebaseFirestore.getInstance()
                .collection("users").document(user.uid).collection("cycles")
            var transferred = 0

            cycles.pendingSync().forEach { local ->
                val document = collection.document(local.id)
                val existing = document.get().await()
                if (!existing.exists()) document.set(local.toCloudMap()).await()
                cycles.markSynced(local.id)
                transferred++
            }

            val remoteEntries = collection.get().await().documents.mapNotNull { document ->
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
            cycles.mergeRemote(remoteEntries)
            CycleSyncResult("Synchronisation terminée", transferred + remoteEntries.size)
        }.getOrElse { error ->
            CycleSyncResult("Échec de synchronisation : ${error.localizedMessage ?: "erreur réseau"}")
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
