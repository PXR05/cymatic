package com.pxr.cymatic.sync

import android.content.Context
import android.net.ConnectivityManager
import android.os.SystemClock
import androidx.room.withTransaction
import com.pxr.cymatic.data.media.CymaticDatabase
import com.pxr.cymatic.data.media.TrackLyricsEntity
import com.pxr.cymatic.data.store.RemoteSourceRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException

object LibraryLyrics {
    internal const val TIMING_VERSION = 1
    internal const val LANGUAGE_VERSION = 2
    private val requests = Mutex()
    private val pacer = LyricsRequestPacer(SystemClock::elapsedRealtime, Thread::sleep)

    suspend fun load(context: Context, audioId: Long): TrackLyrics =
        load(context, audioId, offlineOnly = false)

    suspend fun refetch(context: Context, audioId: Long): TrackLyrics =
        load(context, audioId, offlineOnly = false, refetch = true)

    internal suspend fun load(
        context: Context,
        audioId: Long,
        offlineOnly: Boolean,
        refetch: Boolean = false,
    ): TrackLyrics =
        withContext(Dispatchers.IO) {
            val database = CymaticDatabase.getInstance(context)
            val audioDao = database.audioDao()
            val lyricsDao = database.trackLyricsDao()
            val initial = audioDao.getAudio(audioId) ?: return@withContext unavailable(refetch)
            val cached = if (refetch) null else lyricsDao.get(audioId, initial.dateModified)
            if (cached != null && (cached.isCurrent(context, initial.sourceId) ||
                        (!offlineOnly && context.getSystemService(ConnectivityManager::class.java)
                            ?.activeNetwork == null))
            ) {
                return@withContext cached.decode()
            }
            try {
                requests.withLock {
                    val track = audioDao.getAudio(audioId) ?: return@withLock unavailable(refetch)
                    val sourceId = track.sourceId ?: return@withLock unavailable(refetch)
                    val remoteId = track.remoteId ?: return@withLock unavailable(refetch)
                    val saved = if (refetch) null else lyricsDao.get(audioId, track.dateModified)
                    if (saved != null && saved.isCurrent(context, sourceId)) {
                        return@withLock saved.decode()
                    }
                    if (offlineOnly && track.offlineUri == null) return@withLock TrackLyrics.Unavailable
                    val source = RemoteSourceRegistry.get(sourceId, context)?.takeIf { it.enabled }
                        ?: return@withLock saved?.decode() ?: unavailable(refetch)
                    val client =
                        RemoteLibraries.client(context, source.toSource(), ClientPurpose.LYRICS)
                    val lyrics = try {
                        runInterruptible {
                            client.getLyrics(
                                remoteId,
                                track.artist,
                                track.title,
                                refetch,
                                pacer::awaitSlot
                            )
                        }
                    } catch (error: RemoteRequestException) {
                        if (error.status == 429) pacer.defer(error.retryAfterMillis)
                        throw error
                    }
                    val upgraded =
                        if (lyrics == TrackLyrics.Unavailable) saved?.decode() ?: lyrics else lyrics
                    database.withTransaction {
                        if (audioDao.getAudio(audioId)?.dateModified == track.dateModified) {
                            lyricsDao.save(
                                TrackLyricsEntity(
                                    audioId,
                                    track.dateModified,
                                    upgraded.toJson(),
                                    LANGUAGE_VERSION
                                )
                            )
                        }
                    }
                    upgraded
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (offlineOnly || cached == null) throw error
                cached.decode()
            }
        }

    private fun TrackLyricsEntity.decode(): TrackLyrics =
        TrackLyrics.fromJson(JSONObject(payload))

    private suspend fun TrackLyricsEntity.isCurrent(context: Context, sourceId: String?): Boolean =
        when {
            timingVersion >= LANGUAGE_VERSION -> true
            timingVersion < TIMING_VERSION -> false
            else -> {
                val provider = sourceId?.let { RemoteSourceRegistry.get(it, context)?.provider }
                provider?.let(RemoteProvider::from) != RemoteProvider.SUBSONIC
            }
        }

    private fun unavailable(refetch: Boolean): TrackLyrics {
        if (refetch) throw IOException("The lyrics source is unavailable")
        return TrackLyrics.Unavailable
    }
}

internal class LyricsRequestPacer(
    private val now: () -> Long,
    private val sleep: (Long) -> Unit,
) {
    private var nextRequestAt = now() + REQUEST_INTERVAL_MS

    fun awaitSlot() {
        var remaining = nextRequestAt - now()
        while (remaining > 0L) {
            sleep(remaining)
            remaining = nextRequestAt - now()
        }
        nextRequestAt = now() + REQUEST_INTERVAL_MS
    }

    fun defer(retryAfterMillis: Long) {
        nextRequestAt = maxOf(nextRequestAt, now() + retryAfterMillis)
    }

    private companion object {
        const val REQUEST_INTERVAL_MS = 2_001L
    }
}
