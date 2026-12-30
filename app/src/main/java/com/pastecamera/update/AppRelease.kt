package com.pastecamera.update

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** A release on GitHub that has an APK in it. */
internal data class AppRelease(
    val version: String,
    val url: String,
    val bytes: Long,
    /** What GitHub says the file's SHA-256 is, or null when it doesn't say. */
    val sha256: String?,
) {
    fun toJson(): String =
        JSONObject().put("version", version).put("url", url).put("bytes", bytes).put("sha256", sha256).toString()

    companion object {
        /** v1.2.3, or 1.2. Tags that look like anything else aren't app versions. */
        private val VERSION = Regex("v?(\\d{1,4})\\.(\\d{1,3})(?:\\.(\\d{1,3}))?")
        private val SHA256 = Regex("sha256:([0-9a-fA-F]{64})")
        private const val MAX_BYTES = 300L * 1024 * 1024

        /** What [toJson] wrote, or null when there's nothing usable. */
        fun fromJson(json: String?): AppRelease? = try {
            json?.let(::JSONObject)?.run {
                AppRelease(getString("version"), getString("url"), getLong("bytes"), if (has("sha256")) getString("sha256") else null)
            }
        } catch (e: JSONException) {
            null
        }

        /**
         * The newest release above the [installed] version that a phone can install, or null.
         *
         * @param json GitHub's list of releases (GET /repos/OWNER/NAME/releases)
         * @param repo OWNER/NAME. Files anywhere else are ignored.
         */
        fun newest(json: String, repo: String, installed: String): AppRelease? {
            var best: AppRelease? = null
            for (release in JSONArray(json).objects()) {
                if (release.optBoolean("draft") || release.optBoolean("prerelease")) continue
                val tag = release.optString("tag_name")
                if (!VERSION.matches(tag)) continue
                val version = tag.removePrefix("v")
                if (compare(version, best?.version ?: installed) <= 0) continue
                best = apkIn(release.optJSONArray("assets"), version, repo) ?: best
            }
            return best
        }

        private fun apkIn(assets: JSONArray?, version: String, repo: String): AppRelease? {
            val from = "https://github.com/$repo/releases/download/"
            for (asset in assets?.objects().orEmpty()) {
                val url = asset.optString("browser_download_url")
                val bytes = asset.optLong("size")
                if (!asset.optString("name").endsWith(".apk", ignoreCase = true)) continue
                if (asset.optString("state", "uploaded") != "uploaded") continue
                if (!url.startsWith(from, ignoreCase = true) || bytes !in 1..MAX_BYTES) continue
                val digest = SHA256.matchEntire(asset.optString("digest"))?.groupValues?.get(1)?.lowercase()
                return AppRelease(version, url, bytes, digest)
            }
            return null
        }

        private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull(::optJSONObject)

        /** Above 0 when [a] is the newer version. Something that isn't a version is older than everything. */
        fun compare(a: String, b: String): Int {
            val x = numbers(a)
            val y = numbers(b)
            return x.indices.firstOrNull { x[it] != y[it] }?.let { x[it].compareTo(y[it]) } ?: 0
        }

        private fun numbers(version: String): List<Int> =
            VERSION.matchEntire(version)?.groupValues?.drop(1)?.map { it.toIntOrNull() ?: 0 } ?: listOf(-1, -1, -1)
    }
}
