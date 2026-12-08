package com.example.core.updater

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.core.datastore.UserPreferencesRepository
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

class UpdateCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefsRepo = UserPreferencesRepository(applicationContext)
        val prefs = prefsRepo.preferencesFlow.first()

        // Throttle API calls to avoid unnecessary GitHub API usage (min 12h interval)
        val elapsedMs = System.currentTimeMillis() - prefs.lastUpdateCheckTimestamp
        if (elapsedMs < TimeUnit.HOURS.toMillis(12)) {
            return Result.success()
        }

        val manager = UpdateManager(applicationContext)
        val state = manager.checkForUpdates(
            owner = prefs.githubOwner,
            repo = prefs.githubRepo,
            includePrereleases = prefs.includeBetaUpdates
        )
        prefsRepo.recordUpdateCheck()

        return when (state) {
            is UpdateUiState.Error -> if (state.isRateLimited) Result.success() else Result.retry()
            else -> Result.success()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "mscan_periodic_github_update_check"

        fun schedulePeriodicCheck(context: Context) {
            runCatching {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
                val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(24, TimeUnit.HOURS)
                    .setConstraints(constraints)
                    .build()
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
            }
        }
    }
}
