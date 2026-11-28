package dev.georgeamccarthy.lockdown

import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.concurrent.thread

// Messages on the ntfy topic are plain text: "LOCK <endEpochSeconds> <device>".
object Lock {
    const val TOPIC = "lockdown-c3a976b99723272032c7774a"
    const val DEVICE = "phone"
    const val DIALER = "com.google.android.dialer"
    const val MESSAGES = "com.google.android.apps.messaging"
    const val CLOCK = "com.google.android.deskclock"
    val ALLOWED = setOf(
        "dev.georgeamccarthy.lockdown", DIALER, MESSAGES, CLOCK,
        "com.google.android.inputmethod.latin", "com.wispr.flowapp",
        "android", "com.android.phone", "com.google.android.permissioncontroller",
    )

    private fun prefs(c: Context) = c.getSharedPreferences("lock", 0)
    fun end(c: Context) = prefs(c).getLong("end", 0)
    /** When the lock actually ends: a manual/synced lockdown or tonight's bedtime, whichever is later. */
    fun until(c: Context) = maxOf(end(c), bedtimeEnd())
    fun active(c: Context) = until(c) * 1000 > System.currentTimeMillis()

    // Bedtime window from lockdown/bedtime.conf, baked in at build time.
    private fun mins(hhmm: String) = hhmm.split(":").let { it[0].toInt() * 60 + it[1].toInt() }
    /** Epoch seconds when the current bedtime window ends, or 0 if we're outside it. */
    fun bedtimeEnd(): Long {
        val now = java.time.ZonedDateTime.now()
        val m = now.hour * 60 + now.minute
        val s = mins(BuildConfig.BED_START); val e = mins(BuildConfig.BED_END)
        val inside = if (s <= e) m in s until e else (m >= s || m < e)
        if (!inside) return 0
        var endAt = now.withHour(e / 60).withMinute(e % 60).withSecond(0).withNano(0)
        if (!endAt.isAfter(now)) endAt = endAt.plusDays(1)
        return endAt.toEpochSecond()
    }
    fun setEnd(c: Context, end: Long) = prefs(c).edit().putLong("end", end).apply()
    fun hhmm(end: Long): String = SimpleDateFormat("HH:mm").format(Date(end * 1000))

