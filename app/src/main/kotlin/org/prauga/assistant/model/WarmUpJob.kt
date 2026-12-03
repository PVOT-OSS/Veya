// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.model

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.prauga.assistant.ApplicationScope
import org.prauga.assistant.inference.api.ModelStore
import org.prauga.assistant.inference.writer.ModelWriter

/**
 * Loads the model once while the phone charges and nobody uses it, so the GPU program cache is
 * filled (it can be cleared with the app's cache, or by a driver update) and the next summary
 * starts fast. The platform's JobScheduler runs it: no extra library.
 */
@AndroidEntryPoint
class WarmUpJob : JobService() {
    @Inject lateinit var writer: ModelWriter

    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    private var running: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        running =
            scope.launch {
                try {
                    writer.warm(keepLoaded = false)
                } finally {
                    jobFinished(params, false)
                }
            }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        running?.cancel()
        return false
    }
}

/** Keeps [WarmUpJob] scheduled while a model is imported, and cancelled while none is. */
@Singleton
class WarmUpSchedule
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val store: ModelStore,
    @ApplicationScope private val scope: CoroutineScope,
) {
    fun start() {
        scope.launch {
            // Before collecting, so the empty list the store starts with doesn't cancel the job.
            store.refresh()
            store.models.map { it.isNotEmpty() }.distinctUntilChanged().collect(::update)
        }
    }

    private fun update(hasModel: Boolean) {
        val jobs = context.getSystemService(JobScheduler::class.java) ?: return
        val pending = jobs.getPendingJob(JOB_ID) != null
        if (!hasModel) {
            if (pending) jobs.cancel(JOB_ID)
            return
        }
        // Scheduling again would restart the period, so a phone opened daily would never warm.
        if (pending) return
        jobs.schedule(
            JobInfo.Builder(JOB_ID, ComponentName(context, WarmUpJob::class.java))
                .setRequiresCharging(true)
                .setRequiresDeviceIdle(true)
                .setPeriodic(TimeUnit.DAYS.toMillis(1))
                .build()
        )
    }

    private companion object {
        const val JOB_ID = 1
    }
}
