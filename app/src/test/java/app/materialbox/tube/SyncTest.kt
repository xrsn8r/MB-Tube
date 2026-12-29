package app.materialbox.tube

import app.materialbox.common.SyncException
import app.materialbox.common.SyncKey
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import app.materialbox.tube.data.*
import app.materialbox.tube.sync.*
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class SyncTest {
    /** With MB_SYNC_SERVER set to the start script of a built MaterialBox server, each test runs against a fresh one instead. */
    private val serverData = Files.createTempDirectory("server").toString()
    private val real: Process? = System.getenv("MB_SYNC_SERVER")?.let { script ->
        ProcessBuilder(script).redirectErrorStream(true).redirectOutput(File.createTempFile("server", ".log")).apply { environment() += mapOf("MB_PORT" to "18766", "MB_DATA" to serverData) }.start()
    }
    private fun ownersCode() = if (real == null) FakeSync.CODE else ProcessBuilder(System.getenv("MB_SYNC_SERVER"), "code").redirectError(File.createTempFile("code", ".log")).apply { environment() += mapOf("MB_DATA" to serverData) }.start().inputStream.bufferedReader().readText().trim()
    private val fake = FakeSync(); private val http = OkHttpClient()
    private val url = if (real != null) "http://127.0.0.1:18766" else fake.url
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Before fun ready() { if (real != null) for (i in 1..200) { if (runCatching { http.newCall(Request.Builder().url("$url/api/health").build()).execute().use { it.isSuccessful } }.getOrDefault(false)) break; Thread.sleep(100) } }
    @After fun close() { scope.cancel(); fake.close(); real?.destroy(); real?.waitFor() }

    private fun video(id: String, at: Long) = Item(id, title = "Video $id", about = "Saltwind", seen = at)

    private inner class Phone(val dir: File = Files.createTempDirectory("sync").toFile()) {
        private val context = object : ContextWrapper(ApplicationProvider.getApplicationContext<Application>()) { override fun getSharedPreferences(name: String, mode: Int) = super.getSharedPreferences(dir.name + name, Context.MODE_PRIVATE) }
        val prefs = Prefs(context)
        val history = Kept(File(dir, "history.json"), ListSerializer(Item.serializer()), emptyList(), scope)
        val speeds = Kept(File(dir, "speeds.json"), MapSerializer(String.serializer(), Float.serializer()), emptyMap(), scope)
        val bells = Kept(File(dir, "bells.json"), Bells.serializer(), Bells(), scope)
        val channels = Subscriptions(dir, YouTube { error("offline") }, scope)
        val sync = TubeSync(http, File(dir, "sync.json"), scope, "Phone", listOf(SyncedHistory(history), SyncedPlaces(prefs), SyncedChannels(channels), SyncedPerChannel(speeds, bells), SyncedSettings(prefs)))
        suspend fun start() = apply { sync.start(emptyFlow<Unit>(), history.unreadable || speeds.unreadable || bells.unreadable || channels.unreadable) }
        fun watched() = history.state.value.map { it.video }
        fun same(b: Phone) {
            assertEquals(history.state.value, b.history.state.value); assertEquals(prefs.watched.value, b.prefs.watched.value); assertEquals(channels.own.value, b.channels.own.value)
            assertEquals(speeds.state.value, b.speeds.state.value); assertEquals(bells.state.value, b.bells.state.value); assertEquals(prefs.shared(), b.prefs.shared())
        }
    }

    private suspend fun Phone.signIn(by: Phone? = null) {
        val code = sync.startCode(url); val done = scope.async { sync.awaitCode(code) }
        if (by != null) assertTrue(by.sync.approve(code.code, by.sync.waiting(code.code))) else {
            fun post(path: String, body: String, token: String = "") = http.newCall(Request.Builder().url(url + path).header("Authorization", "Bearer $token").method("POST", body.toRequestBody("application/json".toMediaType())).build()).execute().use { it.body.string() }
            val token = Regex("\"token\":\"([^\"]+)").find(post("/api/recovery", """{"code":"${ownersCode()}"}"""))!!.groupValues[1]
            post("/api/pair/approve", """{"code":"${code.code}"}""", token)
        }
        done.await(); assertTrue(sync.state.value.signedIn)
    }

    @Test fun twoDevicesStayTheSame() = runBlocking {
        val a = Phone().start(); val b = Phone().start()
        a.history.change { listOf(video("v2", 200), video("v1", 100)) }; a.prefs.reached("v2", 60_000, 600_000, now = 200)
        a.channels.add(listOf(Channel("UCa", "Saltwind", "https://x.test/1"))); a.speeds.change { mapOf("UCa" to 1.5f) }; a.bells.change { Bells(setOf("UCa"), setOf("UCb")) }
        a.prefs.change { copy(skipping = Skipping.BUTTON, black = true, subtitles = "English", quality = 2160) }
        a.signIn(); a.sync.sync(); assertNull(a.sync.state.value.error)

        b.history.change { listOf(video("v3", 150)) }; b.prefs.change { copy(quality = 720) }
        b.signIn(by = a); b.sync.sync(); a.sync.sync()
        assertEquals(a.sync.state.value.key, b.sync.state.value.key); a.same(b)
        assertEquals("By when they were watched", listOf("v2", "v3", "v1"), b.watched())
        assertEquals(60_000L, b.prefs.watched.value["v2"]!!.atMs); assertEquals(Skipping.BUTTON, b.prefs.choices.value.skipping); assertEquals("English", b.prefs.choices.value.subtitles)
        assertEquals("What's about this device stays", 720, b.prefs.choices.value.quality)

        // Carried on elsewhere, then watched to the end; followed no more; subtitles off again.
        b.prefs.reached("v2", 300_000, 600_000, now = 300); b.sync.sync(); a.sync.sync(); assertEquals(300_000L, a.prefs.watched.value["v2"]!!.atMs)
        a.prefs.reached("v2", 599_000, 600_000); a.channels.toggle(a.channels.own.value.single()); a.speeds.change { emptyMap() }; a.bells.change { Bells(off = setOf("UCa")) }; a.prefs.change { copy(subtitles = null) }
        a.sync.sync(); b.sync.sync(); a.same(b)
        assertTrue(b.prefs.watched.value.isEmpty()); assertTrue(b.channels.own.value.isEmpty()); assertNull(b.prefs.choices.value.subtitles); assertEquals(Bells(off = setOf("UCa")), b.bells.state.value)
        b.history.change { emptyList() }; b.sync.sync(); a.sync.sync(); assertTrue(a.watched().isEmpty())
        for (word in listOf("Saltwind", "Video v1", "UCa", a.sync.state.value.key!!)) assertFalse(word, word in fake.seenText)
    }

    /** Both keep the newest 300, and settle on the same ones. */
    @Test fun aLongHistorySettles() = runBlocking {
        val a = Phone().start(); val b = Phone().start()
        a.history.change { (1..290).map { video("a$it", it * 2L) }.newestFirst() }; b.history.change { (1..290).map { video("b$it", it * 2L + 1) }.newestFirst() }
        a.signIn(); a.sync.sync(); b.signIn(by = a); repeat(2) { b.sync.sync(); a.sync.sync() }
        assertEquals(300, a.watched().size); a.same(b)
        fake.seenText.setLength(0); a.sync.sync(); b.sync.sync(); if (real == null) assertFalse("Nothing more to send", "\"kind\"" in fake.seenText)
    }

    @Test fun aDamagedFileRemovesNothing() = runBlocking {
        val a = Phone().start(); a.history.change { listOf(video("v1", 100)) }; a.signIn(); a.sync.sync()
        val file = File(a.dir, "history.json"); val end = System.currentTimeMillis() + 5_000; while (!file.exists() && System.currentTimeMillis() < end) Thread.sleep(10)
        file.writeText("[{oops"); val hurt = Phone(a.dir).start(); assertTrue(hurt.watched().isEmpty())
        hurt.sync.sync(); assertEquals("Fetched again", listOf("v1"), hurt.watched())
    }

    @Test fun withoutTheKeyItAsksForIt() = runBlocking {
        val a = Phone().start(); a.history.change { listOf(video("v1", 100)) }; a.signIn(); a.sync.sync()
        val b = Phone().start(); b.signIn(); b.sync.sync(); assertTrue(b.sync.state.value.locked)
        assertTrue(runCatching { b.sync.unlock(SyncKey.new().toString()) }.exceptionOrNull() is SyncException)
        b.sync.unlock(a.sync.state.value.key!!); assertEquals(listOf("v1"), b.watched())
        b.sync.signOut(); assertFalse(b.sync.state.value.signedIn); assertEquals("Everything stays", listOf("v1"), b.watched())
    }

    @Test fun previewsAreFoundOnTheirSheet() {
        val p = Previews(2_000, 160, 90, 5, 5, listOf("one", "two"))
        p.at(0)!!.run { assertEquals("one", sheet); assertEquals(0, column); assertEquals(0, row) }
        p.at(13_500)!!.run { assertEquals("one", sheet); assertEquals(1, column); assertEquals(1, row) }
        p.at(50_000)!!.run { assertEquals("two", sheet); assertEquals(0, column) }
        assertNull(p.at(100_000)); assertNull(p.copy(eachMs = 0).at(0))
    }
}
