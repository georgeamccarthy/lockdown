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
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.provider.AlarmClock
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.view.Gravity
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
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

// Messages on the ntfy topic are plain text: "LOCK <endEpochSeconds> <device>", answered by "ACK <endEpochSeconds> <device>".
object Lock {
    const val DEVICE = "phone"

    private fun prefs(c: Context) = c.getSharedPreferences("lock", 0)
    fun end(c: Context) = prefs(c).getLong("end", 0)
    /** When the lock actually ends: a manual/synced lockdown or tonight's bedtime, whichever is later. */
    fun until(c: Context) = maxOf(end(c), bedtimeEnd(c))
    fun active(c: Context) = until(c) * 1000 > System.currentTimeMillis()

    // ---- settings (set by the pairing link from `lockdown pair`, or on the start screen) ----
    fun server(c: Context) = prefs(c).getString("server", "https://ntfy.sh")!!.trimEnd('/')
    fun topic(c: Context) = prefs(c).getString("topic", null)
    /** Tonight's override (sent by `lockdown bedtime tonight`) while it lasts, else the usual window. */
    fun bedtime(c: Context) = prefs(c).getString("bed_tmp", null)?.takeIf { prefs(c).getLong("bed_tmp_until", 0) * 1000 > System.currentTimeMillis() }
        ?: usualBedtime(c)
    fun usualBedtime(c: Context) = prefs(c).getString("bed", null)  // "HH:MM-HH:MM" or null for none
    private val HHMM = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")
    fun validBed(b: String) = b.split("-").let { it.size == 2 && it.all { t -> HHMM.matches(t) } }
    fun setBedtime(c: Context, b: String?) = prefs(c).edit().putString("bed", b?.takeIf { validBed(it) }).apply()

    /** lockdown://pair?server=...&topic=...&bed=HH:MM-HH:MM. Returns an error message, or null when saved. */
    fun pair(c: Context, link: String): String? {
        if (active(c)) return "Can't change settings during a lockdown."
        val u = Uri.parse(link.trim())
        if (u.scheme != "lockdown" || u.host != "pair") return "That isn't a pairing link (run `lockdown pair` on the laptop)."
        val topic = u.getQueryParameter("topic")?.takeIf { Regex("^[A-Za-z0-9_-]{8,64}$").matches(it) } ?: return "The link has no valid topic."
        val server = u.getQueryParameter("server")?.takeIf { it.startsWith("https://") || it.startsWith("http://") } ?: "https://ntfy.sh"
        prefs(c).edit().putString("topic", topic).putString("server", server).apply()
        u.getQueryParameter("bed")?.let { setBedtime(c, it) }
        return null
    }

