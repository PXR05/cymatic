package com.pxr.cymatic.sync

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.pxr.cymatic.data.media.AudioEntity
import com.pxr.cymatic.data.media.AudioRepository
import com.pxr.cymatic.data.media.CymaticDatabase
import com.pxr.cymatic.data.media.LibraryChanges
import com.pxr.cymatic.data.media.PlaylistEntity
import com.pxr.cymatic.data.media.PlaylistRepository
import com.pxr.cymatic.data.store.LibrarySyncSettings
import com.pxr.cymatic.data.store.RemoteSourceRegistry
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

internal object RemoteLibraryRepository {
    private val mutex = Mutex()

    suspend fun restore(context: Context) {
        val configs = RemoteSourceRegistry.all(context)
        val knownIds = configs.mapTo(mutableSetOf()) { it.id }
        File(context.filesDir, "library-catalogs")
            .listFiles()
            .orEmpty()
            .filter { it.isFile && it.extension == "json" && it.nameWithoutExtension !in knownIds }
            .forEach { it.delete() }
        RadioEmbeddingStore.deleteOrphans(context, knownIds)

        val needsRefresh = mutableListOf<String>()
        configs.forEach { config ->
            val source = config.toSource()
            val catalog = SyncCatalogStore.read(context, source)
            if (catalog != null) {
                publish(context, source, catalog)
            }
            if (
                config.enabled &&
                SyncCatalogStore.needsMetadataRefresh(context, source) &&
                SyncCredentialStore.has(context, source.id)
            ) {
                needsRefresh += source.id
            }
        }
        needsRefresh.forEach { sourceId ->
            LibraryCatalogManager.refresh(context, sourceId)
        }
    }

    fun uri(key: RemoteLibraryItemKey): Uri =
        Uri.Builder().scheme("cymatic").authority(key.sourceId).appendPath(key.remoteId).build()

    fun isReadable(context: Context, value: String): Boolean = runCatching {
        val uri = Uri.parse(value)
        if (uri.scheme == "file") File(requireNotNull(uri.path)).isFile
        else context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
    }
        .getOrDefault(false)

