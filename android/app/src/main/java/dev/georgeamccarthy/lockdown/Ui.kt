package dev.georgeamccarthy.lockdown

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import kotlin.concurrent.thread

/** The laptop's look: Omarchy's Tokyo Night colours, JetBrains Mono, and Nerd Font icons (res/font is a subset of
 *  JetBrainsMono Nerd Font with just Latin text and the icons below), laid out like the laptop's Lockdown menu. */
class Kit(private val a: Activity) {
    companion object {
        val BG = Color.parseColor("#1a1b26"); val ROW = Color.parseColor("#24283b"); val PRESSED = Color.parseColor("#414868")
        val FG = Color.parseColor("#a9b1d6"); val BRIGHT = Color.parseColor("#c0caf5"); val DIM = Color.parseColor("#565f89")
        val ACCENT = Color.parseColor("#7aa2f7"); val RED = Color.parseColor("#f7768e"); val GREEN = Color.parseColor("#9ece6a")
        val YELLOW = Color.parseColor("#e0af68"); val MAGENTA = Color.parseColor("#bb9af7")
        private fun i(cp: Int) = String(Character.toChars(cp))
        val LOCK = i(0xF033E); val BLOCK = i(0xF00AD); val SLEEP = i(0xF04B2); val LAPTOP = i(0xF0322); val UPDATE = i(0xF06B0)
        val ALERT = i(0xF0026); val BACK = i(0xF004D); val MORE = i(0xF0142); val PHONE = i(0xF03F2); val MESSAGE = i(0xF0361)
        val CLOCK = i(0xF0954); val APPS = i(0xF003B); val TIMER = i(0xF051B)
    }

    private val regular: Typeface = a.resources.getFont(R.font.jbm_regular)
    private val bold: Typeface = a.resources.getFont(R.font.jbm_bold)
    fun dp(n: Int) = (n * a.resources.displayMetrics.density).toInt()
    private fun round(color: Int, r: Int = 14) = GradientDrawable().apply { setColor(color); cornerRadius = dp(r).toFloat() }

    /** A fresh scrolling page; returns the column to fill. */
    fun page(): LinearLayout {
        a.window.setBackgroundDrawable(ColorDrawable(BG))
        val col = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(28), dp(20), dp(28)) }
        a.setContentView(ScrollView(a).apply {
            isFillViewport = true; addView(col)
            setOnApplyWindowInsetsListener { v, ins ->
                val b = ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout())
                v.setPadding(b.left, b.top, b.right, b.bottom); ins
            }
        })
        return col
    }

    fun text(t: String, size: Float = 15f, color: Int = FG, heavy: Boolean = false, top: Int = 0) = TextView(a).apply {
        text = t; textSize = size; setTextColor(color); typeface = if (heavy) bold else regular
        setPadding(0, dp(top), 0, 0); setLineSpacing(0f, 1.15f)
    }

    fun section(parent: LinearLayout, label: String) =
        parent.addView(text(label.uppercase(), 12f, DIM, heavy = true, top = 28).apply { letterSpacing = 0.12f; setPadding(dp(4), dp(28), 0, dp(10)) })

    /** A menu row like the laptop's: icon, title, description. Returns the description, to update in place. */
    fun row(parent: LinearLayout, icon: String, title: String, desc: String?, tint: Int = ACCENT, onClick: () -> Unit): TextView {
        val d = text(desc ?: "", 13.5f, DIM, top = 2).apply { visibility = if (desc.isNullOrEmpty()) View.GONE else View.VISIBLE }
        parent.addView(LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(14), dp(12), dp(14)); isClickable = true; isFocusable = true
            background = RippleDrawable(ColorStateList.valueOf(PRESSED), round(ROW), null)
            setOnClickListener { onClick() }
            addView(text(icon, 24f, tint).apply { gravity = Gravity.CENTER; minWidth = dp(40) })
            addView(LinearLayout(a).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, dp(8), 0)
                addView(text(title, 16.5f, BRIGHT, heavy = true)); addView(d)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(text(MORE, 18f, DIM))
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        return d
    }

    fun back(parent: LinearLayout, label: String, onClick: () -> Unit) =
        parent.addView(text("$BACK  $label", 15f, DIM).apply { setPadding(dp(4), dp(4), dp(16), dp(20)); setOnClickListener { onClick() } })

    fun input(initial: String, hint: String, type: Int) = EditText(a).apply {
        setText(initial); this.hint = hint; inputType = type; setSingleLine(); typeface = regular; textSize = 17f
        setTextColor(BRIGHT); setHintTextColor(DIM); background = round(ROW); setPadding(dp(16), dp(16), dp(16), dp(16))
        setSelection(text.length)
    }

    fun button(parent: LinearLayout, label: String, onClick: () -> Unit) = parent.addView(text(label, 16f, BG, heavy = true).apply {
        gravity = Gravity.CENTER; setPadding(0, dp(16), 0, dp(16)); isClickable = true
        background = RippleDrawable(ColorStateList.valueOf(Color.parseColor("#c0caf5")), round(ACCENT), null)
        setOnClickListener { onClick() }
    }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })

    fun showKeyboard(v: View) { v.requestFocus(); v.postDelayed({ a.getSystemService(InputMethodManager::class.java).showSoftInput(v, 0) }, 150) }
}

