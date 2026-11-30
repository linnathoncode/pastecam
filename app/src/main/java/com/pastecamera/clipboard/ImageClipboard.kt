package com.pastecamera.clipboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri

class ImageClipboard(private val context: Context) {
    private val clipboard get() = context.getSystemService(ClipboardManager::class.java)

    fun copy(uri: Uri) {
        clipboard.setPrimaryClip(ClipData.newUri(context.contentResolver, LABEL, uri))
    }

    /** Clears the clipboard only if it still holds a pastecam image, so we never wipe something the user copied since. */
    fun clearIfOurs() {
        if (clipboard.primaryClipDescription?.label == LABEL) clipboard.clearPrimaryClip()
    }

    private companion object {
        const val LABEL = "Paste Camera image"
    }
}