    // ---- apps you can still use while locked ----
    fun dialer(c: Context): String? = c.getSystemService(TelecomManager::class.java)?.defaultDialerPackage
    fun sms(c: Context): String? = Telephony.Sms.getDefaultSmsPackage(c)
    fun clock(c: Context): String? = c.packageManager.resolveActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS), 0)
        ?.activityInfo?.packageName?.takeIf { it != "android" }
    private var allowedCache = emptySet<String>() to 0L
    /** This app, the default Phone/Messages/Clock apps, Google Keep, Recorder, Claude, pm, every enabled keyboard, and system permission/call screens. */
    fun allowed(c: Context): Set<String> {
        if (System.currentTimeMillis() - allowedCache.second < 60_000) return allowedCache.first
        val ime = c.getSystemService(InputMethodManager::class.java).enabledInputMethodList.map { it.packageName }
        val set = (listOfNotNull(c.packageName, dialer(c), sms(c), clock(c)) + ime + listOf(
            "android", "com.android.phone", "com.android.server.telecom",
            "com.android.permissioncontroller", "com.google.android.permissioncontroller",
            "com.google.android.keep", "com.google.android.apps.recorder", "com.anthropic.claude",
            "dev.georgeamccarthy.pm",
        )).toSet()
        allowedCache = set to System.currentTimeMillis()
        return set
    }

    private fun mins(hhmm: String) = hhmm.split(":").let { it[0].toInt() * 60 + it[1].toInt() }
    /** Epoch seconds when the current bedtime window ends, or 0 if we're outside it (or there's no bedtime). */
    fun bedtimeEnd(c: Context): Long {
        val bed = bedtime(c)?.split("-") ?: return 0
        val now = java.time.ZonedDateTime.now()
        val m = now.hour * 60 + now.minute
        val s = mins(bed[0]); val e = mins(bed[1])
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
        c.startActivity(Intent(c, LockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        if (broadcast) thread { post(c, "LOCK $end $DEVICE") }
    }

    /** Act on one ntfy message from the other device. */
    fun handle(c: Context, msg: String) {
        val p = msg.split(" ")
        if (p.size == 4 && p[0] == "BED" && p[3] != DEVICE) {  // BED <window> <until epoch, 0 = permanent> <device>
            val until = p[2].toLongOrNull() ?: return
            if (!validBed(p[1]) || (until != 0L && until * 1000 <= System.currentTimeMillis())) return
            if (active(c)) { thread { post(c, "BEDNO $until $DEVICE") }; return }
            if (until == 0L) prefs(c).edit().putString("bed", p[1]).remove("bed_tmp").remove("bed_tmp_until").apply()
            else prefs(c).edit().putString("bed_tmp", p[1]).putLong("bed_tmp_until", until).apply()
            thread { post(c, "BEDOK $until $DEVICE") }
            return
        }
        if (p.size != 3 || p[2] == DEVICE) return
        val end = p[1].toLongOrNull() ?: return
        if (p[0] != "LOCK" || end * 1000 <= System.currentTimeMillis()) return
        // Laptop started a lockdown: lock straight away (the accessibility service lets us start activities from the background).
        if (end > end(c)) start(c, end, false)
        // Tell the laptop we got it; it warns when a lock goes unconfirmed (e.g. the phone is on an old topic).
        thread { post(c, "ACK $end $DEVICE") }
    }

    /** Replay the last few hours of the topic (blocking): catches a laptop lockdown the stream missed. */
    fun catchUp(c: Context) = runCatching {
        val topic = topic(c) ?: return@runCatching
        val conn = URL("${server(c)}/$topic/json?poll=1&since=3h").openConnection() as HttpURLConnection
        conn.connectTimeout = 5000; conn.readTimeout = 5000
        conn.inputStream.bufferedReader().forEachLine { l ->
            val j = JSONObject(l)
            if (j.optString("event") == "message") handle(c, j.optString("message"))
        }
    }

    fun post(c: Context, msg: String) = runCatching {
        val topic = topic(c) ?: return@runCatching
        val conn = URL("${server(c)}/$topic").openConnection() as HttpURLConnection
        conn.requestMethod = "POST"; conn.doOutput = true
        conn.outputStream.use { it.write(msg.toByteArray()) }
        conn.responseCode; conn.disconnect()
    }

    fun channels(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("sync", "Sync connection", NotificationManager.IMPORTANCE_MIN))
    }

    fun launch(c: Context, pkg: String) {
        c.packageManager.getLaunchIntentForPackage(pkg)?.let { c.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun blockerOn(c: Context) = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        ?.split(':')?.any { it.startsWith(c.packageName + "/") } == true
}

/** Sends you back to the lock screen whenever a non-allowed app comes to the front. */
class BlockerService : AccessibilityService() {
    private val h = Handler(Looper.getMainLooper())
    private var fg = ""
    // Bedtime can begin while you're sitting in an app, with no window event to react to.
    private val check = object : Runnable {
        override fun run() {
            if (Lock.active(this@BlockerService) && fg !in Lock.allowed(this@BlockerService) && fg != "com.android.systemui")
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
        if (pkg in Lock.allowed(this)) return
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
        // The launcher isn't allowed, so every allowed app needs a button here or it can't be opened.
        val apps = listOf("Phone" to Lock.dialer(this), "Messages" to Lock.sms(this), "Clock" to Lock.clock(this),
            "Claude" to "com.anthropic.claude", "pm" to "dev.georgeamccarthy.pm",
            "Keep" to "com.google.android.keep", "Recorder" to "com.google.android.apps.recorder")
        for ((label, pkg) in apps)
            if (pkg != null && packageManager.getLaunchIntentForPackage(pkg) != null) root.addView(Button(this).apply { text = label; setOnClickListener { Lock.launch(this@LockActivity, pkg) } })
        setContentView(root)
    }

    private val tick = object : Runnable {
        override fun run() {
            val left = Lock.until(this@LockActivity) - System.currentTimeMillis() / 1000
            if (left <= 0) { finish(); return }
            val why = if (Lock.bedtimeEnd(this@LockActivity) >= Lock.end(this@LockActivity)) "Bedtime" else "Locked"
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
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        // Pair first, so the catch-up below already reads the new topic.
        val note = intent?.dataString?.let { Lock.pair(this, it) ?: "Paired with the laptop." }
        thread { Lock.catchUp(this) }.join(6000) // a laptop lockdown already running? join it instead of picking a time
        if (Lock.active(this)) { Lock.start(this, Lock.until(this), false); finish(); return }
        show(note)
    }

    private fun show(note: String?) {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(64, 160, 64, 64) }
        fun text(t: String, size: Float = 16f) = root.addView(TextView(this).apply { text = t; textSize = size; setPadding(0, 24, 0, 8) })
        if (note != null) text(note)
        if (!Lock.blockerOn(this)) {
            text("The blocker is off, so lockdowns can't keep you out of other apps. Turn on Lockdown under Accessibility " +
                "(if it's greyed out: App info → ⋮ → Allow restricted settings, then try again).")
            root.addView(Button(this).apply { text = "Open Accessibility settings"
                setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } })
        }
        val mins = EditText(this).apply { setText("40"); inputType = InputType.TYPE_CLASS_NUMBER; hint = "minutes" }
        text(if (Lock.topic(this) != null) "Lock phone + laptop for (minutes):" else "Lock this phone for (minutes):", 20f)
        root.addView(mins)
        root.addView(Button(this).apply {
            text = "Start lockdown"
            setOnClickListener {
                val m = mins.text.toString().toLongOrNull() ?: return@setOnClickListener
                Lock.start(this@MainActivity, System.currentTimeMillis() / 1000 + m * 60, true); finish()
            }
        })

        text("Laptop", 20f)
        text(if (Lock.topic(this) != null) "Paired. To re-pair, run `lockdown pair` on the laptop and scan the code or paste the link:"
             else "Not paired. Run `lockdown pair` on the laptop and scan the code with the camera, or paste the link:")
        val link = EditText(this).apply { hint = "lockdown://pair?..."; setSingleLine() }
        root.addView(link)
        root.addView(Button(this).apply { text = "Pair"
            setOnClickListener { show(Lock.pair(this@MainActivity, link.text.toString()) ?: "Paired with the laptop.") } })

        text("Bedtime", 20f)
        text("Every night in this window only Phone, Messages and Clock work. HH:MM-HH:MM, blank for none.")
        val bed = EditText(this).apply { setText(Lock.usualBedtime(this@MainActivity) ?: ""); hint = "00:00-06:00"; setSingleLine() }
        root.addView(bed)
        root.addView(Button(this).apply { text = "Save bedtime"
            setOnClickListener {
                val v = bed.text.toString().trim()
                if (v.isNotEmpty() && !Lock.validBed(v)) { show("Bedtime must look like 00:00-06:00."); return@setOnClickListener }
                Lock.setBedtime(this@MainActivity, v.ifEmpty { null }); show(if (v.isEmpty()) "Bedtime off." else "Bedtime set to $v.")
            } })
        setContentView(android.widget.ScrollView(this).apply { addView(root) })
    }
}

/** Keeps a streaming connection to the ntfy topic, so a lockdown started on the laptop locks the phone too. */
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
    private var since = "12h" // all ntfy keeps; expired or already-applied locks are ignored

    private fun loop() {
        while (running) {
            runCatching {
                val topic = Lock.topic(this) ?: run { Thread.sleep(10_000); return@runCatching }
                val conn = URL("${Lock.server(this)}/$topic/json?since=$since").openConnection() as HttpURLConnection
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

    override fun onDestroy() { running = false; started = false }
    override fun onBind(i: Intent?) = null

    companion object { @Volatile var started = false }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        c.startForegroundService(Intent(c, SyncService::class.java))
        if (Lock.active(c)) Lock.start(c, Lock.until(c), false)
    }
}
