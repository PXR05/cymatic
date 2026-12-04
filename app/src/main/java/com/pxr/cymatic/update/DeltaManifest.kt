package com.pxr.cymatic.update

import org.json.JSONObject

internal data class DeltaChunk(
    val offset: Long,
    val length: Int,
    val sha256: String,
)

internal data class DeltaManifest(
    val format: Int,
    val apkName: String,
    val apkSize: Long,
    val apkSha256: String,
    val chunks: List<DeltaChunk>,
) {
    companion object {
        private val SHA256_REGEX = Regex("^[0-9a-f]{64}$")

        fun parse(jsonText: String): DeltaManifest {
            val json = JSONObject(jsonText)
            val format = json.optInt("format", -1)
            require(format == 1) { "Unsupported delta manifest format: $format" }

            val apkName = json.optString("apkName", "")
            require(apkName.isNotBlank()) { "Missing apkName in delta manifest" }

            val apkSize = json.optLong("apkSize", -1L)
            require(apkSize > 0L) { "Invalid apkSize in delta manifest: $apkSize" }

            val apkSha256 = json.optString("apkSha256", "").lowercase()
            require(SHA256_REGEX.matches(apkSha256)) { "Invalid apkSha256 in delta manifest" }

            val chunksJson = json.optJSONArray("chunks")
                ?: throw IllegalArgumentException("Missing chunks array in delta manifest")

            val chunks = ArrayList<DeltaChunk>(chunksJson.length())
            var offset = 0L
            for (i in 0 until chunksJson.length()) {
                val entry = chunksJson.getString(i)
                val colon = entry.indexOf(':')
                require(colon > 0) { "Malformed chunk entry at index $i" }
                val length = entry.substring(0, colon).toInt()
                require(length > 0) { "Invalid chunk length at index $i: $length" }
                val sha256 = entry.substring(colon + 1).lowercase()
                require(SHA256_REGEX.matches(sha256)) { "Invalid chunk hash at index $i" }
                chunks.add(DeltaChunk(offset = offset, length = length, sha256 = sha256))
                offset += length.toLong()
            }

            require(offset == apkSize) {
                "Delta manifest chunk total ($offset) does not match apkSize ($apkSize)"
            }

            return DeltaManifest(
                format = format,
                apkName = apkName,
                apkSize = apkSize,
                apkSha256 = apkSha256,
                chunks = chunks,
            )
        }
    }
}
