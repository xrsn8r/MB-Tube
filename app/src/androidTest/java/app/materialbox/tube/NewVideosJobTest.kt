package app.materialbox.tube

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.job.JobScheduler
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.materialbox.tube.core.Core
import app.materialbox.tube.core.CoreInfo
import app.materialbox.tube.data.Channel
import app.materialbox.tube.data.Choices
import java.util.function.BiFunction
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Android itself starts the check for new videos, with the app not on the screen. */
@RunWith(AndroidJUnit4::class)
class NewVideosJobTest {
    private val on = InstrumentationRegistry.getInstrumentation()
    private val app = on.targetContext.applicationContext as TubeApp
    private val ivy = "UC" + "a".repeat(22)
    private val said = app.getSystemService(NotificationManager::class.java)
    @Volatile private var more = false; @Volatile private var looks = 0

    private fun run(command: String) = on.uiAutomation.executeShellCommand(command).use { p -> ParcelFileDescriptor.AutoCloseInputStream(p).use { it.readBytes().decodeToString() } }
    private fun until(what: String, met: () -> Boolean) { val end = System.currentTimeMillis() + 30_000; while (System.currentTimeMillis() < end) { if (met()) return; Thread.sleep(100) }; throw AssertionError("Not in 30 s: $what") }
    private fun new() = said.activeNotifications.filter { it.tag == "new" }

    @Test fun androidStartsIt() {
        on.uiAutomation.grantRuntimePermission(app.packageName, Manifest.permission.POST_NOTIFICATIONS)
        fun one(id: String, ago: Int) = """{"video":"$id","channel":"$ivy","title":"Building a boat, $id","published":${System.currentTimeMillis() - ago * 3_600_000L}}"""
        app.container.core = { Core(CoreInfo(1, 1, "", "", ""), BiFunction { call, _ -> if (call != "feed") """{"ok":[]}""" else """{"ok":{"items":[${if (more) one("new", 1) + "," else ""}${one("old", 9)}]}}""".also { looks++ } }) }
        on.runOnMainSync {
            app.container.prefs.change { Choices(titles = false, pictures = false, dislikes = false) }
            app.container.subscriptions.add(listOf(Channel(ivy, "Ivy Lane"))); app.container.newVideos.ring(ivy, true)
        }
        until("the check is planned") { app.getSystemService(JobScheduler::class.java).getPendingJob(72) != null }
        // Android may start a newly planned check by itself as well, so there can be more than one look.
        run("cmd jobscheduler run -f ${app.packageName} 72"); until("the first look") { looks >= 1 }; Thread.sleep(1_000); assertEquals(0, new().size)
        more = true; run("cmd jobscheduler run -f ${app.packageName} 72"); until("the notification") { new().size == 1 }
        val n = new().single().notification; assertEquals("Ivy Lane", n.extras.getString(Notification.EXTRA_TITLE)); assertEquals("Building a boat, new", n.extras.getString(Notification.EXTRA_TEXT))
    }

    @After fun end() {
        on.runOnMainSync { app.container.newVideos.ring(ivy, false); app.container.subscriptions.toggle(Channel(ivy, "Ivy Lane")); app.container.prefs.change { Choices() } }
        said.cancelAll(); app.container.core = { app.container.cores.core() }
    }
}
