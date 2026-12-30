package com.pxr.cymatic.update

import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max

internal data class ZipEntryLayout(
    val headerOffset: Long,
    val dataOffset: Long,
    val compressedSize: Long,
    val compressionMethod: Int,
)

internal data class FileSegment(
    val offset: Long,
    val length: Long,
    val isFastCdcCandidate: Boolean,
)

internal object ApkZipLayout {
    private const val EOCD_SIG = 0x06054b50
    private const val CD_SIG = 0x02014b50
    private const val LFH_SIG = 0x04034b50

    fun parseZipLayout(raf: RandomAccessFile): List<ZipEntryLayout>? {
        val size = raf.length()
        if (size < 22L) return null

        val tailStart = max(0L, size - 65557L)
        val tailLen = (size - tailStart).toInt()
        val tail = ByteArray(tailLen)
        raf.seek(tailStart)
        raf.readFully(tail)

        var eocdRel = -1
        for (i in tailLen - 22 downTo 0) {
            if (
                tail[i] == 0x50.toByte() &&
                tail[i + 1] == 0x4B.toByte() &&
                tail[i + 2] == 0x05.toByte() &&
                tail[i + 3] == 0x06.toByte()
            ) {
                eocdRel = i
                break
            }
        }
        if (eocdRel < 0) return null

        val eocdOffset = tailStart + eocdRel
        val eocdBuf = ByteBuffer.wrap(tail, eocdRel, tailLen - eocdRel).order(ByteOrder.LITTLE_ENDIAN)
        if (eocdBuf.int != EOCD_SIG) return null

        val diskNum = eocdBuf.short.toInt() and 0xFFFF
        val cdDisk = eocdBuf.short.toInt() and 0xFFFF
        val diskEntries = eocdBuf.short.toInt() and 0xFFFF
        val totalEntries = eocdBuf.short.toInt() and 0xFFFF
        val cdSize = eocdBuf.int.toLong() and 0xFFFFFFFFL
        val cdOffset = eocdBuf.int.toLong() and 0xFFFFFFFFL

        if (
            diskNum != 0 ||
            cdDisk != 0 ||
            diskEntries == 0xFFFF ||
            totalEntries == 0xFFFF ||
            cdSize == 0xFFFFFFFFL ||
            cdOffset == 0xFFFFFFFFL
        ) {
            return null
        }

        if (cdOffset + cdSize > eocdOffset || cdSize > Int.MAX_VALUE) {
            return null
        }

        val cdBytes = ByteArray(cdSize.toInt())
        raf.seek(cdOffset)
        raf.readFully(cdBytes)
        val cdBuf = ByteBuffer.wrap(cdBytes).order(ByteOrder.LITTLE_ENDIAN)

        val lfhHeader = ByteArray(30)
        val entries = ArrayList<ZipEntryLayout>(totalEntries)
        var cursor = 0
        for (i in 0 until totalEntries) {
            if (cursor + 46 > cdBytes.size) return null
            cdBuf.position(cursor)
            if (cdBuf.int != CD_SIG) return null

            cdBuf.position(cursor + 10)
            val compressionMethod = cdBuf.short.toInt() and 0xFFFF
            cdBuf.position(cursor + 20)
            val compressedSize = cdBuf.int.toLong() and 0xFFFFFFFFL
            cdBuf.position(cursor + 28)
            val nameLen = cdBuf.short.toInt() and 0xFFFF
            val extraLen = cdBuf.short.toInt() and 0xFFFF
            val commentLen = cdBuf.short.toInt() and 0xFFFF
            cdBuf.position(cursor + 42)
            val localHeaderOffset = cdBuf.int.toLong() and 0xFFFFFFFFL

            if (compressedSize == 0xFFFFFFFFL || localHeaderOffset == 0xFFFFFFFFL) {
                return null
            }
            if (localHeaderOffset + 30L > size) return null

            raf.seek(localHeaderOffset)
            raf.readFully(lfhHeader)
            val lfhBuf = ByteBuffer.wrap(lfhHeader).order(ByteOrder.LITTLE_ENDIAN)
            if (lfhBuf.int != LFH_SIG) return null
            lfhBuf.position(26)
            val lfhNameLen = lfhBuf.short.toInt() and 0xFFFF
            val lfhExtraLen = lfhBuf.short.toInt() and 0xFFFF
            val dataOffset = localHeaderOffset + 30L + lfhNameLen + lfhExtraLen
            if (dataOffset + compressedSize > size) return null

            entries.add(
                ZipEntryLayout(
                    headerOffset = localHeaderOffset,
                    dataOffset = dataOffset,
                    compressedSize = compressedSize,
                    compressionMethod = compressionMethod,
                )
            )
            cursor += 46 + nameLen + extraLen + commentLen
        }

        entries.sortBy { it.headerOffset }
        return entries
    }

    fun segmentFile(raf: RandomAccessFile): List<FileSegment> {
        val size = raf.length()
        if (size <= 0L) return emptyList()

        val entries = parseZipLayout(raf)
            ?: return listOf(FileSegment(0L, size, size >= FastCdc.THRESHOLD))

        val segments = ArrayList<FileSegment>(entries.size * 2 + 2)
        var cursor = 0L
        for (entry in entries) {
            if (entry.headerOffset < cursor) {
                return listOf(FileSegment(0L, size, size >= FastCdc.THRESHOLD))
            }
            if (entry.headerOffset > cursor) {
                val gapLen = entry.headerOffset - cursor
                segments.add(FileSegment(cursor, gapLen, gapLen >= FastCdc.THRESHOLD))
            }

            val headerLen = entry.dataOffset - entry.headerOffset
            if (headerLen > 0L) {
                segments.add(FileSegment(entry.headerOffset, headerLen, false))
            }

            if (entry.compressedSize > 0L) {
                val canFastCdc =
                    entry.compressionMethod == 0 && entry.compressedSize >= FastCdc.THRESHOLD
                segments.add(FileSegment(entry.dataOffset, entry.compressedSize, canFastCdc))
            }

            cursor = entry.dataOffset + entry.compressedSize
        }

        if (cursor < size) {
            val tailLen = size - cursor
            segments.add(FileSegment(cursor, tailLen, tailLen >= FastCdc.THRESHOLD))
        }

        return segments
    }
}
