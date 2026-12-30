package com.pastecamera.update

// The Android side of Updater: the package manager, the network and a few saved strings.

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

internal class AndroidPhone private constructor(private val context: Context) : Updater.Phone, Updater.Web, Updater.Memory {
    private val packages = context.packageManager
    private val saved = context.getSharedPreferences("update", Context.MODE_PRIVATE)

    override fun installed(): ApkInfo =
        packages.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES).toApkInfo()

    override fun read(apk: File): ApkInfo? =
        packages.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNING_CERTIFICATES)?.toApkInfo()

    private fun PackageInfo.toApkInfo() = ApkInfo(
        packageName = packageName,
        versionName = versionName.orEmpty(),
        versionCode = longVersionCode,
        signers = signingInfo?.apkContentsSigners.orEmpty()
            .map { MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).hex() }
            .toSet(),
    )

    override fun mayInstall(): Boolean = packages.canRequestPackageInstalls()

    override fun prepare(apk: File): Int {
        val installer = packages.packageInstaller
        // Left over from a time the app was closed halfway.
        installer.mySessions.forEach { abandon(it.sessionId) }

        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
            // An app updating itself doesn't have to ask again on Android 12 and newer. Android decides, and asks when
            // it wants to.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("app.apk", 0, apk.length()).use { out ->
                    apk.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
            }
        } catch (e: IOException) {
            abandon(id)
            throw e
        } catch (e: RuntimeException) {
            abandon(id)
            throw e
        }
        return id
    }

    override fun commit(session: Int) {
        // The installer adds its answer to the intent, so it has to be a mutable one. It names our own unexported
        // receiver, so nobody else gets it.
        val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val answer = PendingIntent.getBroadcast(
            context,
            session,
            Intent(context, UpdateReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or mutable,
        )
        packages.packageInstaller.openSession(session).use { it.commit(answer.intentSender) }
    }

    override fun abandon(session: Int) {
        // It throws when the session is already finished or gone.
        runCatching { packages.packageInstaller.abandonSession(session) }
    }

    override fun open(url: String): Updater.Answer {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.setRequestProperty("User-Agent", "pastecam-android")
        // The size of the file is checked against GitHub's, so it has to come as it is.
        connection.setRequestProperty("Accept-Encoding", "identity")
        return object : Updater.Answer {
            override val status: Int get() = connection.responseCode
            override val body: InputStream get() = connection.inputStream
            override fun close() = connection.disconnect()
        }
    }

    override fun get(key: String): String? = saved.getString(key, null)

    override fun set(key: String, value: String?) = saved.edit().putString(key, value).apply()

    companion object {
        private var updater: Updater? = null

        /** One for the whole app, so the installer's answer finds the update that asked. */
        @Synchronized
        fun updater(context: Context): Updater = updater ?: run {
            val app = context.applicationContext
            val phone = AndroidPhone(app)
            Updater(
                repo = "linnathoncode/pastecam",
                phone = phone,
                web = phone,
                memory = phone,
                file = File(app.cacheDir, "update.apk"),
                background = Executors.newSingleThreadExecutor(),
                clock = System::currentTimeMillis,
            ).also { updater = it }
        }

        /** Android's page where the person lets this app install apps. */
        fun permissionPage(context: Context) =
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", context.packageName, null))
    }
}
