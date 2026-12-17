package com.pxr.cymatic.sync

import com.pxr.cymatic.sync.contract.model.AudioListResponse
import com.pxr.cymatic.sync.contract.model.CapabilitiesResponse
import com.pxr.cymatic.sync.contract.model.GetV1Audio200ResponseFilesInner
import com.pxr.cymatic.sync.contract.model.LoginRequest
import com.pxr.cymatic.sync.contract.model.PlaylistDetailResponse
import com.pxr.cymatic.sync.contract.model.PlaylistListResponse
import com.pxr.cymatic.sync.contract.model.RadioResponse
import com.pxr.cymatic.sync.http.HttpTransport
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.util.Locale

data class AudioStreamCapabilities(
    val radio: Boolean = true,
    val lyrics: Boolean = true,
    val playlists: Boolean = true,
) {
    fun toExtras(): Map<String, String> = mapOf(
        KEY_RADIO to radio.toString(),
        KEY_LYRICS to lyrics.toString(),
        KEY_PLAYLISTS to playlists.toString(),
    )

    companion object {
        const val KEY_RADIO = "cap.radio"
        const val KEY_LYRICS = "cap.lyrics"
        const val KEY_PLAYLISTS = "cap.playlists"
        const val KEY_COMPATIBILITY_ERROR = "compat.error"

        fun fromExtras(extras: Map<String, String>): AudioStreamCapabilities =
            AudioStreamCapabilities(
                radio = extras[KEY_RADIO]?.toBooleanStrictOrNull() ?: true,
                lyrics = extras[KEY_LYRICS]?.toBooleanStrictOrNull() ?: true,
                playlists = extras[KEY_PLAYLISTS]?.toBooleanStrictOrNull() ?: true,
            )

        fun fromContract(dto: CapabilitiesResponse): AudioStreamCapabilities =
            AudioStreamCapabilities(
                radio = dto.library.radio,
                lyrics = dto.library.lyrics,
                playlists = dto.playlists,
            )
    }
}

