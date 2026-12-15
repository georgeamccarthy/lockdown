package dev.georgeamccarthy.lockdown

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.util.Log
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * Updates the app from the latest GitHub release (android/release.sh publishes lockdown.apk and
 * version.txt, its versionCode). Android only accepts an update signed with the same key.
 * Checked when the laptop sends "UPDATE <versionCode> <device>" and every 6 hours, but never during
 * a lockdown or lockout: an update must not be a way out. The first update may ask for a tap;
 * after that the app is its own installer and Android lets it update silently.
 */
object Update {
    private const val BASE = "https://github.com/georgeamccarthy/lockdown/releases/latest/download/"
    private const val EVERY = 6 * 3600_000L
    @Volatile private var busy = false

    private fun prefs(c: Context) = c.getSharedPreferences("update", 0)
    fun current(c: Context): Long = c.packageManager.getPackageInfo(c.packageName, 0).longVersionCode
    fun version(c: Context): String = c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "?"
    fun allowed(c: Context) = c.packageManager.canRequestPackageInstalls()

    /** The laptop announced a release: install it now, or as soon as no lock is running. */
    fun announce(c: Context, code: Long) {
        if (code <= current(c)) return
        prefs(c).edit().putBoolean("pending", true).apply()
        thread { check(c) }
    }

    /** Cheap; call often (the blocker's 20 s tick). Checks when announced or every 6 hours. */
    fun maybe(c: Context) {
        val p = prefs(c)
        if (!busy && (p.getBoolean("pending", false) || System.currentTimeMillis() - p.getLong("checked", 0) > EVERY))
            thread { check(c) }
    }

    /** Blocking. Returns what happened, for the start screen. */
    @Synchronized fun check(c: Context): String {
        if (Lock.active(c) || Lock.outActive(c)) return "Updates wait until the lock ends."
        if (!allowed(c)) return "Allow Lockdown to install apps (button below) so it can update itself."
        busy = true
        try {
            val latest = get(BASE + "version.txt").use { it.readBytes().toString(Charsets.UTF_8).trim().toLongOrNull() }
                ?: return "Couldn't read the latest version."
            prefs(c).edit().putLong("checked", System.currentTimeMillis()).apply()
            if (latest <= current(c)) { prefs(c).edit().putBoolean("pending", false).apply(); return "Up to date (${version(c)})." }
            val pi = c.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(c.packageName)
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            val id = pi.createSession(params)
            pi.openSession(id).use { s ->
                get(BASE + "lockdown.apk").use { input ->
                    s.openWrite("lockdown.apk", 0, -1).use { out -> input.copyTo(out); s.fsync(out) }
                }
                val done = PendingIntent.getBroadcast(c, id, Intent(c, InstallReceiver::class.java).setPackage(c.packageName),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
                s.commit(done.intentSender)
            }
            prefs(c).edit().putBoolean("pending", false).apply()
            return "Installing version $latest…"
        } catch (e: Exception) {
            Log.w("lockdown", "update failed", e)
            return "Update failed: ${e.message}"
        } finally { busy = false }
    }

    private fun get(url: String): InputStream {
        val conn = URL(url).openConnection() as HttpURLConnection  // follows GitHub's https redirects
        conn.connectTimeout = 15_000; conn.readTimeout = 60_000
        if (conn.responseCode != 200) throw IllegalStateException("HTTP ${conn.responseCode} for $url")
        return conn.inputStream
    }
}

/** The installer's answer. The first update (the app was installed by someone else) needs a tap. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION)
            i.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)?.let { c.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        else if (status != PackageInstaller.STATUS_SUCCESS)
            Log.w("lockdown", "update not installed: $status ${i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
    }
}
