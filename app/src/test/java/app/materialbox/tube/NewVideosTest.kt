package app.materialbox.tube

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.job.JobScheduler
import androidx.test.core.app.ApplicationProvider
import app.materialbox.tube.core.Core
import app.materialbox.tube.core.CoreInfo
import app.materialbox.tube.data.Bells
import app.materialbox.tube.data.Better
import app.materialbox.tube.data.Channel
import app.materialbox.tube.data.Community
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.NewVideos
import app.materialbox.tube.data.Notify
import app.materialbox.tube.data.Subscriptions
import app.materialbox.tube.data.short
import java.util.concurrent.CopyOnWriteArrayList
import java.util.function.BiFunction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NewVideosTest {
    private val app = ApplicationProvider.getApplicationContext<Application>() as TubeApp
    private val ivy = "UC" + "a".repeat(22); private val salt = "UC" + "b".repeat(22); private val hour = 3_600_000L
    private fun waitFor(what: () -> Boolean) { val end = System.currentTimeMillis() + 8_000; while (!what()) { shadowOf(android.os.Looper.getMainLooper()).idle(); if (System.currentTimeMillis() > end) throw AssertionError("Waited too long"); Thread.sleep(10) } }

    private val asked = CopyOnWriteArrayList<String>()
    private fun community(answer: (String) -> Pair<Int, String>) = Community(OkHttpClient.Builder().addInterceptor { c ->
        val url = c.request().url.toString(); asked += url; val (code, text) = answer(url)
        Response.Builder().request(c.request()).protocol(Protocol.HTTP_1_1).code(code).message("").body(text.toResponseBody()).build()
    }.build(), java.nio.file.Files.createTempDirectory("tube").toFile(), CoroutineScope(Dispatchers.Default))

    @Test fun betterTitlesCountOnlyWhenViewersAgree() = runBlocking {
        val c = community { 200 to """{"boat":{"titles":[{"title":"How >iPhone cameras see a >boat","original":false,"votes":0,"locked":false}],"thumbnails":[{"timestamp":112.5,"original":false,"votes":3}],"randomTime":0.4},
            "down":{"titles":[{"title":"Bad","votes":-1}],"thumbnails":[{"timestamp":3,"votes":-2}]},"fine":{"titles":[{"title":"Same","original":true,"votes":4}],"thumbnails":[{"original":true,"votes":2}]},"kept":{"titles":[{"title":"Locked","votes":-1,"locked":true}]}}""" }
        val boat = c.find("boat"); assertEquals("How iPhone cameras see a boat", boat.title); assertTrue(boat.image!!.endsWith("videoID=boat&time=112.5"))
        for (id in listOf("down", "fine", "unknown")) assertEquals(id, Better(), c.find(id)); assertEquals("Locked", c.find("kept").title)
        assertTrue("Only a bit of the hash is sent: $asked", asked.all { Regex(".*/api/branding/[0-9a-f]{4}").matches(it) })
        assertEquals(Better(), community { 404 to "" }.find("x"))
    }

    @Test fun countsDislikes() = runBlocking {
        assertEquals(18787L, community { 200 to """{"id":"a","likes":111102,"dislikes":18787}""" }.dislikes("a")); assertNull(community { 404 to "" }.dislikes("a"))
        assertEquals(listOf("0", "999", "1K", "1.2K", "18K", "999K", "1.2M", "3B"), listOf(0L, 999, 1_000, 1_250, 18_787, 999_999, 1_234_567, 3_000_000_000).map(::short))
    }

    private fun v(id: String, c: String? = null, at: Long? = null, short: Boolean = false) = Item(id, channel = c, title = id, published = at, short = short)

    @Test fun knowsWhatIsNew() {
        val now = 1_000 * hour; val old = listOf(v("a2", ivy, now - 5 * hour), v("a1", ivy, now - 50 * hour))
        // From before the ones that were here, older than three days, a Short, or from a channel that's looked at for the first time.
        val feed = listOf(v("a3", ivy, now - hour), v("a2", ivy, now - 5 * hour), v("a0", ivy, now - 60 * hour), v("as", ivy, now - hour, short = true), v("b1", salt, now - hour))
        assertEquals(listOf("a3"), Subscriptions.newer(old, feed, now).map { it.video })
        assertTrue(Subscriptions.newer(listOf(v("z", ivy, now - 200 * hour)), listOf(v("y", ivy, now - 100 * hour)), now).isEmpty())
        // An account's list only has an order.
        assertEquals(listOf("n1", "n2"), Subscriptions.newer(listOf(v("k1"), v("k2")), listOf(v("n1"), v("k1"), v("n2"), v("k2"), v("older"))).map { it.video })
        assertTrue("The first look only gets a start", Subscriptions.newer(emptyList(), listOf(v("n1"))).isEmpty()); assertEquals(1, Subscriptions.newer(listOf(v("k")), listOf(v("n1"))).size)
    }

    @Test fun bellsDecide() {
        val all = listOf(Channel(ivy, "Ivy Lane"), Channel(salt, "Saltwind"), Channel("key", "Unknown")); val b = Bells(on = setOf(ivy, "gone"), off = setOf(salt))
        assertEquals(emptySet<String>(), NewVideos.wanted(Notify.OFF, b, all)); assertEquals(setOf(ivy), NewVideos.wanted(Notify.PICKED, b, all)); assertEquals(setOf(ivy), NewVideos.wanted(Notify.ALL, b, all)); assertEquals(setOf(ivy, salt), NewVideos.wanted(Notify.ALL, Bells(), all))
    }

    /** The whole way: a bell plans the check, which tells about a new video once. */
    @Test fun tellsAboutANewVideo() {
        val c = app.container; val now = System.currentTimeMillis(); val feeds = CopyOnWriteArrayList<String>(); var more = false
        fun one(id: String, ch: String, ago: Int) = """{"video":"$id","channel":"$ch","title":"Building a boat $id","published":${now - ago * hour}}"""
        c.core = { Core(CoreInfo(1, 2, "", "", ""), BiFunction { call, a -> if (call != "feed") """{"error":{"kind":"offline","message":"x"}}""" else { feeds += a; """{"ok":{"items":[${if (more) one("new", ivy, 1) + "," else ""}${one("old", ivy, 9)}]}}""" } }) }
        c.prefs.change { copy(titles = false, pictures = false) }
        val jobs = app.getSystemService(JobScheduler::class.java); val said = shadowOf(app.getSystemService(NotificationManager::class.java))
        fun check() { val j = c.scope.async { c.newVideos.check() }; waitFor { j.isCompleted }; j.getCompletionExceptionOrNull()?.let { throw it } }
        c.subscriptions.add(listOf(Channel(ivy, "Ivy Lane"), Channel(salt, "Saltwind"))); waitFor { c.subscriptions.all.value.size == 2 }
        check(); assertTrue("Nobody asked for it", feeds.isEmpty()); assertNull(jobs.getPendingJob(72))

        c.newVideos.ring(ivy, true); assertEquals(Notify.PICKED, c.prefs.choices.value.notify); waitFor { jobs.getPendingJob(72) != null }
        check(); assertEquals("The first look tells nothing", 0, said.size()); assertTrue("Only hers is asked for: $feeds", feeds.isNotEmpty() && feeds.none { salt in it })
        more = true; check(); assertEquals(1, said.size())
        val n = said.allNotifications.single(); assertEquals("Ivy Lane", n.extras.getString(Notification.EXTRA_TITLE)); assertEquals("Building a boat new", n.extras.getString(Notification.EXTRA_TEXT))
        assertEquals("https://www.youtube.com/watch?v=new", shadowOf(n.contentIntent).savedIntent.dataString)
        app.getSystemService(NotificationManager::class.java).cancelAll(); check(); assertEquals("Told once", 0, said.size())

        c.newVideos.ring(ivy, false); waitFor { jobs.getPendingJob(72) == null }
    }

    @Test fun aSizeForMobileData() {
        val c = app.container; c.prefs.change { copy(quality = 1440, mobile = 480) }; val m = shadowOf(app.getSystemService(android.net.ConnectivityManager::class.java))
        fun on(type: Int) = m.setActiveNetworkInfo(org.robolectric.shadows.ShadowNetworkInfo.newInstance(android.net.NetworkInfo.DetailedState.CONNECTED, type, 0, true, android.net.NetworkInfo.State.CONNECTED))
        on(android.net.ConnectivityManager.TYPE_MOBILE); assertEquals(480, c.largest()); on(android.net.ConnectivityManager.TYPE_WIFI); assertEquals(1440, c.largest())
    }

    /** With MB_LIVE=1: the services still answer the way they did. */
    @Test fun askTheRealOnes() = runBlocking {
        assumeTrue(System.getenv("MB_LIVE") != null); val c = Community(OkHttpClient(), java.nio.file.Files.createTempDirectory("tube").toFile(), CoroutineScope(Dispatchers.Default))
        val b = c.find("aqz-KE-bpKQ"); println("LIVE $b ${c.dislikes("aqz-KE-bpKQ")}"); assertNotNull(b.title); assertTrue(c.dislikes("aqz-KE-bpKQ")!! > 100); assertFalse(b.title!!.isBlank())
    }
}
