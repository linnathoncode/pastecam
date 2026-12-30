package com.pastecamera.update

import com.pastecamera.update.UpdateState.Phase
import org.json.JSONArray
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import kotlin.random.Random

private const val LIST = "https://api.github.com/repos/someone/theapp/releases?per_page=20"
private const val APK = "https://github.com/someone/theapp/releases/download/v0.2.0/theapp.apk"
private const val PACKAGE = "com.someone.theapp"

/** A whole update, from GitHub's list to Android's answer, with a made-up phone and network. */
class UpdaterTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val apk = Random(1).nextBytes(300_000)
    private val phone = FakePhone()
    private val web = FakeWeb()
    private val memory = FakeMemory()
    private val waiting = ArrayDeque<Runnable>()
    private var now = 1_800_000_000_000L
    private lateinit var file: File
    private lateinit var updater: Updater

    private val state get() = updater.state.value

    @Before
    fun setUp() {
        file = File(folder.root, "update.apk")
        web.files[LIST] = list("v0.2.0", apk.size.toLong(), apk.sha())
        web.files[APK] = apk
        updater = start()
    }

    private fun start() = Updater("someone/theapp", phone, web, memory, file, waiting::addLast) { now }

    private fun work() {
        while (waiting.isNotEmpty()) waiting.removeFirst().run()
    }

    private fun found() {
        updater.check(asked = false)
        work()
        assertEquals("0.2.0", state.available)
    }

    private fun updateNow() {
        updater.update()
        work()
    }

    private fun ByteArray.sha() = MessageDigest.getInstance("SHA-256").digest(this).hex()

    private fun list(tag: String, size: Long, sha: String): ByteArray =
        JSONArray().put(release(tag, asset("theapp.apk", APK, size).put("digest", "sha256:$sha"))).toString().toByteArray()

    private fun assertIdle(error: String?) {
        assertEquals(Phase.Idle, state.phase)
        assertEquals(error, state.error)
        assertEquals("the offer stays", "0.2.0", state.available)
        assertFalse("the download is cleared away", file.exists())
        assertTrue("no half-made install is left", phone.open.isEmpty())
    }

    // Looking

    @Test
    fun `finds an update without downloading it`() {
        found()
        assertEquals("0.1.0", state.installed)
        assertEquals(apk.size.toLong(), state.bytes)
        assertEquals(listOf(LIST), web.asked)
    }

    @Test
    fun `asks GitHub at most once an hour unless asked`() {
        found()
        now += Updater.CHECK_EVERY_MS - 1
        updater.opened()
        work()
        assertEquals(1, web.asked.size)
        updater.press(UpdatePress.Check)
        work()
        assertEquals(2, web.asked.size)
        now += Updater.CHECK_EVERY_MS
        updater.opened()
        work()
        assertEquals(3, web.asked.size)
    }

    @Test
    fun `a clock set back doesn't stop the checks`() {
        found()
        now -= 400L * 24 * 60 * 60_000
        updater.opened()
        work()
        assertEquals(2, web.asked.size)
    }

    @Test
    fun `two checks at once are one`() {
        updater.check(asked = true)
        updater.check(asked = true)
        assertTrue(state.checking)
        work()
        assertEquals(1, web.asked.size)
        assertFalse(state.checking)
    }

    @Test
    fun `says nothing when its own check fails and tries again next time`() {
        web.offline = true
        updater.opened()
        work()
        assertNull(state.error)
        assertFalse("not claimed without an answer", state.newest)
        web.offline = false
        updater.opened()
        work()
        assertEquals("0.2.0", state.available)
    }

    @Test
    fun `says why when a check the person asked for fails`() {
        web.offline = true
        updater.check(asked = true)
        work()
        assertEquals(UpdateProblem.OFFLINE, state.error)
        web.offline = false
        web.status = 403
        updater.check(asked = true)
        assertNull("the old error goes when a new check starts", state.error)
        work()
        assertEquals(UpdateProblem.BUSY, state.error)
        web.status = 200
        web.files[LIST] = "<html>".toByteArray()
        updater.check(asked = true)
        work()
        assertEquals(UpdateProblem.UNREADABLE, state.error)
    }

    @Test
    fun `remembers the offer until it's installed`() {
        found()
        web.offline = true
        updater = start()
        assertEquals("0.2.0", state.available)
        phone.installed = phone.installed.copy(versionName = "0.2.0", versionCode = 2000)
        updater = start()
        assertNull(state.available)
        assertNull(memory["found"])
        assertTrue("GitHub was asked just now", state.newest)
    }

    @Test
    fun `drops an offer that was taken down`() {
        found()
        web.files[LIST] = "[]".toByteArray()
        updater.check(asked = true)
        work()
        assertNull(state.available)
    }

    // Updating

    @Test
    fun `downloads and hands the exact file to Android`() {
        found()
        val seen = mutableListOf<Int>()
        web.onRead = { seen += state.percent }
        updater.press(UpdatePress.Update)
        assertEquals(Phase.Downloading, state.phase)
        work()
        assertEquals(Phase.Installing, state.phase)
        assertArrayEquals(apk, phone.committed)
        assertFalse(file.exists())
        assertEquals("the numbers only go up", seen.sorted(), seen)
        assertEquals(100, state.percent)
    }

    @Test
    fun `does nothing without an offer`() {
        updateNow()
        assertEquals(Phase.Idle, state.phase)
        assertTrue(web.asked.isEmpty())
    }

    @Test
    fun `pressing twice downloads once`() {
        found()
        updater.update()
        updateNow()
        updateNow()
        assertEquals(listOf(LIST, APK), web.asked)
    }

    @Test
    fun `refuses a download that is cut short, too long or changed`() {
        found()
        val changed = apk.clone().also { it[150_000] = (it[150_000] + 1).toByte() }
        for (wrong in listOf(apk.copyOf(apk.size - 1), apk.copyOf(apk.size + 1), changed, ByteArray(0))) {
            web.files[APK] = wrong
            updateNow()
            assertIdle(UpdateProblem.BROKEN_DOWNLOAD)
        }
        assertNull(phone.committed)
        web.files[APK] = apk
        updateNow()
        assertEquals("and trying again works", Phase.Installing, state.phase)
        assertNull(state.error)
    }

    @Test
    fun `checks the size even without a checksum`() {
        web.files[LIST] = list("v0.2.0", apk.size.toLong(), "none")
        found()
        for (wrong in listOf(apk.copyOf(100), apk.copyOf(apk.size * 3))) {
            web.files[APK] = wrong
            updateNow()
            assertIdle(UpdateProblem.BROKEN_DOWNLOAD)
            assertTrue("stops at the size GitHub gave", state.percent <= 100)
        }
        assertNull(phone.committed)
    }

    @Test
    fun `says so when the connection drops halfway`() {
        found()
        web.dropAfter = 100_000
        updateNow()
        assertIdle(UpdateProblem.OFFLINE)
    }

    @Test
    fun `says so when GitHub won't send the file`() {
        found()
        web.status = 404
        updateNow()
        assertIdle("GitHub wouldn't send the file (404). Try again later.")
    }

    @Test
    fun `refuses an app that Android would refuse`() {
        found()
        val good = phone.inFile!!
        for ((inFile, problem) in listOf(
            null to UpdateProblem.NOT_AN_APP,
            good.copy(packageName = "com.other") to "The file on GitHub is a different app.",
            good.copy(signers = setOf("other key")) to UpdateProblem.OTHER_KEY,
            good.copy(versionCode = 1000) to "The file on GitHub isn't newer than the app you have.",
        )) {
            phone.inFile = inFile
            updateNow()
            assertIdle(problem)
        }
        assertNull(phone.committed)
    }

    @Test
    fun `leaves the key to Android when it can't be read`() {
        found()
        phone.inFile = phone.inFile!!.copy(signers = emptySet())
        updateNow()
        assertEquals(Phase.Installing, state.phase)
    }

    @Test
    fun `cancel stops a download`() {
        found()
        web.onRead = { updater.press(UpdatePress.Cancel) }
        updateNow()
        assertIdle(null)
        assertNull(phone.committed)
        web.onRead = {}
        updateNow()
        assertEquals(Phase.Installing, state.phase)
    }

    @Test
    fun `a cancelled download that breaks says nothing`() {
        found()
        web.onRead = { updater.cancel() }
        web.dropAfter = 0
        updateNow()
        assertIdle(null)
    }

    @Test
    fun `a cancelled download can't disturb the next one`() {
        found()
        updater.update()
        updater.cancel()
        updateNow()
        assertEquals(Phase.Installing, state.phase)
        assertEquals("the first one stops at its first bytes", 1, phone.sessions)
    }

    @Test
    fun `says so when the installer refuses`() {
        found()
        phone.refuse = SecurityException("no")
        updateNow()
        assertIdle("Android couldn't install it: no")
    }

    @Test
    fun `a check during a download doesn't swap the version`() {
        found()
        updater.check(asked = true)
        updater.update()
        web.files[LIST] = list("v0.3.0", 1, "0")
        work()
        assertEquals("0.2.0", state.available)
        assertArrayEquals(apk, phone.committed)
    }

    // The permission

    @Test
    fun `waits for the permission and goes on when it's given`() {
        found()
        phone.allowed = false
        updateNow()
        assertEquals(Phase.Permission, state.phase)
        assertEquals("nothing is downloaded before", 1, web.asked.size)
        updater.opened()
        work()
        assertEquals("back without giving it", Phase.Permission, state.phase)
        phone.allowed = true
        updater.opened()
        work()
        assertEquals(Phase.Installing, state.phase)
    }

    @Test
    fun `goes on after Android closes the app for the permission`() {
        found()
        phone.allowed = false
        updater.update()
        phone.allowed = true
        updater = start()
        updater.opened()
        work()
        assertEquals(Phase.Installing, state.phase)
    }

    @Test
    fun `doesn't update by itself long afterwards`() {
        found()
        phone.allowed = false
        updater.update()
        phone.allowed = true
        now += Updater.WANTED_FOR_MS
        updater = start()
        updater.opened()
        work()
        assertEquals(Phase.Idle, state.phase)
        assertNull(phone.committed)
    }

    @Test
    fun `doesn't update by itself after a cancelled try`() {
        found()
        phone.allowed = false
        updater.update()
        updater.cancel()
        phone.allowed = true
        updater.opened()
        work()
        assertIdle(null)
        assertNull(phone.committed)
    }

    // Android's answer

    @Test
    fun `shows that Android is asking and takes no for an answer`() {
        found()
        updateNow()
        assertTrue(updater.confirming(1))
        assertEquals(Phase.Confirming, state.phase)
        updater.failed(1, UpdateProblem.ABORTED, "INSTALL_FAILED_ABORTED: User rejected permissions")
        phone.open.clear() // Android ends the session itself
        assertIdle(UpdateProblem.CANCELLED)
    }

    @Test
    fun `can ask again when Android's question is gone`() {
        found()
        updateNow()
        updater.confirming(1)
        updater.update()
        // Android reports the end of the first session while the second try is under way.
        updater.failed(1, UpdateProblem.ABORTED, "Session was abandoned")
        assertEquals(Phase.Downloading, state.phase)
        work()
        assertEquals(setOf(2), phone.open.keys)
        assertFalse(updater.confirming(1))
        assertTrue(updater.confirming(2))
    }

    // The made-up parts

    private class FakePhone : Updater.Phone {
        var installed = ApkInfo(PACKAGE, "0.1.0", 1000, setOf("key"))
        var inFile: ApkInfo? = ApkInfo(PACKAGE, "0.2.0", 2000, setOf("key"))
        var allowed = true
        var refuse: RuntimeException? = null
        var sessions = 0
        val open = mutableMapOf<Int, ByteArray>()
        var committed: ByteArray? = null

        override fun installed() = installed
        override fun mayInstall() = allowed
        override fun read(apk: File) = inFile
        override fun prepare(apk: File): Int {
            open[++sessions] = apk.readBytes()
            return sessions
        }

        override fun commit(session: Int) {
            refuse?.let { throw it }
            committed = open[session]
        }

        override fun abandon(session: Int) {
            open.remove(session)
        }
    }

    private class FakeWeb : Updater.Web {
        val files = mutableMapOf<String, ByteArray>()
        val asked = mutableListOf<String>()
        var offline = false
        var status = 200
        var dropAfter = Int.MAX_VALUE
        var onRead: () -> Unit = {}

        override fun open(url: String): Updater.Answer {
            asked += url
            if (offline) throw IOException("no network")
            val source = files.getValue(url).inputStream()
            var sent = 0
            return object : Updater.Answer {
                override val status = this@FakeWeb.status
                override val body = object : InputStream() {
                    override fun read(): Int = error("one byte at a time")
                    override fun read(into: ByteArray, offset: Int, length: Int): Int {
                        onRead()
                        if (sent >= dropAfter) throw IOException("reset")
                        return source.read(into, offset, length).also { sent += it }
                    }
                }

                override fun close() = Unit
            }
        }
    }

    private class FakeMemory : Updater.Memory {
        private val kept = mutableMapOf<String, String>()
        override fun get(key: String) = kept[key]
        override fun set(key: String, value: String?) {
            if (value == null) kept.remove(key) else kept[key] = value
        }
    }
}
