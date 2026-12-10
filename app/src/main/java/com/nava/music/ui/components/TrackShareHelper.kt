package com.nava.music.ui.components

import android.content.ClipData
import android.content.Context
import android.content.Intent
import com.nava.music.domain.model.Track

fun shareTrackFile(
    context: Context,
    track: Track,
    chooserTitle: String,
    onError: () -> Unit = {}
) {
    try {
        val mime = track.mimeType
            .takeIf { it.isNotBlank() && it.startsWith("audio/") }
            ?: "audio/*"

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, track.contentUri)
            putExtra(Intent.EXTRA_SUBJECT, track.title)
            putExtra(Intent.EXTRA_TITLE, track.title)
            clipData = ClipData.newRawUri(track.title, track.contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val chooser = Intent.createChooser(shareIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(chooser)
    } catch (_: Throwable) {
        onError()
    }
}
