package com.pxr.cymatic.sync

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.util.Log
import com.pxr.cymatic.data.media.CymaticDatabase
import com.pxr.cymatic.data.store.RemoteSourceRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class OfflineLyricsJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        job = scope.launch {
            val retry = try {
                withContext(Dispatchers.IO) { downloadPending() }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                Log.w("OfflineLyrics", "Could not read pending lyrics downloads")
                true
            }
            jobFinished(params, retry)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        job?.cancel()
        job = null
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun downloadPending(): Boolean {
        val context = applicationContext
        val sources = eligibleSources(context)
        val enabled = sources.mapTo(mutableSetOf()) { it.id }
        val tracks = pendingDownloads(context, sources)
        var retry = false
        for (track in tracks) {
            val sourceId = track.sourceId ?: continue
            if (sourceId !in enabled) continue
            try {
                LibraryLyrics.load(context, track.id, offlineOnly = true)
            } catch (error: CancellationException) {
                throw error
            } catch (error: RemoteRequestException) {
                when {
                    error.status == 429 -> return true
                    error.status == 408 || error.status >= 500 -> {
                        retry = true
                        enabled.remove(sourceId)
                    }

                    error.status == 401 || error.status == 403 -> enabled.remove(sourceId)
                }
            } catch (_: Exception) {
                retry = true
                enabled.remove(sourceId)
            }
        }
        return retry
    }

    companion object {
        private const val JOB_ID = 0x43594C

        internal suspend fun resumeDownloads(context: Context) {
            val scheduler = context.getSystemService(JobScheduler::class.java)
            if (scheduler.getPendingJob(JOB_ID) == null &&
                pendingDownloads(context, eligibleSources(context)).isNotEmpty()
            ) {
                schedule(context)
            }
        }

        private suspend fun eligibleSources(context: Context): List<RemoteSourceConfig> =
            RemoteSourceRegistry.all(context)
                .filter { it.enabled && SyncCredentialStore.has(context, it.id) }

        private suspend fun pendingDownloads(context: Context, sources: List<RemoteSourceConfig>) =
            CymaticDatabase.getInstance(context).trackLyricsDao().pendingDownloads(
                LibraryLyrics.TIMING_VERSION,
                sources.filter { RemoteProvider.from(it.provider) == RemoteProvider.SUBSONIC }
                    .map { it.id },
                LibraryLyrics.LANGUAGE_VERSION,
            )

        internal fun schedule(context: Context) {
            val info = JobInfo.Builder(
                JOB_ID,
                ComponentName(context, OfflineLyricsJobService::class.java),
            )
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build()
            try {
                if (context.getSystemService(JobScheduler::class.java).schedule(info) !=
                    JobScheduler.RESULT_SUCCESS
                ) {
                    Log.w("OfflineLyrics", "Could not schedule lyrics downloads")
                }
            } catch (_: IllegalStateException) {
                Log.w("OfflineLyrics", "Could not schedule lyrics downloads")
            }
        }
    }
}
