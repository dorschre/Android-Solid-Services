package com.pondersource.androidsolidservices.workers

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.pondersource.solidandroidapi.Authenticator
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.IOException

@HiltWorker
class TokenRefreshWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted workerParams: WorkerParameters,
    private val authenticator: Authenticator,
) : CoroutineWorker(context, workerParams) {

    override suspend fun doWork(): Result {
        if (!authenticator.isUserAuthorized()) {
            return Result.success()
        }
        if (!authenticator.needsTokenRefresh()) {
            return Result.success()
        }
        return try {
            val tokenResponse = authenticator.performTokenRefresh()
            if (tokenResponse != null) {
                Result.success()
            } else {
                Result.failure()
            }
        } catch (e: IOException) {
            Result.retry()
        }
    }
}
