package com.pastecamera.storage

// Decides which temporary photos are due for deletion, and when to look again. No Android in here.

/** A photo in the temporary cache. [savedAt] is wall-clock time, like the file's own date. */
internal data class CachedImage(val name: String, val savedAt: Long)

/**
 * [delete] and [restamp] are file names. [restamp] holds photos dated in the future, which happens when the phone's
 * clock was put back: they get today's date, or they would outlive the limit. [nextInMillis] is how long until the
 * next photo is due, or null if none are left.
 */
internal data class CleanupPlan(val delete: Set<String>, val restamp: Set<String>, val nextInMillis: Long?)

/** Every photo goes once it is [maxAge] old. Beyond [maxCount], the oldest go early, except the [current] one. */
internal fun planCleanup(
    images: List<CachedImage>,
    current: String?,
    now: Long,
    maxAge: Long,
    maxCount: Int,
): CleanupPlan {
    val (delete, keep) = images
        .sortedByDescending { it.savedAt }
        .withIndex()
        .partition { (index, image) ->
            now - image.savedAt >= maxAge || (index >= maxCount && image.name != current)
        }
    val (future, dated) = keep.map { it.value }.partition { it.savedAt > now + CLOCK_SLACK_MILLIS }
    val nextInMillis = (dated.map { it.savedAt + maxAge - now } + future.map { maxAge }).minOrNull()
    return CleanupPlan(
        delete = delete.map { it.value.name }.toSet(),
        restamp = future.map { it.name }.toSet(),
        nextInMillis = nextInMillis,
    )
}

/** Small clock corrections are ignored: they keep a photo at most this much longer. */
private const val CLOCK_SLACK_MILLIS = 5 * 60 * 1000L