    fun start(c: Context, end: Long, broadcast: Boolean) {
        if (end > end(c)) prefs(c).edit().putLong("end", end).apply()
        c.getSystemService(NotificationManager::class.java).cancel(2)
        c.startActivity(Intent(c, LockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        if (broadcast) thread { post("LOCK $end $DEVICE") }
    }

    /** Act on one ntfy message from the other device. */
    fun handle(c: Context, msg: String) {
        val p = msg.split(" ")
        if (p.size != 3 || p[2] == DEVICE) return
        val end = p[1].toLongOrNull() ?: return
        // END: the laptop's video lock moved its finish time (pauses, or it finished).
        if (p[0] == "END") { if (active(c)) setEnd(c, end); return }
        if (p[0] != "LOCK") return
        // Laptop started a lockdown: lock straight away (the accessibility service lets us start activities from the background).
        if (end * 1000 > System.currentTimeMillis() && end > end(c)) start(c, end, false)
    }

    /** Replay the last few hours of the topic (blocking): catches a laptop lockdown the stream missed. */
    fun catchUp(c: Context) = runCatching {
        val conn = URL("https://ntfy.sh/$TOPIC/json?poll=1&since=3h").openConnection() as HttpURLConnection
        conn.connectTimeout = 5000; conn.readTimeout = 5000
        conn.inputStream.bufferedReader().forEachLine { l ->
            val j = JSONObject(l)
            if (j.optString("event") == "message") handle(c, j.optString("message"))
        }
    }

    fun post(msg: String) = runCatching {
        val conn = URL("https://ntfy.sh/$TOPIC").openConnection() as HttpURLConnection
        conn.requestMethod = "POST"; conn.doOutput = true
        conn.outputStream.use { it.write(msg.toByteArray()) }
        conn.responseCode; conn.disconnect()
    }

    fun channels(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("sync", "Sync connection", NotificationManager.IMPORTANCE_MIN))
        nm.createNotificationChannel(NotificationChannel("req", "Lockdown requests", NotificationManager.IMPORTANCE_HIGH))
    }

    fun launch(c: Context, pkg: String) {
        c.packageManager.getLaunchIntentForPackage(pkg)?.let { c.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

/** Sends you back to the lock screen whenever a non-allowed app comes to the front. */
class BlockerService : AccessibilityService() {
    private val h = Handler(Looper.getMainLooper())
    private var fg = ""
    // Bedtime can begin while you're sitting in an app, with no window event to react to.
    private val check = object : Runnable {
        override fun run() {
            if (Lock.active(this@BlockerService) && fg !in Lock.ALLOWED && fg != "com.android.systemui")
                startActivity(Intent(this@BlockerService, LockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            if (++n % 3 == 0) thread { Lock.catchUp(this@BlockerService) } // backstop if the sync stream is down
            h.postDelayed(this, 20_000)
        }
    }
    private var n = 0
    override fun onServiceConnected() { h.post(check) }
    override fun onDestroy() { h.removeCallbacks(check); super.onDestroy() }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        if (e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = e.packageName?.toString() ?: return
        if (pkg != "com.android.systemui") fg = pkg
        if (!Lock.active(this)) return
        if (pkg == "com.android.systemui") {
            // Close the notification shade / quick settings (they lead to Settings).
            performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE); return
        }
        if (pkg in Lock.ALLOWED) return
        startActivity(Intent(this, LockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    override fun onInterrupt() {}
}

class LockActivity : Activity() {
    private val h = Handler(Looper.getMainLooper())
    private lateinit var status: TextView

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setBackgroundColor(Color.BLACK); setPadding(64, 64, 64, 64)
        }
        status = TextView(this).apply { setTextColor(Color.WHITE); textSize = 28f; gravity = Gravity.CENTER }
        root.addView(status)
        for ((label, pkg) in listOf("Phone" to Lock.DIALER, "Messages" to Lock.MESSAGES, "Clock" to Lock.CLOCK))
            root.addView(Button(this).apply { text = label; setOnClickListener { Lock.launch(this@LockActivity, pkg) } })
        setContentView(root)
    }

    private val tick = object : Runnable {
        override fun run() {
            val left = Lock.until(this@LockActivity) - System.currentTimeMillis() / 1000
            if (left <= 0) { finish(); return }
            val why = if (Lock.bedtimeEnd() >= Lock.end(this@LockActivity)) "Bedtime" else "Locked"
            status.text = "$why until ${Lock.hhmm(Lock.until(this@LockActivity))}\n%d:%02d left\n".format(left / 3600 * 60 + left % 3600 / 60, left % 60)
            h.postDelayed(this, 1000)
        }
    }
    override fun onResume() { super.onResume(); tick.run() }
    override fun onPause() { super.onPause(); h.removeCallbacks(tick) }
    @Deprecated("") override fun onBackPressed() { if (!Lock.active(this)) super.onBackPressed() }
}

class MainActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Lock.channels(this)
        requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 0)
        startForegroundService(Intent(this, SyncService::class.java))
        val pm = getSystemService(android.os.PowerManager::class.java)
        if (!pm.isIgnoringBatteryOptimizations(packageName))
            startActivity(Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:$packageName")))
        thread { Lock.catchUp(this) }.join(6000) // a laptop lockdown already running? join it instead of picking a time
        if (Lock.active(this)) { Lock.start(this, Lock.until(this), false); finish(); return }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(64, 160, 64, 64) }
        val mins = EditText(this).apply { setText("40"); inputType = InputType.TYPE_CLASS_NUMBER; hint = "minutes" }
        root.addView(TextView(this).apply { text = "Lock phone + laptop for (minutes):"; textSize = 20f })
        root.addView(mins)
        root.addView(Button(this).apply {
            text = "Start lockdown"
            setOnClickListener {
                val m = mins.text.toString().toLongOrNull() ?: return@setOnClickListener
                Lock.start(this@MainActivity, System.currentTimeMillis() / 1000 + m * 60, true); finish()
            }
        })
        setContentView(root)
    }
}

/** Keeps a streaming connection to the ntfy topic and turns laptop lockdowns into "Join?" prompts. */
class SyncService : Service() {
    @Volatile private var running = true

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        Lock.channels(this)
        startForeground(1, Notification.Builder(this, "sync").setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Lockdown sync on").build(), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        if (!started) { started = true; thread { loop() } }
        return START_STICKY
    }

    // ntfy keeps messages for 12h, so every (re)connect asks for what came since the last one seen.
    // Without this, a LOCK sent while the stream was down (doze, network change) was lost.
    private var since = "10m"

    private fun loop() {
        while (running) {
            runCatching {
                val conn = URL("https://ntfy.sh/${Lock.TOPIC}/json?since=$since").openConnection() as HttpURLConnection
                conn.readTimeout = 90_000 // ntfy sends keepalives every 45s
                conn.inputStream.bufferedReader().forEachLine { line ->
                    val j = JSONObject(line)
                    if (j.optString("event") != "message") return@forEachLine
                    since = j.optString("id", since)
                    Lock.handle(this, j.optString("message"))
                }
            }
            Thread.sleep(5000)
        }
    }

    private fun prompt(end: Long, from: String) {
        val join = PendingIntent.getBroadcast(this, 0, Intent(this, JoinReceiver::class.java).putExtra("end", end),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "req").setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Lockdown started on $from").setContentText("Lock this phone until ${Lock.hhmm(end)}?")
            .setContentIntent(join).setAutoCancel(true)
            .addAction(Notification.Action.Builder(null, "Lock phone too", join).build()).build()
        getSystemService(NotificationManager::class.java).notify(2, n)
    }

    override fun onDestroy() { running = false; started = false }
    override fun onBind(i: Intent?) = null

    companion object { @Volatile var started = false }
}

class JoinReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) = Lock.start(c, i.getLongExtra("end", 0), false)
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        c.startForegroundService(Intent(c, SyncService::class.java))
        if (Lock.active(c)) Lock.start(c, Lock.until(c), false)
    }
}
