package com.pastecamera.clipboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Build

class ImageClipboard(private val context: Context) {
    private val clipboard get() = context.getSystemService(ClipboardManager::class.java)

    fun copy(uri: Uri) {
        clipboard.setPrimaryClip(ClipData.newUri(context.contentResolver, LABEL, uri))
    }

    /** Clears the clipboard only if it still holds a pastecam image, so we never wipe something the user copied since. */
    fun clearIfOurs() {
        if (clipboard.primaryClipDescription?.label == LABEL) clipboard.clearPrimaryClip()
    }

    /**
     * Clears the clipboard if it still holds a pastecam image whose file has been deleted. Android only lets the app
     * in focus look at the clipboard, so this does nothing from the background.
     */
    fun clearIfGone() {
        if (clipboard.primaryClipDescription?.label != LABEL) return
        val uri = clipboard.primaryClip?.getItemAt(0)?.uri ?: return
        val exists = runCatching { context.contentResolver.openFileDescriptor(uri, "r")?.close() }.isSuccess
        if (!exists) clipboard.clearPrimaryClip()
    }

    companion object {
        private const val LABEL = "Paste Camera image"

        // Stock Android 13+ (Pixels, emulators) shows its own "Copied" overlay on every clipboard write, so a second
        // toast would stack on it. Many OEM skins (Xiaomi HyperOS among them) drop that overlay, so they keep ours.
        val systemShowsCopyOverlay =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && Build.MANUFACTURER.equals("Google", ignoreCase = true)
    }
}
