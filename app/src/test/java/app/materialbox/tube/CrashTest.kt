package app.materialbox.tube

import android.content.Context
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CrashTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val file = File(context.filesDir, "last_crash.txt")
    private fun inTheCore() = NullPointerException("x").apply { stackTrace = arrayOf(StackTraceElement("com.liskovsoft.sharedutils.rx.RxHelper", "run", "RxHelper.java", 1)) }
    private fun tell(thread: Thread, e: Throwable) = runCatching { Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(thread, e) }
    @After fun clean() { file.delete() }

    @Test fun theCoresBackgroundDoesNotEndTheApp() {
        tell(Thread("Rx"), RuntimeException("around", inTheCore())); assertNull(Crash.pending(context))
        // On the main thread it does, and so does an error of the app's own.
        assertFalse(Crash.fromTheCore(main = true, inTheCore())); assertFalse(Crash.fromTheCore(main = false, IllegalStateException("mine")))
        assertFalse(Crash.fromTheCore(main = false, OutOfMemoryError().apply { stackTrace = inTheCore().stackTrace }))
    }

    @Test fun keepsWhatEndedTheApp() {
        val before = Thread.getDefaultUncaughtExceptionHandler()
        try {
            Thread.setDefaultUncaughtExceptionHandler { _, _ -> }; Crash.watch(context)
            tell(Thread("worker"), IllegalStateException("https://example.com/a?key=secret and " + "k".repeat(60)))
        } finally { Thread.setDefaultUncaughtExceptionHandler(before) }
        val report = Crash.pending(context)!!
        assertTrue(report, "IllegalStateException" in report && "CrashTest.kt" in report && "worker" in report && BuildConfig.VERSION_NAME in report)
        assertFalse(report, "secret" in report || "kkkk" in report)
    }

    @Test fun showsItInsteadOfTheApp() {
        file.writeText("What happened")
        val main = Robolectric.buildActivity(MainActivity::class.java).create().get()
        assertTrue(main.isFinishing); assertEquals(CrashActivity::class.java.name, shadowOf(main).nextStartedActivity.component?.className)
        ActivityScenario.launch(CrashActivity::class.java).onActivity { a ->
            val found = ArrayList<android.view.View>(); a.window.decorView.findViewsWithText(found, "What happened", android.view.View.FIND_VIEWS_WITH_TEXT); assertTrue(found.any { it is TextView })
            found.clear(); a.window.decorView.findViewsWithText(found, "Start clean", android.view.View.FIND_VIEWS_WITH_TEXT); assertNotNull(found.firstOrNull())
        }
    }

    @Test fun aCleanStartForgetsOnlyTheOpenVideoAndDownloadedCores() {
        val open = File(context.filesDir, "open.json").apply { writeText("[]") }; val history = File(context.filesDir, "history.json").apply { writeText("[]") }
        File(context.filesDir, "cores").mkdirs(); File(context.filesDir, "cores/26122815.apk").writeText("x")
        Crash.startClean(context)
        assertFalse(open.exists()); assertTrue(history.exists())
        assertTrue("26122815" in context.getSharedPreferences("cores", Context.MODE_PRIVATE).getStringSet("bad", null)!!)
    }

    @Test fun findsTheWordsInABinaryReport() = assertEquals("signal 11 (SIGSEGV)\nlibj2v8.so", Crash.words(byteArrayOf(1, 2) + "signal 11 (SIGSEGV)".toByteArray() + byteArrayOf(0, 7) + "libj2v8.so".toByteArray() + byteArrayOf(3)))
}
