package io.github.tgoeury.escarcelle.data.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.tgoeury.escarcelle.EscarcelleApp
import java.util.concurrent.TimeUnit

/**
 * Déclencheurs de synchro (architecture.md § 4) : après chaque saisie (regroupées sur quelques
 * secondes), à l'ouverture de l'app, et toutes les 15 minutes, dès qu'un réseau est disponible.
 * Si le serveur est injoignable, le worker se termine sans erreur : on réessaiera plus tard.
 */
object SyncScheduler {
    private const val NOW = "sync-now"
    private const val PERIODIC = "sync-periodic"
    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun soon(context: Context, delaySeconds: Long = 3) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(network)
            .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, request)
    }

    fun periodic(context: Context) {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).setConstraints(network).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(NOW)
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
    }
}

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as EscarcelleApp).container
        if (!container.prefs.current().paired) return Result.success()
        container.syncNow()
        container.afterSync()
        return Result.success()
    }
}
