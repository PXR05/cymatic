package com.pxr.cymatic.update

import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import kotlin.math.min

internal data class LocalSpan(
    val offset: Long,
    val length: Int,
)

internal sealed interface PatchOp {
    val targetOffset: Long
    val length: Long

    data class CopyLocal(
        override val targetOffset: Long,
        val localOffset: Long,
        override val length: Long,
    ) : PatchOp

    data class FetchRemote(
        override val targetOffset: Long,
        override val length: Long,
    ) : PatchOp
}

internal data class DeltaPlan(
    val ops: List<PatchOp>,
    val totalBytes: Long,
    val reusedBytes: Long,
    val downloadBytes: Long,
    val rangeRequestCount: Int,
)

internal object ApkDeltaPlanner {
    private const val STREAM_BUFFER_SIZE = 32768

    fun indexLocalApk(apkFile: File): Map<String, LocalSpan> {
        val index = HashMap<String, LocalSpan>()
        RandomAccessFile(apkFile, "r").use { raf ->
            val segments = ApkZipLayout.segmentFile(raf)
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(STREAM_BUFFER_SIZE)

            for (segment in segments) {
                if (segment.isFastCdcCandidate) {
                    FastCdc.chunkFileSlice(raf, segment.offset, segment.length) { chunkOffset, chunkLen, sha256 ->
                        index.putIfAbsent(sha256, LocalSpan(chunkOffset, chunkLen))
                    }
                } else if (segment.length in 1L..Int.MAX_VALUE.toLong()) {
                    digest.reset()
                    raf.seek(segment.offset)
                    var remaining = segment.length
                    while (remaining > 0L) {
                        val toRead = min(buffer.size.toLong(), remaining).toInt()
                        val read = raf.read(buffer, 0, toRead)
                        if (read <= 0) break
                        digest.update(buffer, 0, read)
                        remaining -= read
                    }
                    if (remaining == 0L) {
                        index.putIfAbsent(
                            digest.digest().toHexString(),
                            LocalSpan(segment.offset, segment.length.toInt()),
                        )
                    }
                }
            }
        }
        return index
    }

    fun buildPlan(
        manifest: DeltaManifest,
        localIndex: Map<String, LocalSpan>,
        mergeGapBytes: Int = 8192,
    ): DeltaPlan {
        val rawOps = ArrayList<PatchOp>(manifest.chunks.size)
        for (chunk in manifest.chunks) {
            val match = localIndex[chunk.sha256]
            if (match != null && match.length == chunk.length) {
                rawOps.add(
                    PatchOp.CopyLocal(
                        targetOffset = chunk.offset,
                        localOffset = match.offset,
                        length = chunk.length.toLong(),
                    )
                )
            } else {
                rawOps.add(
                    PatchOp.FetchRemote(
                        targetOffset = chunk.offset,
                        length = chunk.length.toLong(),
                    )
                )
            }
        }

        val coalescedFetches = ArrayList<PatchOp>(rawOps.size)
        var i = 0
        while (i < rawOps.size) {
            val op = rawOps[i]
            if (op is PatchOp.CopyLocal) {
                coalescedFetches.add(op)
                i++
                continue
            }

            val fetchStart = op.targetOffset
            var fetchEnd = op.targetOffset + op.length
            var j = i + 1
            while (j < rawOps.size) {
                val next = rawOps[j]
                if (next is PatchOp.FetchRemote) {
                    fetchEnd = next.targetOffset + next.length
                    j++
                } else {
                    var gapBytes = 0L
                    var k = j
                    while (k < rawOps.size && rawOps[k] is PatchOp.CopyLocal) {
                        gapBytes += rawOps[k].length
                        if (gapBytes > mergeGapBytes) break
                        k++
                    }
                    if (k < rawOps.size && rawOps[k] is PatchOp.FetchRemote && gapBytes <= mergeGapBytes) {
                        fetchEnd = rawOps[k].targetOffset + rawOps[k].length
                        j = k + 1
                    } else {
                        break
                    }
                }
            }
            coalescedFetches.add(PatchOp.FetchRemote(fetchStart, fetchEnd - fetchStart))
            i = j
        }

        val finalOps = ArrayList<PatchOp>(coalescedFetches.size)
        for (op in coalescedFetches) {
            val prev = finalOps.lastOrNull()
            if (
                op is PatchOp.CopyLocal &&
                prev is PatchOp.CopyLocal &&
                prev.targetOffset + prev.length == op.targetOffset &&
                prev.localOffset + prev.length == op.localOffset
            ) {
                finalOps[finalOps.lastIndex] = prev.copy(length = prev.length + op.length)
            } else {
                finalOps.add(op)
            }
        }

        var reusedBytes = 0L
        var downloadBytes = 0L
        var rangeCount = 0
        for (op in finalOps) {
            when (op) {
                is PatchOp.CopyLocal -> reusedBytes += op.length
                is PatchOp.FetchRemote -> {
                    downloadBytes += op.length
                    rangeCount++
                }
            }
        }

        return DeltaPlan(
            ops = finalOps,
            totalBytes = manifest.apkSize,
            reusedBytes = reusedBytes,
            downloadBytes = downloadBytes,
            rangeRequestCount = rangeCount,
        )
    }
}
