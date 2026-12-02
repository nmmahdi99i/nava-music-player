package com.nava.music.data.local

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.Charset

class LyricsHelper(private val context: Context) {

    private val lyricsDir: File
        get() = File(context.filesDir, "track_lyrics").apply {
            if (!exists()) mkdirs()
        }

    suspend fun loadLyrics(trackId: Long, contentUri: Uri): String? = withContext(Dispatchers.IO) {
        val localFile = File(lyricsDir, "lyrics_$trackId.txt")
        if (localFile.exists()) {
            val text = runCatching { localFile.readText(Charsets.UTF_8) }.getOrNull()?.trim()
            if (!text.isNullOrBlank()) return@withContext text
        }
        extractEmbeddedId3Lyrics(contentUri)?.trim()?.takeIf { it.isNotBlank() }
    }

    suspend fun saveCustomLyrics(trackId: Long, lyricsText: String) = withContext(Dispatchers.IO) {
        val localFile = File(lyricsDir, "lyrics_$trackId.txt")
        val cleaned = lyricsText.trim()
        if (cleaned.isEmpty()) {
            if (localFile.exists()) localFile.delete()
        } else {
            localFile.writeText(cleaned, Charsets.UTF_8)
        }
    }

    private fun extractEmbeddedId3Lyrics(uri: Uri): String? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val header = ByteArray(10)
                if (stream.read(header) < 10) return null
                if (header[0] != 'I'.code.toByte() ||
                    header[1] != 'D'.code.toByte() ||
                    header[2] != '3'.code.toByte()
                ) return null

                val majorVersion = header[3].toInt() and 0xFF
                val tagSize = ((header[6].toInt() and 0x7F) shl 21) or
                    ((header[7].toInt() and 0x7F) shl 14) or
                    ((header[8].toInt() and 0x7F) shl 7) or
                    (header[9].toInt() and 0x7F)

                val safeSize = tagSize.coerceIn(0, 1_500_000)
                if (safeSize <= 10) return null

                val tagBytes = ByteArray(safeSize)
                var readTotal = 0
                while (readTotal < safeSize) {
                    val r = stream.read(tagBytes, readTotal, safeSize - readTotal)
                    if (r <= 0) break
                    readTotal += r
                }

                var pos = 0
                val hasExtHeader = (header[5].toInt() and 0x40) != 0
                if (hasExtHeader && readTotal >= 4) {
                    val extSize = if (majorVersion == 4) {
                        ((tagBytes[0].toInt() and 0x7F) shl 21) or
                            ((tagBytes[1].toInt() and 0x7F) shl 14) or
                            ((tagBytes[2].toInt() and 0x7F) shl 7) or
                            (tagBytes[3].toInt() and 0x7F)
                    } else {
                        ((tagBytes[0].toInt() and 0xFF) shl 24) or
                            ((tagBytes[1].toInt() and 0xFF) shl 16) or
                            ((tagBytes[2].toInt() and 0xFF) shl 8) or
                            (tagBytes[3].toInt() and 0xFF) + 4
                    }
                    pos += extSize.coerceAtLeast(0)
                }

                while (pos + 10 <= readTotal) {
                    if (tagBytes[pos] == 0.toByte()) break
                    val frameId = String(tagBytes, pos, 4, Charsets.ISO_8859_1)
                    val frameSize = if (majorVersion == 4) {
                        ((tagBytes[pos + 4].toInt() and 0x7F) shl 21) or
                            ((tagBytes[pos + 5].toInt() and 0x7F) shl 14) or
                            ((tagBytes[pos + 6].toInt() and 0x7F) shl 7) or
                            (tagBytes[pos + 7].toInt() and 0x7F)
                    } else {
                        ((tagBytes[pos + 4].toInt() and 0xFF) shl 24) or
                            ((tagBytes[pos + 5].toInt() and 0xFF) shl 16) or
                            ((tagBytes[pos + 6].toInt() and 0xFF) shl 8) or
                            (tagBytes[pos + 7].toInt() and 0xFF)
                    }
                    pos += 10
                    if (frameSize <= 0 || pos + frameSize > readTotal) break

                    if (frameId == "USLT") {
                        return decodeUsltFrame(tagBytes, pos, frameSize)
                    }
                    pos += frameSize
                }
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun decodeUsltFrame(data: ByteArray, offset: Int, length: Int): String? {
        if (length <= 5) return null
        val encoding = data[offset].toInt() and 0xFF
        var cursor = offset + 4
        val end = offset + length

        val charset: Charset = when (encoding) {
            1 -> Charsets.UTF_16
            2 -> Charsets.UTF_16BE
            3 -> Charsets.UTF_8
            else -> Charsets.ISO_8859_1
        }
        val isTwoByteNull = encoding == 1 || encoding == 2

        if (isTwoByteNull) {
            while (cursor + 1 < end) {
                if (data[cursor] == 0.toByte() && data[cursor + 1] == 0.toByte()) {
                    cursor += 2
                    break
                }
                cursor += 2
            }
        } else {
            while (cursor < end) {
                if (data[cursor] == 0.toByte()) {
                    cursor += 1
                    break
                }
                cursor += 1
            }
        }

        if (cursor >= end) return null
        return String(data, cursor, end - cursor, charset)
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .trim()
    }
}
