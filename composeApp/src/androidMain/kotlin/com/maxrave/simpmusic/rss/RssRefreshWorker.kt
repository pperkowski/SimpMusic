package com.maxrave.simpmusic.rss

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import org.koin.core.component.KoinComponent
import org.koin.core.component.get

class RssRefreshWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params),
    KoinComponent {
    override suspend fun doWork(): Result {
        val repository = get<RssRepository>()
        repository.purgeExpiredDownloads()
        repository.refreshDue()
        return Result.success()
    }
}
