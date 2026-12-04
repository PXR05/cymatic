package com.pxr.cymatic.update

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.math.min

internal data class UpdateProgress(
    val phase: String,
    val downloadedBytes: Long,
    val totalDownloadBytes: Long,
    val totalApkBytes: Long,
    val reusedBytes: Long,
)

internal data class UpdateResult(
    val apkFile: File,
    val usedDelta: Boolean,
    val downloadedBytes: Long,
    val totalBytes: Long,
)

internal object ApkDeltaUpdater {
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val IO_BUFFER_SIZE = 32768
    private const val MIN_DELTA_SAVINGS_RATIO = 0.05

    fun resolveRedirectUrl(initialUrl: String, maxRedirects: Int = 5): String {
        var current = initialUrl
        repeat(maxRedirects + 1) {
            val connection = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept-Encoding", "identity")
            }
            try {
                val code = connection.responseCode
                if (code in 301..303 || code == 307 || code == 308) {
                    val location = connection.getHeaderField("Location")
                        ?: throw IOException("Redirect $code without Location header")
                    current = URL(URL(current), location).toString()
                } else {
                    return current
                }
            } finally {
                connection.disconnect()
            }
        }
        throw IOException("Too many redirects resolving $initialUrl")
    }

    fun downloadWithDelta(
        installedApk: File,
        apkUrl: String,
        deltaManifestUrl: String,
        outputFile: File,
        onProgress: (UpdateProgress) -> Unit = {},
    ): UpdateResult {
        onProgress(UpdateProgress("Preparing delta", 0L, 0L, 0L, 0L))

        val manifestText = fetchText(deltaManifestUrl)
        val manifest = DeltaManifest.parse(manifestText)

        val localIndex = ApkDeltaPlanner.indexLocalApk(installedApk)
        val plan = ApkDeltaPlanner.buildPlan(manifest, localIndex)

        val maxDeltaBytes = (plan.totalBytes * (1.0 - MIN_DELTA_SAVINGS_RATIO)).toLong()
        if (plan.reusedBytes <= 0L || plan.downloadBytes >= maxDeltaBytes) {
            return downloadFullApk(
                apkUrl = apkUrl,
                outputFile = outputFile,
                expectedSha256 = manifest.apkSha256,
                expectedSize = manifest.apkSize,
                onProgress = onProgress,
            )
        }

        val parentDir = outputFile.parentFile
        if (parentDir != null && !parentDir.exists()) {
            parentDir.mkdirs()
        }
        val partFile = File(parentDir, "${outputFile.name}.part")
        partFile.delete()

        var resolvedUrl = resolveRedirectUrl(apkUrl)
        var downloaded = 0L
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(IO_BUFFER_SIZE)

        onProgress(
            UpdateProgress(
                phase = "Downloading delta",
                downloadedBytes = 0L,
                totalDownloadBytes = plan.downloadBytes,
                totalApkBytes = manifest.apkSize,
                reusedBytes = plan.reusedBytes,
            )
        )

        var fallbackFullStreamed = false
        try {
            RandomAccessFile(installedApk, "r").use { localRaf ->
                BufferedOutputStream(FileOutputStream(partFile), IO_BUFFER_SIZE).use { out ->
                    for (op in plan.ops) {
                        when (op) {
                            is PatchOp.CopyLocal -> {
                                localRaf.seek(op.localOffset)
                                var remaining = op.length
                                while (remaining > 0L) {
                                    val toRead = min(buffer.size.toLong(), remaining).toInt()
                                    val read = localRaf.read(buffer, 0, toRead)
                                    if (read <= 0) {
                                        throw IOException("Unexpected EOF reading local APK at ${op.localOffset}")
                                    }
                                    out.write(buffer, 0, read)
                                    digest.update(buffer, 0, read)
                                    remaining -= read
                                }
                            }

                            is PatchOp.FetchRemote -> {
                                val rangeEnd = op.targetOffset + op.length - 1L
                                val rangeHeader = "bytes=${op.targetOffset}-$rangeEnd"
                                var connection = openRangeConnection(resolvedUrl, rangeHeader)
                                if (connection.responseCode == 403 || connection.responseCode == 410) {
                                    connection.disconnect()
                                    resolvedUrl = resolveRedirectUrl(apkUrl)
                                    connection = openRangeConnection(resolvedUrl, rangeHeader)
                                }

                                try {
                                    when (val code = connection.responseCode) {
                                        HttpURLConnection.HTTP_PARTIAL -> {
                                            copyExactBytes(
                                                input = connection.inputStream,
                                                expectedLength = op.length,
                                                buffer = buffer,
                                            ) { chunk, count ->
                                                out.write(chunk, 0, count)
                                                digest.update(chunk, 0, count)
                                                downloaded += count
                                                onProgress(
                                                    UpdateProgress(
                                                        phase = "Downloading delta",
                                                        downloadedBytes = downloaded,
                                                        totalDownloadBytes = plan.downloadBytes,
                                                        totalApkBytes = manifest.apkSize,
                                                        reusedBytes = plan.reusedBytes,
                                                    )
                                                )
                                            }
                                        }

                                        HttpURLConnection.HTTP_OK -> {
                                            out.close()
                                            val fullBytes = streamFullResponseToPart(
                                                connection = connection,
                                                partFile = partFile,
                                                expectedSize = manifest.apkSize,
                                                expectedSha256 = manifest.apkSha256,
                                                onProgress = onProgress,
                                            )
                                            promotePartFile(partFile, outputFile)
                                            fallbackFullStreamed = true
                                            return UpdateResult(
                                                apkFile = outputFile,
                                                usedDelta = false,
                                                downloadedBytes = fullBytes,
                                                totalBytes = fullBytes,
                                            )
                                        }

                                        else -> {
                                            throw IOException("Unexpected HTTP status $code for $rangeHeader")
                                        }
                                    }
                                } finally {
                                    connection.disconnect()
                                }
                            }
                        }
                    }
                    out.flush()
                }
            }

            if (!fallbackFullStreamed) {
                onProgress(
                    UpdateProgress(
                        phase = "Verifying",
                        downloadedBytes = downloaded,
                        totalDownloadBytes = plan.downloadBytes,
                        totalApkBytes = manifest.apkSize,
                        reusedBytes = plan.reusedBytes,
                    )
                )
                if (partFile.length() != manifest.apkSize) {
                    throw IOException("Patched APK size mismatch: ${partFile.length()} != ${manifest.apkSize}")
                }
                val actualSha256 = digest.digest().toHexString()
                if (actualSha256 != manifest.apkSha256) {
                    throw IOException("Patched APK SHA-256 mismatch: $actualSha256 != ${manifest.apkSha256}")
                }
                promotePartFile(partFile, outputFile)
            }

            return UpdateResult(
                apkFile = outputFile,
                usedDelta = true,
                downloadedBytes = downloaded,
                totalBytes = manifest.apkSize,
            )
        } catch (t: Throwable) {
            partFile.delete()
            throw t
        }
    }

    fun downloadFullApk(
        apkUrl: String,
        outputFile: File,
        expectedSha256: String? = null,
        expectedSize: Long? = null,
        onProgress: (UpdateProgress) -> Unit = {},
    ): UpdateResult {
        val parentDir = outputFile.parentFile
        if (parentDir != null && !parentDir.exists()) {
            parentDir.mkdirs()
        }
        val partFile = File(parentDir, "${outputFile.name}.part")
        partFile.delete()

        val resolvedUrl = resolveRedirectUrl(apkUrl)
        val connection = (URL(resolvedUrl).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Accept-Encoding", "identity")
        }

        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IOException("Failed to download APK: HTTP $code")
            }
            val total = streamFullResponseToPart(
                connection = connection,
                partFile = partFile,
                expectedSize = expectedSize,
                expectedSha256 = expectedSha256,
                onProgress = onProgress,
            )
            promotePartFile(partFile, outputFile)
            return UpdateResult(
                apkFile = outputFile,
                usedDelta = false,
                downloadedBytes = total,
                totalBytes = total,
            )
        } catch (t: Throwable) {
            partFile.delete()
            throw t
        } finally {
            connection.disconnect()
        }
    }

    private fun fetchText(url: String): String {
        val resolved = resolveRedirectUrl(url)
        val connection = (URL(resolved).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Accept-Encoding", "identity")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IOException("Failed to fetch $url: HTTP $code")
            }
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun openRangeConnection(url: String, rangeHeader: String): HttpURLConnection {
        return (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Range", rangeHeader)
            setRequestProperty("Accept-Encoding", "identity")
        }
    }

    private inline fun copyExactBytes(
        input: InputStream,
        expectedLength: Long,
        buffer: ByteArray,
        onBytes: (ByteArray, Int) -> Unit,
    ) {
        var remaining = expectedLength
        while (remaining > 0L) {
            val toRead = min(buffer.size.toLong(), remaining).toInt()
            val read = input.read(buffer, 0, toRead)
            if (read <= 0) {
                throw IOException("Short read from range response: missing $remaining bytes")
            }
            onBytes(buffer, read)
            remaining -= read
        }
    }

    private fun streamFullResponseToPart(
        connection: HttpURLConnection,
        partFile: File,
        expectedSize: Long?,
        expectedSha256: String?,
        onProgress: (UpdateProgress) -> Unit,
    ): Long {
        val contentLength = connection.contentLengthLong.takeIf { it > 0L } ?: (expectedSize ?: 0L)
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(IO_BUFFER_SIZE)
        var downloaded = 0L

        BufferedOutputStream(FileOutputStream(partFile), IO_BUFFER_SIZE).use { out ->
            connection.inputStream.use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                    digest.update(buffer, 0, read)
                    downloaded += read
                    onProgress(
                        UpdateProgress(
                            phase = "Downloading",
                            downloadedBytes = downloaded,
                            totalDownloadBytes = contentLength,
                            totalApkBytes = contentLength,
                            reusedBytes = 0L,
                        )
                    )
                }
            }
            out.flush()
        }

        if (expectedSize != null && partFile.length() != expectedSize) {
            throw IOException("Downloaded APK size mismatch: ${partFile.length()} != $expectedSize")
        }
        if (expectedSha256 != null) {
            val actualSha = digest.digest().toHexString()
            if (actualSha != expectedSha256) {
                throw IOException("Downloaded APK SHA-256 mismatch: $actualSha != $expectedSha256")
            }
        }
        return downloaded
    }

    private fun promotePartFile(partFile: File, outputFile: File) {
        if (outputFile.exists()) {
            outputFile.delete()
        }
        if (!partFile.renameTo(outputFile)) {
            partFile.copyTo(outputFile, overwrite = true)
            partFile.delete()
        }
    }
}
