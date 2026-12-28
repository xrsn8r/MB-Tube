package app.materialbox.tube

import android.app.Activity
import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.util.Log
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.edit
import app.materialbox.tube.core.Cores
import app.materialbox.tube.tv.TvActivity
import app.materialbox.tube.tv.isTv
import app.materialbox.tube.tv.startOver
import java.io.File

/** Keeps what ended the app, for [CrashActivity] to show at the next start. */
object Crash {
    private fun file(context: Context) = File(context.filesDir, "last_crash.txt")
    private fun head(what: String) = "MB Tube ${BuildConfig.VERSION_NAME}, ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT})\n$what\n\n"

    fun watch(context: Context) {
        val app = context.applicationContext ?: context; val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            // SmartTube hands errors of its background work to this handler. Nobody waits for them, and the app can go on.
            if (fromTheCore(thread === Looper.getMainLooper().thread, error)) Log.e("MB Tube", "In the core's background", error)
            else {
                runCatching { file(app).writeText(head("Thread: ${thread.name}") + tidy(error.stackTraceToString())) }
                before?.uncaughtException(thread, error)
            }
        }
        runCatching { native(app) }
    }

    internal fun fromTheCore(main: Boolean, error: Throwable) = !main && error !is VirtualMachineError &&
        generateSequence(error) { it.cause.takeIf { c -> c !== it } }.take(8).any { e -> e.stackTrace.any { it.className.startsWith("com.liskovsoft.") } }

    /** A crash outside of Kotlin, such as in the JavaScript engine, leaves no error behind. Android remembers it. */
    private fun native(app: Context) {
        val kept = app.getSharedPreferences("crash", Context.MODE_PRIVATE)
        val last = app.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 5).firstOrNull { it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE || it.reason == ApplicationExitInfo.REASON_ANR } ?: return
        if (last.timestamp <= kept.getLong("seen", 0)) return
        kept.edit { putLong("seen", last.timestamp) }
        if (System.currentTimeMillis() - last.timestamp > 86_400_000 || file(app).exists()) return
        val trace = runCatching { last.traceInputStream?.use { it.readNBytesUpTo(400_000) } }.getOrNull()?.let(::words).orEmpty()
        file(app).writeText(head(if (last.reason == ApplicationExitInfo.REASON_ANR) "It stopped answering" else "It ended outside of the app's own code") + tidy(last.description.orEmpty() + "\n\n" + trace))
    }

    private fun java.io.InputStream.readNBytesUpTo(n: Int): ByteArray { val to = java.io.ByteArrayOutputStream(); val part = ByteArray(8_192); while (to.size() < n) { val got = read(part); if (got < 0) break; to.write(part, 0, got) }; return to.toByteArray() }

    /** The readable parts of a report that's partly binary. */
    internal fun words(of: ByteArray): String = Regex("[\\x20-\\x7e\\n\\t]{6,}").findAll(String(of, Charsets.ISO_8859_1)).joinToString("\n") { it.value }.take(12_000)

    /** Without the ends of addresses and anything that looks like a key: the report is meant to be sent to someone. */
    internal fun tidy(report: String) = report.replace(Regex("(https?://[^\\s?]+)\\?\\S+"), "$1?…").lines().joinToString("\n") { if (it.trimStart().startsWith("at ")) it else it.replace(Regex("[A-Za-z0-9_\\-/+=]{40,}"), "…") }

    fun pending(context: Context): String? = file(context).takeIf { it.exists() }?.let { runCatching { it.readText() }.getOrNull() }
    fun clear(context: Context) { file(context).delete() }

    /** What may crash the app again and can be had again: the video that was open and downloaded cores. The rest stays. */
    fun startClean(context: Context) { File(context.filesDir, "open.json").delete(); Cores.onlyBuiltIn(context) }

    /** Shows the last crash instead of the app. True if there was one. */
    fun shown(activity: Activity): Boolean {
        if (pending(activity) == null) return false
        activity.startActivity(Intent(activity, CrashActivity::class.java)); activity.finish(); return true
    }
}

/** What went wrong last time. Without Compose, which may be what crashed. */
class CrashActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val report = Crash.pending(this) ?: return finish()
        val gap = (20 * resources.displayMetrics.density).toInt()
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(gap, gap, gap, gap) }
        fun say(text: String, size: Float) = column.addView(TextView(this).apply { setText(text); textSize = size; setPadding(0, 0, 0, gap / 2) })
        fun button(text: String, does: () -> Unit) = Button(this).apply { setText(text); setOnClickListener { does() } }.also(column::addView)
        fun open(clean: Boolean) { Crash.clear(this); if (clean) Crash.startClean(this); startOver(if (isTv) TvActivity::class.java else MainActivity::class.java) }
        say("MB Tube closed unexpectedly", 24f)
        say("If it keeps happening, start clean: that closes the video you had open and goes back to the YouTube core that came with the app. Your account, history and downloads stay.", 16f)
        button("Open MB Tube") { open(clean = false) }.requestFocus()
        button("Start clean") { open(clean = true) }
        if (!isTv) {
            button("Copy report") { getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("MB Tube report", report)) }
            button("Share report") { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report), null)) }
        }
        column.addView(TextView(this).apply { text = report; textSize = 12f; typeface = android.graphics.Typeface.MONOSPACE; setTextIsSelectable(!isTv); setPadding(0, gap, 0, 0) })
        setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(column) })
    }
}