/** "1:05:09" or "5:09". */
fun left(secs: Long) = if (secs >= 3600) "%d:%02d:%02d".format(secs / 3600, secs / 60 % 60, secs % 60) else "%d:%02d".format(secs / 60, secs % 60)

class MainActivity : Activity() {
    private lateinit var k: Kit
    private val h = Handler(Looper.getMainLooper())
    private var note: Pair<String, Int>? = null
    private var status: TextView? = null
    private var shownOut = false
    private var sub = false
    private val backToHome = OnBackInvokedCallback { home() }
    private val KNOWN = mapOf(
        "X" to setOf("x.com", "twitter.com", "com.twitter.android"), "YouTube" to setOf("youtube.com", "youtu.be", "com.google.android.youtube"),
        "Instagram" to setOf("instagram.com", "com.instagram.android"), "Reddit" to setOf("reddit.com", "redd.it", "com.reddit.frontpage"),
        "TikTok" to setOf("tiktok.com", "com.zhiliaoapp.musically"), "Facebook" to setOf("facebook.com", "com.facebook.katana"),
        "LinkedIn" to setOf("linkedin.com", "com.linkedin.android"), "Discord" to setOf("discord.com", "discord", "com.discord"),
        "Twitch" to setOf("twitch.tv", "tv.twitch.android.app"), "WhatsApp" to setOf("whatsapp.com", "com.whatsapp"),
        "Netflix" to setOf("netflix.com", "com.netflix.mediaclient"), "Bluesky" to setOf("bsky.app", "xyz.blueskyweb.app"),
        "Threads" to setOf("threads.com", "threads.net", "com.instagram.barcelona"))
    private val now get() = System.currentTimeMillis() / 1000
    private val paired get() = Lock.topic(this) != null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        k = Kit(this)
        Lock.channels(this)
        requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 0)
        startForegroundService(Intent(this, SyncService::class.java))
        val pm = getSystemService(android.os.PowerManager::class.java)
        if (!pm.isIgnoringBatteryOptimizations(packageName))
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        // Pair first, so the catch-up below already reads the new topic.
        intent?.dataString?.let { link -> say(Lock.pair(this, link)?.let { it to Kit.RED } ?: ("Paired with the laptop." to Kit.GREEN)) }
        thread { Lock.catchUp(this) }.join(6000) // a laptop lockdown already running? join it instead of picking a time
        if (Lock.active(this)) { Lock.start(this, Lock.until(this), false); finish(); return }
    }

    override fun onResume() { super.onResume(); if (!sub) home() }
    override fun onPause() { super.onPause(); h.removeCallbacks(tick) }

    private fun say(n: Pair<String, Int>) { note = n }

    private fun setSub(on: Boolean) {
        if (on == sub) return
        if (on) onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, backToHome)
        else onBackInvokedDispatcher.unregisterOnBackInvokedCallback(backToHome)
        sub = on
    }

    private val tick = object : Runnable {
        override fun run() {
            val out = Lock.outActive(this@MainActivity)
            if (out != shownOut) { home(); return }
            status?.apply {
                if (out) { text = "Locked out until ${Lock.hhmm(Lock.outEnd(context))} · ${left(Lock.outEnd(context) - now)} left"; setTextColor(Kit.RED) }
                else { text = "Nothing blocked" + (Lock.usualBedtime(context)?.let { " · bedtime at ${it.substringBefore('-')}" } ?: ""); setTextColor(Kit.DIM) }
            }
            h.removeCallbacks(this); h.postDelayed(this, 1000)
        }
    }

    /** Names for the lockout list: one name per site/app group (like the laptop's GROUPS), other sites as they are,
     *  installed apps by their label; app packages that aren't installed are left out. */
    private fun names(items: Set<String>): String {
        val n = items.mapNotNull { item ->
            KNOWN.entries.firstOrNull { item in it.value }?.key
                ?: if (item.count { it == '.' } < 2) item
                else if (packageManager.getLaunchIntentForPackage(item) != null) Lock.label(this, item) else null
        }.distinct().sortedBy { it.lowercase() }
        return n.take(4).joinToString(", ") + if (n.size > 4) " +${n.size - 4} more" else ""
    }

    private fun home() {
        setSub(false)
        val r = k.page()
        r.addView(k.text("Lockdown", 32f, Kit.BRIGHT, heavy = true))
        status = k.text("", 14f, Kit.DIM, top = 4).also { r.addView(it) }
        note?.let { (t, c) -> r.addView(k.text(t, 14f, c, top = 14)) }; note = null
        shownOut = Lock.outActive(this)

        if (!Lock.blockerOn(this)) {
            k.section(r, "Needs you")
            k.row(r, Kit.ALERT, "Turn on the blocker", "Lockdown needs Accessibility access to keep you out of apps. " +
                "Greyed out? App info → ⋮ → Allow restricted settings, then try again.", Kit.RED) {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }

        k.section(r, "Start")
        val both = if (paired) "phone + laptop" else "this phone"
        k.row(r, Kit.LOCK, "Lockdown", "Only Phone, Messages, Clock and a few essentials, on $both") { durations("Lockdown") }
        if (shownOut) k.row(r, Kit.BLOCK, "Extend lockout", "Blocking ${names(Lock.outItems(this))}", Kit.RED) { durations("Lockout") }
        else {
            val list = Lock.outList(this)
            k.row(r, Kit.BLOCK, "Lockout", if (list.isEmpty()) "Block your time sinks, everything else keeps working. Pick them on the laptop: lockdown lockout edit"
                                            else "Block ${names(list)} on $both") {
                if (Lock.outList(this).isEmpty()) { say("Your lockout list is empty: pick it on the laptop with lockdown lockout edit." to Kit.YELLOW); home() }
                else durations("Lockout")
            }
        }

        k.section(r, "Settings")
        k.row(r, Kit.SLEEP, "Bedtime", Lock.usualBedtime(this)?.let { "${it.replace("-", "–")} every night: only Phone, Messages and Clock" } ?: "Off", Kit.MAGENTA) { bedtime() }
        k.row(r, Kit.LAPTOP, "Laptop", if (paired) "Paired: lockdowns, lockouts and bedtime sync both ways" else "Not paired: run lockdown pair on the laptop") { pair() }
        lateinit var upd: TextView
        upd = k.row(r, Kit.UPDATE, "Updates", if (Update.allowed(this)) "Version ${Update.version(this)}, updates itself from GitHub. Tap to check now."
                                              else "Version ${Update.version(this)}. Tap to let Lockdown update itself.") {
            if (!Update.allowed(this)) startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            else { upd.text = "Checking…"; thread { val res = Update.check(this); runOnUiThread { upd.text = res } } }
        }
        tick.run()
    }

    /** "How long?", like the laptop's second menu. */
    private fun durations(mode: String) {
        setSub(true)
        val r = k.page()
        k.back(r, mode) { home() }
        r.addView(k.text("How long?", 28f, Kit.BRIGHT, heavy = true))
        val on = if (paired) "on phone + laptop" else "on this phone"
        r.addView(k.text(when {
            mode == "Lockdown" -> "Only the essentials work, $on."
            shownOut -> "A lockout can only get longer."
            else -> "Blocks ${names(Lock.outList(this))}, $on."
        }, 14f, Kit.DIM, top = 6))
        k.section(r, mode)
        for (m in listOf(25, 40, 60, 90, 120))
            k.row(r, Kit.TIMER, "$m min", "until ${Lock.hhmm(now + m * 60)}") { go(mode, m.toLong()) }
        k.row(r, Kit.TIMER, "Custom…", null) { form(mode, "How long?", "In minutes, from now.", "", "minutes", InputType.TYPE_CLASS_NUMBER, "Start") {
            val m = it.toLongOrNull()?.takeIf { m -> m > 0 } ?: return@form "Type a number of minutes."
            go(mode, m); null
        } }
    }

    private fun go(mode: String, mins: Long) {
        val end = now + mins * 60
        if (mode == "Lockdown") { Lock.start(this, end, true); finish(); return }
        if (Lock.lockout(this, end, emptySet(), true))
            say("Locked out until ${Lock.hhmm(Lock.outEnd(this))}" + (if (paired) " on phone + laptop." else ".") to Kit.GREEN)
        else say("Already locked out until ${Lock.hhmm(Lock.outEnd(this))}." to Kit.YELLOW)
        home()
    }

    private fun bedtime() = form("Settings", "Bedtime", (if (paired) "Shared with the laptop: changing it here changes both. " else "") +
        "Every night in this window only the essentials work. Leave it blank for no bedtime.",
        Lock.usualBedtime(this) ?: "", "23:00-08:45", InputType.TYPE_CLASS_TEXT, "Save") {
        if (Lock.active(this)) return@form "Can't change bedtime during a lockdown."
        if (it.isNotEmpty() && !Lock.validBed(it)) return@form "Write it like 23:00-08:45."
        Lock.setBedtime(this, it.ifEmpty { null })
        say((if (it.isEmpty()) "Bedtime off." else "Bedtime set to ${it.replace("-", "–")}${if (paired) " on phone + laptop" else ""}.") to Kit.GREEN); null
    }

    private fun pair() = form("Settings", "Pair with the laptop", (if (paired) "Paired. To pair again, " else "") +
        "run lockdown pair on the laptop and scan the QR code with the camera, or paste the link here.",
        "", "lockdown://pair?…", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, "Pair") {
        Lock.pair(this, it) ?: run { say("Paired with the laptop." to Kit.GREEN); null }
    }

    /** One text field and a button. submit returns an error to show, or null when done (back to the start screen). */
    private fun form(backTo: String, title: String, help: String, initial: String, hint: String, type: Int, action: String, submit: (String) -> String?) {
        setSub(true)
        val r = k.page()
        k.back(r, backTo) { home() }
        r.addView(k.text(title, 28f, Kit.BRIGHT, heavy = true))
        r.addView(k.text(help, 14f, Kit.DIM, top = 6).apply { setPadding(0, k.dp(6), 0, k.dp(20)) })
        val field = k.input(initial, hint, type)
        r.addView(field)
        val err = k.text("", 14f, Kit.RED, top = 10).apply { visibility = View.GONE }
        r.addView(err)
        val done = { val e = submit(field.text.toString().trim()); if (e == null) home() else { err.text = e; err.visibility = View.VISIBLE } }
        field.setOnEditorActionListener { _, _, _ -> done(); true }
        k.button(r, action) { done() }
        k.showKeyboard(field)
    }
}

