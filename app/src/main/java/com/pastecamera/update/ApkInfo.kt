package com.pastecamera.update

/** What Android reads out of an APK, or knows about the installed app. */
internal data class ApkInfo(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    /** SHA-256 of each signing certificate. Empty when Android couldn't read them. */
    val signers: Set<String>,
) {
    /**
     * Why this APK can't go over the [installed] app, or null when it can. Android checks the same things itself;
     * asking first gives a reason a person can read.
     */
    fun problemOver(installed: ApkInfo): String? = when {
        packageName != installed.packageName -> "The file on GitHub is a different app."
        signers.isNotEmpty() && installed.signers.isNotEmpty() && signers != installed.signers -> UpdateProblem.OTHER_KEY
        versionCode <= installed.versionCode -> "The file on GitHub isn't newer than the app you have."
        else -> null
    }
}
