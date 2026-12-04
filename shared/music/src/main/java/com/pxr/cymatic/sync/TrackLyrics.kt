package com.pxr.cymatic.sync

import org.json.JSONArray
import org.json.JSONObject

data class LyricWord(
    val textStart: Int,
    val textEnd: Int,
    val startMs: Long,
    val endMs: Long? = null,
)

data class LyricLine(
    val text: String,
    val startMs: Long,
    val endMs: Long? = null,
    val words: List<LyricWord> = emptyList(),
)

data class TrackLyrics(
    val plainText: String? = null,
    val lines: List<LyricLine> = emptyList(),
    val instrumental: Boolean = false,
    val attribution: String? = null,
    val languageTag: String? = null,
) {
    internal fun toJson(): String =
        JSONObject()
            .put(
                "status", when {
                    instrumental -> "instrumental"
                    lines.isNotEmpty() -> "synced"
                    plainText != null -> "plain"
                    else -> "unavailable"
                }
            )
            .put("plainText", plainText)
            .put("language", languageTag)
            .put("attribution", attribution?.let { JSONObject().put("name", it) })
            .put("lines", JSONArray().apply {
                lines.forEach { line ->
                    put(
                        JSONObject()
                            .put("text", line.text)
                            .put("startMs", line.startMs)
                            .put("endMs", line.endMs)
                            .put("words", JSONArray().apply {
                                line.words.forEach { word ->
                                    put(
                                        JSONObject()
                                            .put(
                                                "text",
                                                line.text.substring(word.textStart, word.textEnd)
                                            )
                                            .put("textStart", word.textStart)
                                            .put("startMs", word.startMs)
                                            .put("endMs", word.endMs)
                                    )
                                }
                            })
                    )
                }
            })
            .toString()

    companion object {
        internal val Unavailable = TrackLyrics()

        internal fun fromJson(json: JSONObject): TrackLyrics {
            val status = json.getString("status")
            val timed = json.getJSONArray("lines")
            val lines = buildList {
                for (index in 0 until timed.length()) {
                    val line = timed.getJSONObject(index)
                    val text = line.getString("text")
                    val start = line.getLong("startMs")
                    val end = line.optLong("endMs", -1L).takeIf { it > start }
                    add(LyricLine(text, start, end, parseWords(text, line.optJSONArray("words"))))
                }
            }.sortedBy { it.startMs }
            return TrackLyrics(
                plainText = json.lyricText("plainText"),
                lines = lines,
                instrumental = status == "instrumental",
                attribution = json.optJSONObject("attribution")?.lyricText("name"),
                languageTag = json.lyricText("language") ?: json.lyricText("lang"),
            )
        }

        private fun parseWords(text: String, words: JSONArray?): List<LyricWord> {
            if (words == null) return emptyList()
            return buildList {
                var offset = 0
                for (index in 0 until words.length()) {
                    val word = words.optJSONObject(index) ?: continue
                    val token = word.optString("text")
                    if (token.isEmpty()) continue
                    val textStart = if (word.has("textStart")) word.optInt("textStart", -1)
                    else text.indexOf(token, offset)
                    if (textStart < offset || !text.startsWith(token, textStart)) {
                        return emptyList()
                    }
                    val start = word.optLong("startMs", -1L)
                    if (start < 0L) continue
                    offset = textStart + token.length
                    val end = word.optLong("endMs", -1L).takeIf { it > start }
                    add(LyricWord(textStart, offset, start, end))
                }
            }
        }
    }
}

internal fun JSONObject.lyricText(key: String): String? =
    (opt(key) as? String)?.takeIf { it.isNotBlank() }