class AudioStreamClient(
    baseUrl: String,
    private val username: String,
    private val password: String,
    capabilities: AudioStreamCapabilities = AudioStreamCapabilities(),
) : RemoteLibraryClient {
    private val baseUrl = normalizeBaseUrl(baseUrl)
    private var sessionId: String? = null
    @Volatile
    private var capabilities: AudioStreamCapabilities = capabilities
    private val transport = HttpTransport(logTag = "LibrarySync", providerName = "AudioStream")

    fun authenticate() = ensureAuthenticated()

    fun checkCompatibility(): String? {
        transport.checkNotCancelled()
        val url = URI(baseUrl).resolve(PATH_HEALTH).toASCIIString()
        val connection =
            try {
                transport.open(url).apply {
                    requestMethod = "GET"
                    setRequestProperty(HEADER_API_VERSION, API_VERSION)
                }
            } catch (_: Throwable) {
                return null
            }
        transport.track(connection)
        return try {
            connection.connect()
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val supported = mutableListOf<String>()
            val supportedArr = json.optJSONArray("supportedVersions")
            if (supportedArr != null) {
                for (i in 0 until supportedArr.length()) {
                    val v = (supportedArr.opt(i) as? String)?.trim().orEmpty()
                    if (v.isNotEmpty()) supported += v
                }
            }
            val apiVersion =
                (json.opt("apiVersion") as? String)?.trim()?.takeIf { it.isNotEmpty() }
                    ?: connection.getHeaderField(HEADER_API_VERSION)?.trim()?.takeIf { it.isNotEmpty() }
            val status = (json.opt("status") as? String)?.trim().orEmpty()

            when {
                API_VERSION in supported || apiVersion == API_VERSION -> null
                supported.isNotEmpty() ->
                    "Cymatic (API $API_VERSION) is incompatible with server (supports ${supported.joinToString(", ")}) — update Cymatic"
                status == "ok" ->
                    "AudioStream server is outdated (API $API_VERSION required) — update the server"
                else -> null
            }
        } catch (_: Throwable) {
            null
        } finally {
            transport.release(connection)
        }
    }

    fun currentCapabilities(): AudioStreamCapabilities = capabilities

    fun refreshCapabilities(): AudioStreamCapabilities {
        val next = AudioStreamCapabilities.fromContract(getCapabilities())
        capabilities = next
        return next
    }

    override fun cancel() = transport.cancel()

    fun getCapabilities(): CapabilitiesResponse {
        transport.checkNotCancelled()
        val url = URI(baseUrl).resolve(PATH_CAPABILITIES).toASCIIString()
        val connection =
            transport.open(url).apply {
                requestMethod = "GET"
                setRequestProperty(HEADER_API_VERSION, API_VERSION)
            }
        transport.track(connection)
        val body =
            try {
                connection.connect()
                transport.checkResponse(connection)
                connection.inputStream.bufferedReader().use { it.readText() }
            } finally {
                transport.release(connection)
            }
        return contractJson.decodeFromString<CapabilitiesResponse>(body)
    }

    override fun getTracks(): List<RemoteTrack> {
        ensureAuthenticated()
        val result = mutableListOf<RemoteTrack>()
        var page = 1
        var hasNext: Boolean
        do {
            transport.checkNotCancelled()
            val body =
                requestString("${PATH_AUDIO_LIST}?page=$page&limit=100&sortBy=uploadedAt&sortOrder=asc")
            val parsed = contractJson.decodeFromString<AudioListResponse>(body)
            for (file in parsed.files) {
                result += parseTrack(file)
            }
            page++
            hasNext = parsed.hasNext
        } while (hasNext)
        return result
    }

    override fun getRadioTracks(trackId: String, limit: Int): List<RemoteTrack> {
        if (!capabilities.radio) {
            throw UnsupportedOperationException("Radio is disabled by the server")
        }
        ensureAuthenticated()
        val clamped = limit.coerceIn(1, 100)
        val body =
            requestString("${PATH_AUDIO_RADIO}?seed=${HttpTransport.encodeQuery(trackId)}&limit=$clamped")
        val parsed = contractJson.decodeFromString<RadioResponse>(body)
        val seen = HashSet<String>()
        val result = ArrayList<RemoteTrack>(parsed.files.size)
        for (file in parsed.files) {
            val track = parseTrack(file)
            if (track.id == trackId) continue
            if (seen.add(track.id)) {
                result += track
            }
        }
        return result
    }

    override fun fetchRadioEmbeddings(
        sinceMs: Long?,
        cursor: String?,
        limit: Int,
    ): RadioEmbeddingsPage {
        if (!capabilities.radio) {
            throw UnsupportedOperationException("Radio is disabled by the server")
        }
        ensureAuthenticated()
        val clamped = limit.coerceIn(1, 2000)
        val query = buildString {
            append("limit=").append(clamped)
            if (!cursor.isNullOrBlank()) {
                append("&cursor=").append(HttpTransport.encodeQuery(cursor))
            } else if (sinceMs != null && sinceMs > 0L) {
                append("&since=").append(sinceMs)
            }
        }
        val connection = authenticatedGet("${PATH_AUDIO_RADIO_EMBEDDINGS}?$query", binary = true)
        val bytes =
            try {
                connection.inputStream.use { it.readBytes() }
            } finally {
                transport.release(connection)
            }
        return RadioEmbeddingBinaryCodec.decode(bytes)
    }

    private fun parseTrack(item: GetV1Audio200ResponseFilesInner): RemoteTrack {
        val metadata = item.metadata
        val artists = normalizeArtists(metadata?.artists)
        val rawArtist = metadata?.artist?.trim()?.takeIf(String::isNotEmpty)
        val title =
            metadata?.title?.trim()?.takeIf(String::isNotEmpty)
                ?: item.filename.substringBeforeLast('.')
        val artist =
            rawArtist
                ?: artists.takeIf { it.isNotEmpty() }?.joinToString("; ")
                ?: "Unknown artist"
        val album =
            metadata?.album?.trim()?.takeIf(String::isNotEmpty)
                ?: "Unknown album"
        return RemoteTrack(
            id = item.id,
            durationMs = metadata?.duration
                ?.takeIf { it.isFinite() && it >= 0.0 }?.let { (it * 1000.0).toLong() },
            bitRate = metadata?.bitrate?.takeIf { it.isFinite() && it > 0.0 }?.toLong(),
            sampleRate = metadata?.sampleRate?.takeIf { it.isFinite() && it > 0.0 }?.toLong(),
            filename = item.filename,
            size = item.propertySize.toLong(),
            updatedAt = item.updatedAt,
            title = title,
            artist = artist,
            album = album,
            artists = artists,
        )
    }

    override fun getPlaylists(): List<RemotePlaylist> {
        if (!capabilities.playlists) return emptyList()
        ensureAuthenticated()
        val list =
            contractJson.decodeFromString<PlaylistListResponse>(
                requestString(PATH_PLAYLIST_LIST)
            )
        val result = mutableListOf<RemotePlaylist>()
        for (playlist in list.playlists) {
            transport.checkNotCancelled()
            val detail =
                contractJson.decodeFromString<PlaylistDetailResponse>(
                    requestString("$PATH_PLAYLIST_LIST${HttpTransport.encodeQuery(playlist.id)}")
                ).playlist
            val trackIds = detail.items.map { it.audio.id }
            result += RemotePlaylist(detail.id, detail.name, trackIds)
        }
        return result
    }

    override fun getLyrics(
        trackId: String,
        artist: String?,
        title: String?,
        refetch: Boolean,
        beforeRequest: () -> Unit,
    ): TrackLyrics {
        if (!capabilities.lyrics) return TrackLyrics.Unavailable
        val path = "v1/audio/${HttpTransport.encodeQuery(trackId)}/lyrics?format=json"
        return TrackLyrics.fromJson(
            requestJson(if (refetch) "$path&refetch=true" else path, beforeRequest)
        )
    }

    override fun openDownload(trackId: String): RemoteLibraryDownload =
        transport.wrapDownload(openTrack(trackId))

    override fun openArtwork(trackId: String, artworkId: String?): RemoteLibraryDownload {
        val connection =
            authenticatedGet(
                "v1/audio/${HttpTransport.encodeQuery(trackId)}/image",
                binary = true,
            )
        return transport.wrapDownload(connection)
    }

    override fun openStream(
        trackId: String,
        position: Long,
        length: Long,
        quality: StreamQuality,
    ): RemoteLibraryDownload {
        val range = StreamRange.header(position, length)
        val connection =
            authenticatedGet(
                "v1/audio/${HttpTransport.encodeQuery(trackId)}/stream",
                binary = true,
                range = range,
            )
        return transport.wrapRangedStream(connection, position)
    }

    private fun openTrack(trackId: String): HttpURLConnection {
        val connection =
            authenticatedGet(
                "v1/audio/${HttpTransport.encodeQuery(trackId)}/stream",
                binary = true,
            )
        if (connection.responseCode != HttpURLConnection.HTTP_OK) {
            val status = connection.responseCode
            transport.release(connection)
            throw RemoteRequestException(
                status,
                0,
                "Expected a complete audio response, received HTTP $status",
            )
        }
        return connection
    }

    private fun authenticatedGet(
        path: String,
        binary: Boolean = false,
        range: String? = null,
        beforeRequest: (() -> Unit)? = null,
    ): HttpURLConnection {
        repeat(2) { attempt ->
            ensureAuthenticated()
            transport.checkNotCancelled()
            val url = URI(baseUrl).resolve(path).toASCIIString()
            val connection =
                transport.open(url).apply {
                    requestMethod = "GET"
                    setRequestProperty("Authorization", "Bearer $sessionId")
                    setRequestProperty(HEADER_API_VERSION, API_VERSION)
                    range?.let { setRequestProperty("Range", it) }
                    if (binary) {
                        setRequestProperty("Accept", "application/octet-stream")
                        setRequestProperty("Accept-Encoding", "identity")
                    }
                }
            transport.track(connection)
            try {
                beforeRequest?.invoke()
                connection.connect()
                if (
                    connection.responseCode == HttpURLConnection.HTTP_UNAUTHORIZED && attempt == 0
                ) {
                    sessionId = null
                    transport.release(connection)
                    return@repeat
                }
                transport.checkResponse(connection)
                return connection
            } catch (error: Throwable) {
                transport.release(connection)
                throw error
            }
        }
        throw IOException("Could not renew the AudioStream session")
    }

    private fun ensureAuthenticated() {
        if (sessionId != null) return
        transport.checkNotCancelled()
        val payload = contractJson.encodeToString(LoginRequest(username = username, password = password))
        val url = URI(baseUrl).resolve(PATH_AUTH_LOGIN).toASCIIString()
        val connection =
            transport.open(url).apply {
                transport.track(this)
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty(HEADER_API_VERSION, API_VERSION)
            }
        val response =
            try {
                connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                transport.checkResponse(connection)
                connection.inputStream.bufferedReader().use { it.readText() }
            } catch (error: RemoteRequestException) {
                if (error.status == HttpURLConnection.HTTP_NOT_FOUND) {
                    val compatError = runCatching { checkCompatibility() }.getOrNull()
                    if (compatError != null) {
                        throw RemoteRequestException(HttpURLConnection.HTTP_NOT_FOUND, 0L, compatError)
                    }
                }
                throw error
            } finally {
                transport.release(connection)
            }
        sessionId = JSONObject(response).getString("sessionId")
    }

    private fun requestString(path: String, beforeRequest: (() -> Unit)? = null): String {
        val connection = authenticatedGet(path, beforeRequest = beforeRequest)
        return try {
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            transport.release(connection)
        }
    }

    private fun requestJson(path: String, beforeRequest: (() -> Unit)? = null): JSONObject =
        JSONObject(requestString(path, beforeRequest))

    companion object {
        const val API_VERSION = "v1"
        const val HEADER_API_VERSION = "X-API-Version"

        private const val PATH_HEALTH = "health"
        private const val PATH_CAPABILITIES = "v1/capabilities"
        private const val PATH_AUTH_LOGIN = "v1/auth/login"
        private const val PATH_AUDIO_LIST = "v1/audio/"
        private const val PATH_AUDIO_RADIO = "v1/audio/radio"
        private const val PATH_AUDIO_RADIO_EMBEDDINGS = "v1/audio/radio/embeddings"
        private const val PATH_PLAYLIST_LIST = "v1/playlist/"

        @OptIn(ExperimentalSerializationApi::class)
        internal val contractJson = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            explicitNulls = false
        }

        internal fun normalizeArtists(list: List<String>?): List<String> {
            if (list.isNullOrEmpty()) return emptyList()
            val seen = HashSet<String>()
            val result = ArrayList<String>(list.size)
            for (entry in list) {
                val cleaned = entry.trim()
                if (cleaned.isEmpty()) continue
                if (seen.add(cleaned.lowercase(Locale.ROOT))) {
                    result.add(cleaned)
                }
            }
            return result
        }

        internal fun parseArtists(array: JSONArray?): List<String> {
            if (array == null) return emptyList()
            val seen = HashSet<String>()
            val result = ArrayList<String>(array.length())
            for (index in 0 until array.length()) {
                val cleaned = (array.opt(index) as? String)?.trim().orEmpty()
                if (cleaned.isEmpty()) continue
                if (seen.add(cleaned.lowercase(Locale.ROOT))) {
                    result.add(cleaned)
                }
            }
            return result
        }

        fun normalizeBaseUrl(value: String): String {
            val uri = URI(value.trim())
            require(uri.scheme == "https" || uri.scheme == "http") {
                "Sync URL must use HTTP or HTTPS"
            }
            require(!uri.host.isNullOrBlank()) { "Sync URL must include a host" }
            return value.trim().trimEnd('/') + "/"
        }
    }
}
