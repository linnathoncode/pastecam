package com.pastecamera.update

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val REPO = "someone/theapp"
private const val FILES = "https://github.com/someone/theapp/releases/download/"
private const val SHA = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"

internal fun asset(name: String, url: String, size: Long): JSONObject =
    JSONObject().put("name", name).put("browser_download_url", url).put("size", size)
        .put("state", "uploaded").put("digest", "sha256:$SHA")

internal fun release(tag: String, vararg assets: JSONObject): JSONObject =
    JSONObject().put("tag_name", tag).put("draft", false).put("prerelease", false).put("assets", JSONArray(assets.toList()))

/** Which release on GitHub gets offered, from GitHub's own list. */
class AppReleaseTest {
    private fun withApk(tag: String) = release(tag, asset("theapp.apk", "$FILES$tag/theapp.apk", 1000))

    private fun newest(installed: String, vararg releases: JSONObject) =
        AppRelease.newest(JSONArray(releases.toList()).toString(), REPO, installed)

    @Test
    fun `offers a newer version with its file`() {
        assertEquals(AppRelease("0.2.0", FILES + "v0.2.0/theapp.apk", 1000, SHA), newest("0.1.0", withApk("v0.2.0")))
    }

    @Test
    fun `offers nothing for the same or an older version`() {
        assertNull(newest("0.22.0", withApk("v0.22.0")))
        assertNull(newest("0.22.0", withApk("v0.21.9")))
        assertNull(newest("0.22.0"))
    }

    @Test
    fun `picks the highest version whatever the order`() {
        assertEquals("0.10.0", newest("0.2.0", withApk("v0.9.0"), withApk("v0.10.0"), withApk("v0.3.0"))?.version)
    }

    @Test
    fun `compares numbers, not text`() {
        assertTrue(AppRelease.compare("0.10.0", "0.9.9") > 0)
        assertTrue(AppRelease.compare("1.0", "0.99.99") > 0)
        assertEquals(0, AppRelease.compare("1.2", "v1.2.0"))
        assertTrue(AppRelease.compare("0.0.1", "not a version") > 0)
    }

    @Test
    fun `skips drafts and test releases`() {
        assertNull(newest("0.1.0", withApk("v0.2.0").put("draft", true)))
        assertNull(newest("0.1.0", withApk("v0.3.0").put("prerelease", true)))
    }

    @Test
    fun `skips tags that aren't versions`() {
        for (tag in listOf("nightly", "v2.0.0-beta", "v1", "v1.2.3.4", "")) assertNull(tag, newest("0.1.0", withApk(tag)))
    }

    @Test
    fun `skips a release without an APK for an older one that has it`() {
        val zipOnly = release("v0.4.0", asset("theapp-0.4.0.zip", FILES + "v0.4.0/theapp-0.4.0.zip", 1000))
        assertEquals("0.3.0", newest("0.2.0", zipOnly, release("v0.5.0"), withApk("v0.3.0"))?.version)
    }

    @Test
    fun `takes files only from this repo's releases`() {
        fun from(url: String) = newest("0.1.0", release("v0.2.0", asset("A.APK", url, 10)))
        assertNull(from("https://example.com/a.apk"))
        assertNull(from("http://github.com/someone/theapp/releases/download/v0.2.0/a.apk"))
        assertNull(from("https://github.com/someone/theapp-evil/releases/download/v0.2.0/a.apk"))
        assertNotNull(from("https://github.com/Someone/TheApp/releases/download/v0.2.0/A.APK"))
    }

    @Test
    fun `skips a file that is empty, huge or still uploading`() {
        val url = FILES + "v0.2.0/theapp.apk"
        assertNull(newest("0.1.0", release("v0.2.0", asset("theapp.apk", url, 0))))
        assertNull(newest("0.1.0", release("v0.2.0", asset("theapp.apk", url, 5_000_000_000L))))
        assertNull(newest("0.1.0", release("v0.2.0", asset("theapp.apk", url, 10).put("state", "starter"))))
    }

    @Test
    fun `does without a checksum when GitHub gives none`() {
        val file = asset("theapp.apk", FILES + "v0.2.0/theapp.apk", 10)
        for (digest in listOf(JSONObject.NULL, "md5:123")) {
            val found = newest("0.1.0", release("v0.2.0", file.put("digest", digest)))
            assertNotNull(found)
            assertNull(found?.sha256)
        }
    }

    @Test(expected = JSONException::class)
    fun `refuses an answer that isn't a list`() {
        AppRelease.newest("<html>Sign in to this Wi-Fi</html>", REPO, "0.1.0")
    }

    @Test
    fun `survives being saved`() {
        for (sha in listOf(SHA, null)) {
            val it = AppRelease("0.2.0", FILES + "x", 12, sha)
            assertEquals(it, AppRelease.fromJson(it.toJson()))
        }
        for (nothing in listOf(null, "{}", "garbage")) assertNull(AppRelease.fromJson(nothing))
    }
}