/** Shown during a lockdown or bedtime: the time left, and the only apps that can be opened. */
class LockActivity : Activity() {
    private val h = Handler(Looper.getMainLooper())
    private lateinit var k: Kit
    private lateinit var why: TextView
    private lateinit var until: TextView
    private lateinit var count: TextView
    private lateinit var icon: TextView

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        k = Kit(this)
        // Back does nothing while locked (Android 16 no longer calls onBackPressed).
        onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) { if (!Lock.active(this)) finish() }
        val r = k.page().apply { gravity = Gravity.CENTER_HORIZONTAL }
        icon = k.text(Kit.LOCK, 56f, Kit.ACCENT, top = 48).apply { gravity = Gravity.CENTER }
        why = k.text("", 26f, Kit.BRIGHT, heavy = true, top = 12).apply { gravity = Gravity.CENTER }
        until = k.text("", 15f, Kit.DIM, top = 2).apply { gravity = Gravity.CENTER }
        count = k.text("", 52f, Kit.BRIGHT, top = 18).apply { gravity = Gravity.CENTER }
        for (v in listOf(icon, why, until, count)) r.addView(v, LinearLayout.LayoutParams(-1, -2))
        k.section(r, "You can still use")
        // The launcher isn't allowed, so every allowed app needs a row here or it can't be opened.
        val apps = listOf(Triple("Phone", Lock.dialer(this), Kit.PHONE), Triple("Messages", Lock.sms(this), Kit.MESSAGE),
            Triple("Clock", Lock.clock(this), Kit.CLOCK), Triple("Claude", "com.anthropic.claude", Kit.APPS),
            Triple("Gemini", "com.google.android.apps.bard", Kit.APPS),
            Triple("pm", "dev.georgeamccarthy.pm", Kit.APPS), Triple("Keep", "com.google.android.keep", Kit.APPS),
            Triple("Recorder", "com.google.android.apps.recorder", Kit.APPS),
            Triple("Waking Up", "org.wakingup.android", Kit.APPS))
        for ((label, pkg, ic) in apps)
            if (pkg != null && packageManager.getLaunchIntentForPackage(pkg) != null) k.row(r, ic, label, null) { Lock.launch(this, pkg) }
    }

    private val tick = object : Runnable {
        override fun run() {
            val end = Lock.until(this@LockActivity)
            val secs = end - System.currentTimeMillis() / 1000
            if (secs <= 0) { finish(); return }
            val bed = Lock.bedtimeEnd(this@LockActivity) >= Lock.end(this@LockActivity)
            icon.text = if (bed) Kit.SLEEP else Kit.LOCK; icon.setTextColor(if (bed) Kit.MAGENTA else Kit.ACCENT)
            why.text = if (bed) "Bedtime" else "Locked down"
            until.text = "until ${Lock.hhmm(end)}"
            count.text = left(secs)
            h.postDelayed(this, 1000)
        }
    }
    override fun onResume() { super.onResume(); tick.run() }
    override fun onPause() { super.onPause(); h.removeCallbacks(tick) }
}
