package com.pastecamera.update

// Finds a newer version on GitHub, downloads it when the person asks, and hands it to Android. Nothing is
// downloaded or installed by itself. What touches the phone or the network is behind Phone, Web and Memory, so the
// tests can run the whole thing without either.

import com.pastecamera.update.UpdateState.Phase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONException
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.Executor

/**
 * @param repo OWNER/NAME on GitHub
 * @param file where to keep the download until Android has it
 */
internal class Updater(
    private val repo: String,
    private val phone: Phone,
    private val web: Web,
    private val memory: Memory,
    private val file: File,
    private val background: Executor,
    private val clock: () -> Long,
) {
    interface Phone {
        fun installed(): ApkInfo

        /** Whether the person lets this app install apps. */
        fun mayInstall(): Boolean

        /** What's in the file, or null when it isn't a readable APK. */
        fun read(apk: File): ApkInfo?

        /** Copies the file into a new install session and returns the session's number. */
        fun prepare(apk: File): Int

        /** Asks Android to install it. The answer comes to [confirming] or [failed]. */
        fun commit(session: Int)
        fun abandon(session: Int)
    }

    fun interface Web {
        fun open(url: String): Answer
    }

    interface Answer : Closeable {
        val status: Int
        val body: InputStream
    }

    /** A few short strings that outlive the app. */
    interface Memory {
        operator fun get(key: String): String?
        operator fun set(key: String, value: String?)
    }

    private val installed = phone.installed()
    private var phase = Phase.Idle
    private var release = AppRelease.fromJson(memory[FOUND])
    private var percent = 0
    private var checking = false
    private var error: String? = null
    private var session: Int? = null

    /** Goes up when a download is started or cancelled, so an old one can tell it's no longer wanted. */
    private var turn = 0

    init {
        if (release?.let { AppRelease.compare(it.version, installed.versionName) <= 0 } == true) {
            release = null // this is the version that was on offer
            memory[FOUND] = null
        }
        file.delete()
    }

    private val shown = MutableStateFlow(snapshot())
    val state: StateFlow<UpdateState> = shown.asStateFlow()

    private fun snapshot() = UpdateState(
        phase = phase,
        installed = installed.versionName,
        available = release?.version,
        bytes = release?.bytes ?: 0,
        percent = percent,
        checking = checking,
        newest = release == null && recent(CHECKED_AT, CHECK_EVERY_MS),
        error = error,
    )

    private fun changed() {
        shown.value = snapshot()
    }

    fun press(button: UpdatePress) {
        when (button) {
            UpdatePress.Check -> check(asked = true)
            UpdatePress.Update -> update()
            UpdatePress.Cancel -> cancel()
            UpdatePress.OpenPermission -> Unit // the screen opens Android's page
        }
    }

    /** The app came to the front: goes on with an update that waited for the permission, or looks for a new one. */
    fun opened() {
        val goOn = synchronized(this) {
            val waiting = phase == Phase.Permission || recent(WANTED_AT, WANTED_FOR_MS)
            val ready = waiting && release != null && (phase == Phase.Idle || phase == Phase.Permission) && phone.mayInstall()
            if (phase == Phase.Permission && !ready) memory[WANTED_AT] = null // back without giving it
            ready
        }
        if (goOn) update() else check(asked = false)
    }

    /**
     * Asks GitHub for newer versions.
     *
     * @param asked true when the person pressed the button: always asks, and says so when it fails
     */
    fun check(asked: Boolean) {
        synchronized(this) {
            if (checking || phase != Phase.Idle) return
            if (!asked && recent(CHECKED_AT, CHECK_EVERY_MS)) return
            checking = true
            if (asked) error = null
            changed()
        }
        background.execute {
            var found: AppRelease? = null
            val problem = try {
                found = AppRelease.newest(releases(), repo, installed.versionName)
                null
            } catch (e: UpdateFailure) {
                e.message
            } catch (e: IOException) {
                UpdateProblem.OFFLINE
            } catch (e: JSONException) {
                UpdateProblem.UNREADABLE
            }
            synchronized(this) {
                checking = false
                if (problem == null) {
                    memory[CHECKED_AT] = clock().toString()
                    // A download started meanwhile keeps the version it's getting.
                    if (phase == Phase.Idle) {
                        release = found
                        memory[FOUND] = found?.toJson()
                    }
                } else if (asked) {
                    error = problem
                }
                changed()
            }
        }
    }

    private fun releases(): String =
        web.open("https://api.github.com/repos/$repo/releases?per_page=20").use { answer ->
            when (val status = answer.status) {
                200 -> Unit
                403, 429 -> throw UpdateFailure(UpdateProblem.BUSY)
                else -> throw IOException("GitHub answered $status")
            }
            val out = ByteArrayOutputStream()
            answer.body.forEachBlock { block, n ->
                out.write(block, 0, n)
                if (out.size() > MAX_LIST_BYTES) throw IOException("too long")
                true
            }
            out.toString("UTF-8")
        }

    /** The person pressed Update (or Try again, or Ask again). */
    fun update() {
        val wanted: AppRelease
        val mine: Int
        synchronized(this) {
            wanted = release ?: return
            if (phase == Phase.Downloading || phase == Phase.Installing) return
            dropSession()
            error = null
            if (!phone.mayInstall()) {
                phase = Phase.Permission
                memory[WANTED_AT] = clock().toString()
                changed()
                return
            }
            memory[WANTED_AT] = null
            phase = Phase.Downloading
            percent = 0
            mine = ++turn
            changed()
        }
        background.execute {
            val problem = try {
                download(wanted, mine)
                val apk = phone.read(file)
                val refusal = if (apk == null) UpdateProblem.NOT_AN_APP else apk.problemOver(installed)
                if (refusal == null) install(mine)
                refusal
            } catch (e: Stopped) {
                null // cancel() has already put things back
            } catch (e: UpdateFailure) {
                e.message
            } catch (e: IOException) {
                if ((file.parentFile?.usableSpace ?: Long.MAX_VALUE) < wanted.bytes) UpdateProblem.NO_SPACE else UpdateProblem.OFFLINE
            } catch (e: RuntimeException) {
                UpdateProblem.forStatus(-1, e.message) // the installer refused
            } finally {
                file.delete()
            }
            if (problem != null) fail(mine, problem)
        }
    }

    private fun download(wanted: AppRelease, mine: Int) {
        val digest = MessageDigest.getInstance("SHA-256")
        var got = 0L
        web.open(wanted.url).use { answer ->
            if (answer.status != 200) throw UpdateFailure("GitHub wouldn't send the file (${answer.status}). Try again later.")
            file.outputStream().use { out ->
                answer.body.forEachBlock { block, n ->
                    got += n
                    if (got > wanted.bytes) return@forEachBlock false
                    out.write(block, 0, n)
                    digest.update(block, 0, n)
                    progress(mine, (got * 100 / wanted.bytes).toInt())
                    true
                }
            }
        }
        if (got != wanted.bytes || wanted.sha256 != null && wanted.sha256 != digest.digest().hex()) {
            throw UpdateFailure(UpdateProblem.BROKEN_DOWNLOAD)
        }
    }

    @Synchronized
    private fun progress(mine: Int, now: Int) {
        if (mine != turn) throw Stopped()
        percent = now
        changed()
    }

    private fun install(mine: Int) {
        val id = phone.prepare(file)
        synchronized(this) {
            if (mine != turn) {
                phone.abandon(id)
                throw Stopped()
            }
            session = id
            phase = Phase.Installing
            changed()
        }
        phone.commit(id)
    }

    @Synchronized
    private fun fail(mine: Int, problem: String) {
        if (mine != turn) return
        dropSession()
        phase = Phase.Idle
        error = problem
        changed()
    }

    private fun dropSession() {
        session?.let(phone::abandon)
        session = null
    }

    /** Stops a download, or gives up waiting for the permission. */
    @Synchronized
    fun cancel() {
        if (phase != Phase.Downloading && phase != Phase.Permission) return
        turn++
        memory[WANTED_AT] = null
        phase = Phase.Idle
        error = null
        changed()
    }

    /** Android needs the person's yes. Returns false for a session that's no longer wanted. */
    @Synchronized
    fun confirming(id: Int): Boolean {
        if (id != session) return false
        phase = Phase.Confirming
        changed()
        return true
    }

    /** Android didn't install it. When it does, the app is closed, so there's nothing to hear. */
    @Synchronized
    fun failed(id: Int, status: Int, message: String?) {
        if (id != session) return // one that was replaced by a newer try
        session = null
        phase = Phase.Idle
        error = UpdateProblem.forStatus(status, message)
        changed()
    }

    private fun recent(key: String, within: Long): Boolean {
        val at = memory[key]?.toLongOrNull() ?: return false
        return clock() - at in 0 until within
    }

    /** The person cancelled. */
    private class Stopped : IOException()

    /** A failure whose message is meant for the person. */
    private class UpdateFailure(message: String) : IOException(message)

    companion object {
        /** Opening the app again within this time doesn't ask GitHub again. */
        const val CHECK_EVERY_MS = 60 * 60_000L

        /** Android can close the app when the permission is given. Back within this time, the update goes on by itself. */
        const val WANTED_FOR_MS = 10 * 60_000L

        private const val FOUND = "found"
        private const val CHECKED_AT = "checkedAt"
        private const val WANTED_AT = "wantedAt"
        private const val MAX_LIST_BYTES = 4 * 1024 * 1024
    }
}

/** Reads until the end, or until [use] returns false. */
private inline fun InputStream.forEachBlock(use: (block: ByteArray, n: Int) -> Boolean) = this.use { input ->
    val block = ByteArray(64 * 1024)
    while (true) {
        val n = input.read(block)
        if (n <= 0 || !use(block, n)) break
    }
}

internal fun ByteArray.hex(): String = joinToString("") { "%02x".format(it) }
