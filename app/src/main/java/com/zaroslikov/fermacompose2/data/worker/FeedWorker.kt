package com.zaroslikov.fermacompose2.data.worker

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.zaroslikov.domain.repository.FeedRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * One wakeup per distinct due time across projects. A stale wakeup after pausing
 * or changing a plan is harmless: only Room decides which events are actually due.
 */
class FeedWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun feedRepository(): FeedRepository
    }

    override suspend fun doWork(): Result = try {
        val feed = EntryPointAccessors.fromApplication(applicationContext, Dependencies::class.java)
            .feedRepository()
        feed.refresh()
        val next = feed.nextTime()
        if (next != null && next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() ==
            inputData.getLong(TARGET, -1)) {
            // Device clock moved back while waiting.
            Result.retry()
        } else {
            enqueue(applicationContext, next)
            Result.success()
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e("FeedWorker", "Не удалось провести кормление", e)
        Result.retry()
    }

    companion object {
        private const val TARGET = "feed.target"

        suspend fun enqueue(context: Context, next: LocalDateTime?) {
            if (next == null) return
            val target = next.atZone(ZoneId.systemDefault()).toInstant()
            val delay = Duration.between(java.time.Instant.now(), target).toMillis().coerceAtLeast(0)
            val request = OneTimeWorkRequestBuilder<FeedWorker>()
                .setInputData(androidx.work.workDataOf(TARGET to target.toEpochMilli()))
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .build()
            withContext(Dispatchers.IO) {
                WorkManager.getInstance(context)
                    .enqueueUniqueWork("feed-${target.toEpochMilli()}", ExistingWorkPolicy.KEEP, request)
                    .result.get()
            }
        }
    }
}
