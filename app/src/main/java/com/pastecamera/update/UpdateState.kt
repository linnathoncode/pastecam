package com.pastecamera.update

/** Everything the update panel shows. */
internal data class UpdateState(
    val phase: Phase,
    val installed: String,
    /** The newer version on offer, or null. */
    val available: String? = null,
    val bytes: Long = 0,
    val percent: Int = 0,
    val checking: Boolean = false,
    /** GitHub was asked not long ago and had nothing newer. */
    val newest: Boolean = false,
    /** What went wrong with the last thing the person asked for, or null. */
    val error: String? = null,
) {
    enum class Phase {
        /** Nothing going on. There may be a newer version to offer. */
        Idle,

        /** Waiting for the person to let this app install apps, in Android's settings. */
        Permission,
        Downloading,

        /** Android has the file. The app closes when it's installed. */
        Installing,

        /** Android is asking the person whether to install it. */
        Confirming,
    }
}

/** The panel's buttons. */
internal enum class UpdatePress { Check, Update, Cancel, OpenPermission }

/** What the panel says. [main] is the button that moves the update along. */
internal data class UpdateWords(
    val title: String,
    val note: String = "",
    val main: Pair<String, UpdatePress>? = null,
    val other: Pair<String, UpdatePress>? = null,
)

internal fun UpdateState.words(): UpdateWords {
    val offer = "pastecam $available"
    return when (phase) {
        UpdateState.Phase.Permission -> UpdateWords(
            title = "Android needs your OK",
            note = "Allow pastecam to install apps, then come back. It's only asked once.",
            main = "Open the setting" to UpdatePress.OpenPermission,
            other = "Not now" to UpdatePress.Cancel,
        )

        UpdateState.Phase.Downloading ->
            UpdateWords("Getting $offer", "$percent% of ${megabytes(bytes)}", other = "Cancel" to UpdatePress.Cancel)

        UpdateState.Phase.Installing ->
            UpdateWords("Installing $offer", "pastecam closes when it's done. Open it again after that.")

        UpdateState.Phase.Confirming -> UpdateWords(
            title = "Android is asking",
            note = "Say yes in its window and pastecam closes to update. If the window is gone, ask again.",
            main = "Ask again" to UpdatePress.Update,
        )

        UpdateState.Phase.Idle -> if (available != null) {
            UpdateWords(
                title = "$offer is out",
                note = if (error == null) "You have $installed. Photos and settings stay." else "",
                main = "${if (error == null) "Update" else "Try again"} \u00b7 ${megabytes(bytes)}" to UpdatePress.Update,
            )
        } else {
            UpdateWords(
                title = "pastecam $installed",
                note = when {
                    checking -> "Checking\u2026"
                    newest && error == null -> "That's the newest version."
                    else -> ""
                },
                other = "Check for updates" to UpdatePress.Check,
            )
        }
    }
}

private fun megabytes(bytes: Long): String = String.format(java.util.Locale.ROOT, "%.1f MB", bytes / 1048576.0)

/** What went wrong, for the person holding the phone. */
internal object UpdateProblem {
    const val OFFLINE = "Couldn't reach GitHub. Check your connection and try again."
    const val BUSY = "GitHub is turning down checks from this network for now. Try again in an hour."
    const val UNREADABLE = "GitHub's answer didn't make sense. Try again later."
    const val BROKEN_DOWNLOAD = "The download didn't arrive whole. Try again."
    const val NOT_AN_APP = "Android can't read the downloaded file."
    const val NO_SPACE = "There isn't enough free space on the phone."
    const val OTHER_KEY = "This version was signed with a different key, so Android won't put it over the app you have."
    const val CANCELLED = "Not installed. The app you have is unchanged."

    // PackageInstaller's STATUS_ numbers, written out so that this stays testable off a phone.
    const val BLOCKED = 2
    const val ABORTED = 3
    const val INVALID = 4
    const val CONFLICT = 5
    const val STORAGE = 6
    const val INCOMPATIBLE = 7

    /** Android's reason for not installing, from PackageInstaller's status and message. */
    fun forStatus(status: Int, message: String?): String = when (status) {
        ABORTED -> CANCELLED
        BLOCKED -> "Android blocked the install."
        INVALID -> "Android says the file is damaged."
        CONFLICT -> OTHER_KEY
        STORAGE -> NO_SPACE
        INCOMPATIBLE -> "This version doesn't run on this phone."
        else -> "Android couldn't install it" + if (message.isNullOrEmpty()) "." else ": $message"
    }
}
