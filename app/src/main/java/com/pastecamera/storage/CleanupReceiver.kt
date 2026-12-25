package com.pastecamera.storage

// Deletes temporary photos when they are 24 hours old, without the app being open.
//
// An inexact alarm wakes this up when the oldest photo is due. Unlike a scheduled job, it still runs while the phone
// sleeps, and it needs no permission. Android may hold it back, usually by less than an hour. Alarms don't survive a
// restart, so this also runs after one, and after an update, to pick up photos from before it.

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock

class CleanupReceiver : BroadcastReceiver() {
    // At most a couple of dozen small file deletes, so it's done right here.
    override fun onReceive(context: Context, intent: Intent) = TemporaryImageStore(context).cleanup()

    companion object {
        /** Sets the one cleanup alarm to [inMillis] from now, or cancels it if that is null. */
        fun schedule(context: Context, inMillis: Long?) {
            val alarms = context.getSystemService(AlarmManager::class.java)
            val cleanup = PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, CleanupReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            if (inMillis == null) {
                alarms.cancel(cleanup)
            } else {
                // Counted from boot, so changing the phone's clock doesn't move it.
                alarms.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    SystemClock.elapsedRealtime() + inMillis,
                    cleanup,
                )
            }
        }
    }
}
