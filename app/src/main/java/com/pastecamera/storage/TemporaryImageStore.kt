package com.pastecamera.storage

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.io.File
import java.util.UUID

class TemporaryImageStore(private val context: Context) {
    private val capturesDirectory = File(context.cacheDir, "captures")
    private val preferences = context.getSharedPreferences("captures", Context.MODE_PRIVATE)

    fun createCaptureFile(): File {
        capturesDirectory.mkdirs()
        return File(capturesDirectory, "capture_${System.currentTimeMillis()}_${UUID.randomUUID()}.jpg")
    }

    fun contentUri(file: File) = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    /** Whether the capture behind one of our own [uri]s is still in the cache. */
    fun exists(uri: Uri): Boolean = uri.lastPathSegment?.let { File(capturesDirectory, it).isFile } == true

    /** Call once [file] is completely written: this is the photo that comes back when the app is opened again. */
    fun rememberCurrent(file: File) {
        val edit = preferences.edit().putString(CURRENT_CAPTURE, file.name)
        if (preferences.getString(DELETING_CAPTURE, null) == file.name) edit.remove(DELETING_CAPTURE)
        edit.apply()
    }

    /** Notes that [file] was deleted but can still be undone, so it doesn't come back if the app is closed meanwhile. */
    fun markDeleting(file: File) {
        val edit = preferences.edit().putString(DELETING_CAPTURE, file.name)
        if (preferences.getString(CURRENT_CAPTURE, null) == file.name) edit.remove(CURRENT_CAPTURE)
        edit.apply()
    }

    fun delete(file: File) {
        file.delete()
        val edit = preferences.edit()
        if (preferences.getString(CURRENT_CAPTURE, null) == file.name) edit.remove(CURRENT_CAPTURE)
        if (preferences.getString(DELETING_CAPTURE, null) == file.name) edit.remove(DELETING_CAPTURE)
        edit.apply()
    }

    /** Finishes a delete that was waiting for Undo when the app was closed. */
    fun finishInterruptedDelete() {
        preferences.getString(DELETING_CAPTURE, null)?.let { delete(File(capturesDirectory, it)) }
    }

    /** The capture the app treats as current, if its file is still there and not due for deletion. */
    fun currentCapture(): File? =
        preferences.getString(CURRENT_CAPTURE, null)
            ?.let { File(capturesDirectory, it) }
            ?.takeIf { it.isFile && it.length() > 0 && it.lastModified() > System.currentTimeMillis() - MAX_AGE_MILLIS }

    /**
     * Notes that a capture was taken from outside the app (the screenshot tile), from [takenAt] on. The earliest
     * such time is kept until the app is next left, so the app can treat those captures as part of this session.
     */
    fun markOutsideCapture(takenAt: Long) {
        if (!preferences.contains(OUTSIDE_CAPTURES_SINCE)) {
            preferences.edit().putLong(OUTSIDE_CAPTURES_SINCE, takenAt).apply()
        }
    }

    /** When the first capture taken from outside the app since it was last left started, or null if none. */
    fun outsideCapturesSince(): Long? =
        if (preferences.contains(OUTSIDE_CAPTURES_SINCE)) preferences.getLong(OUTSIDE_CAPTURES_SINCE, 0L) else null

    fun clearOutsideCaptures() {
        preferences.edit().remove(OUTSIDE_CAPTURES_SINCE).apply()
    }

    /** Captures still in the cache, newest first: the photos Join can choose from. */
    fun recentCaptures(): List<File> =
        capturesDirectory.listFiles()
            ?.filter { it.isFile && it.length() > 0 }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()

    /**
     * Deletes every capture older than 24 hours, the current one included, and the oldest ones past the limit. Then
     * sets the alarm for the next one due, so call this after each new capture. Photos saved to the gallery are
     * copies and are never touched.
     */
    fun cleanup() {
        // One at a time, or a run that started before a new capture could cancel that capture's alarm.
        synchronized(cleanupLock) {
            val files = capturesDirectory.listFiles().orEmpty().associateBy { it.name }
            val now = System.currentTimeMillis()
            val plan = planCleanup(
                images = files.values.map { CachedImage(it.name, it.lastModified()) },
                current = preferences.getString(CURRENT_CAPTURE, null),
                now = now,
                maxAge = MAX_AGE_MILLIS,
                maxCount = MAX_CAPTURES,
            )
            plan.delete.forEach { delete(files.getValue(it)) }
            plan.restamp.forEach { files.getValue(it).setLastModified(now) }
            CleanupReceiver.schedule(context, plan.nextInMillis)
            if (plan.delete.isNotEmpty()) _cleaned.tryEmit(Unit)
        }
    }

    companion object {
        private val cleanupLock = Any()
        private val _cleaned = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

        /** Fires after a cleanup deleted something, so an open screen can let go of photos that are gone. */
        val cleaned: SharedFlow<Unit> = _cleaned.asSharedFlow()

        private const val CURRENT_CAPTURE = "current_capture"
        private const val DELETING_CAPTURE = "deleting_capture"
        private const val OUTSIDE_CAPTURES_SINCE = "outside_captures_since"
        private const val MAX_CAPTURES = 20
        private const val MAX_AGE_MILLIS = 24 * 60 * 60 * 1000L
    }
}