    suspend fun publish(context: Context, source: RemoteLibrarySource, catalog: RemoteCatalog) =
        mutex.withLock {
            val database = CymaticDatabase.getInstance(context)
            val audioDao = database.audioDao()
            val playlistDao = database.playlistDao()
            val old = audioDao.getRemoteAudio(source.id).associateBy { it.remoteId }
            val offline = mutableMapOf<String, String>()
            val managed =
                ManagedSyncStorage(File(context.filesDir, "library-downloads/${source.id}"))
            collectOffline(managed, source.id, catalog, offline)
            val directory = LibrarySyncSettings.getSyncDirectory()
            val config = RemoteSourceRegistry.get(source.id, context)
            if (directory.isNotBlank() && config != null) {
                runCatching {
                    val mediaUris = mutableMapOf<String, String>()
                    val collection = android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                    runCatching {
                        context.contentResolver
                            .query(
                                collection,
                                arrayOf("_id", "_data"),
                                null,
                                null,
                                null,
                            )
                            ?.use { cursor ->
                                while (cursor.moveToNext()) cursor.getString(1)?.let { path ->
                                    mediaUris[path] =
                                        android.content.ContentUris.withAppendedId(
                                            collection,
                                            cursor.getLong(0),
                                        )
                                            .toString()
                                }
                            }
                    }
                    val (safStorage, _) = SyncStorages.forSource(context, config, directory)
                    collectOffline(
                        safStorage,
                        source.id,
                        catalog,
                        offline,
                        mediaUris,
                    )
                }
            }
            val records =
                catalog.tracks.map { track ->
                    val key = source.itemKey(track.id)
                    val previous = old[track.id]
                    val version = track.updatedAt.hashCode().toLong()
                    val local =
                        offline[track.id]
                            ?: previous?.offlineUri?.takeIf {
                                previous.dateModified == version && isReadable(context, it)
                            }
                    AudioEntity(
                        id = key.audioId(),
                        uri = uri(key).toString(),
                        size = track.size.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
                        title = track.title,
                        artist = track.artist,
                        album = track.album,
                        duration = track.durationMs ?: previous?.duration,
                        bitRate = track.bitRate ?: previous?.bitRate,
                        sampleRate = track.sampleRate ?: previous?.sampleRate,
                        format = remoteMimeType(track.filename),
                        artworkUri = LibraryArtworkProvider.uri(context, key, version).toString(),
                        dateModified = version,
                        sourceId = source.id,
                        remoteId = track.id,
                        offlineUri = local,
                    )
                }
            LibrarySyncSettings.migrateSyncPlaylistIds(source.id)
            val mappings = LibrarySyncSettings.getSyncPlaylistIds(source.id).toMutableMap()
            val disambiguationLabel =
                source.displayName.ifBlank {
                    Uri.parse(source.address).host ?: source.provider
                }
            database.withTransaction {
                audioDao.upsertAudio(records)
                val byUri =
                    audioDao.getAllAudio().filter { it.sourceId == null }.associateBy { it.uri }
                records.forEach { record ->
                    record.offlineUri?.let(byUri::get)?.let { legacy ->
                        playlistDao.remapAudio(legacy.id, record.id)
                    }
                }
                val keepIds = records.mapTo(mutableSetOf()) { it.id }
                audioDao.deleteByIds(
                    old.values.filter { it.id !in keepIds && it.offlineUri == null }.map { it.id }
                )
                val usedNames =
                    playlistDao.getPlaylists().associateBy { it.name.lowercase() }.toMutableMap()
                catalog.playlists.forEach { playlist ->
                    val existing =
                        playlistDao.getRemotePlaylist(source.id, playlist.id)
                            ?: mappings[playlist.id]?.let { playlistDao.getPlaylist(it) }
                    var name =
                        if (playlist.id == UNFILED_PLAYLIST_ID) {
                            "Not in playlists · $disambiguationLabel"
                        } else {
                            playlist.name.ifBlank { "Unnamed playlist" }
                        }
                    val base = name
                    var suffix = 1
                    while (usedNames[name.lowercase()]?.id?.let { it != existing?.id } == true) {
                        name =
                            "$base ($disambiguationLabel${if (suffix > 1) " $suffix" else ""})"
                        suffix++
                    }
                    val entity =
                        PlaylistEntity(
                            id = existing?.id ?: 0L,
                            name = name,
                            createdAt = existing?.createdAt ?: catalog.refreshedAt,
                            updatedAt = catalog.refreshedAt,
                            sourceId = source.id,
                            remoteId = playlist.id,
                        )
                    val id =
                        if (existing == null) playlistDao.insertPlaylist(entity)
                        else {
                            playlistDao.updatePlaylist(entity)
                            existing.id
                        }
                    mappings[playlist.id] = id
                    usedNames[name.lowercase()] = entity.copy(id = id)
                    val ids =
                        playlist.trackIds
                            .map { source.itemKey(it).audioId() }
                            .filter { it in keepIds }
                            .distinct()
                    playlistDao.replacePlaylistItems(id, ids, catalog.refreshedAt)
                }
                val remoteIds = catalog.playlists.mapTo(mutableSetOf()) { it.id }
                playlistDao
                    .getPlaylists()
                    .filter { it.sourceId == source.id && it.remoteId !in remoteIds }
                    .forEach { playlistDao.deletePlaylist(it.id) }
            }
            LibrarySyncSettings.setSyncPlaylistIds(
                mappings.filterKeys { id -> catalog.playlists.any { it.id == id } },
                source.id,
            )
            AudioRepository.getInstance(context).invalidate()
            PlaylistRepository.getInstance(context).invalidate()
            LibraryChanges.notifyChanged()
            if (records.any { record ->
                    val previous = old[record.remoteId]
                    record.offlineUri != null &&
                            (previous?.offlineUri == null || previous.dateModified != record.dateModified)
                }
            ) {
                OfflineLyricsJobService.schedule(context)
            }
        }

    private fun collectOffline(
        storage: SyncStorage,
        sourceId: String,
        catalog: RemoteCatalog,
        results: MutableMap<String, String>,
        mediaUris: Map<String, String> = emptyMap(),
    ) {
        val value = storage.readText(".cymatic-sync.json") ?: return
        val owner = org.json.JSONObject(value).optString("sourceId")
        if (owner.isNotBlank() && owner != sourceId) return
        val tracks = catalog.tracks.associateBy { it.id }
        SyncManifestStore.decode(value).forEach { (path, entry) ->
            val track = tracks[entry.remoteId] ?: return@forEach
            if (
                !path.substringAfterLast('/').startsWith(".cymatic-sync-") &&
                entry.matches(track) &&
                storage.size(path) == entry.localSize
            ) {
                val mediaUri = storage.absolutePath(path)?.let(mediaUris::get)
                (mediaUri ?: storage.documentUri(path)?.toString())?.let { results[track.id] = it }
            }
        }
    }
}
