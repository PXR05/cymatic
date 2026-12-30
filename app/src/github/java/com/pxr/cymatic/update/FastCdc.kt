package com.pxr.cymatic.update

import java.io.RandomAccessFile
import java.security.MessageDigest
import kotlin.math.min

internal object FastCdc {
    const val THRESHOLD = 16384
    const val MIN_SIZE = 4096
    const val AVG_SIZE = 8192
    const val MAX_SIZE = 32768

    private const val MASK_S = 0x000000003FFF0000L
    private const val MASK_L = 0x000000000FFF0000L

    private val gear: LongArray = LongArray(256) { index ->
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("cymatic-fastcdc-v1:$index".toByteArray(Charsets.US_ASCII))
        var value = 0L
        for (i in 0 until 8) {
            value = (value shl 8) or (digest[i].toLong() and 0xFFL)
        }
        value
    }

    fun nextCutLength(data: ByteArray, offset: Int, available: Int): Int {
        if (available <= MIN_SIZE) return available

        val maxLen = min(available, MAX_SIZE)
        val normalSize = min(maxLen, AVG_SIZE)
        var fp = 0L

        for (i in MIN_SIZE until normalSize) {
            fp = (fp shl 1) + gear[data[offset + i].toInt() and 0xFF]
            if ((fp and MASK_S) == 0L) {
                return i + 1
            }
        }

        for (i in normalSize until maxLen) {
            fp = (fp shl 1) + gear[data[offset + i].toInt() and 0xFF]
            if ((fp and MASK_L) == 0L) {
                return i + 1
            }
        }

        return maxLen
    }

    fun chunkLengths(data: ByteArray, offset: Int = 0, length: Int = data.size): List<Int> {
        val result = ArrayList<Int>()
        var pos = 0
        while (pos < length) {
            val cut = nextCutLength(data, offset + pos, length - pos)
            result.add(cut)
            pos += cut
        }
        return result
    }

    fun chunkFileSlice(
        raf: RandomAccessFile,
        offset: Long,
        length: Long,
        onChunk: (chunkOffset: Long, chunkLength: Int, sha256Hex: String) -> Unit,
    ) {
        if (length <= 0L) return
        val buffer = ByteArray(MAX_SIZE * 2)
        val digest = MessageDigest.getInstance("SHA-256")
        var fileCursor = offset
        var remaining = length
        var buffered = 0

        raf.seek(offset)
        while (remaining > 0L || buffered > 0) {
            while (buffered < MAX_SIZE && remaining > 0L) {
                val toRead = min(buffer.size - buffered, remaining.toInt().coerceAtMost(buffer.size - buffered))
                val read = raf.read(buffer, buffered, toRead)
                if (read <= 0) break
                buffered += read
                remaining -= read
            }
            if (buffered == 0) break

            val cut = nextCutLength(buffer, 0, buffered)
            digest.reset()
            digest.update(buffer, 0, cut)
            onChunk(fileCursor, cut, digest.digest().toHexString())

            fileCursor += cut
            val leftover = buffered - cut
            if (leftover > 0) {
                System.arraycopy(buffer, cut, buffer, 0, leftover)
            }
            buffered = leftover
        }
    }
}

internal fun ByteArray.toHexString(): String {
    val chars = CharArray(size * 2)
    val hex = "0123456789abcdef"
    for (i in indices) {
        val b = this[i].toInt() and 0xFF
        chars[i * 2] = hex[b ushr 4]
        chars[i * 2 + 1] = hex[b and 0x0F]
    }
    return String(chars)
}
