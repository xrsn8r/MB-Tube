package app.materialbox.tube.player

import android.app.Application
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.okhttp.OkHttpDataSource
import app.materialbox.tube.FakeSabr
import app.materialbox.tube.data.Video
import java.io.IOException
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class SabrTest {
    private val fake = FakeSabr()
    private val sabr = Sabr(OkHttpDataSource.Factory(fake.http), fake.info)

    private fun read(from: Sabr, url: String, at: Long, n: Long): ByteArray {
        val s = from.createDataSource(); assertEquals(n, s.open(DataSpec(url.toUri(), at, n)))
        val b = ByteArray(n.toInt()); var have = 0
        while (have < b.size) { val x = s.read(b, have, minOf(b.size - have, 9_000)); if (x < 0) break; have += x }
        assertEquals(C.RESULT_END_OF_INPUT, s.read(ByteArray(1), 0, 1)); s.close(); assertEquals(n, have.toLong()); return b
    }
    private fun ByteArray.part(at: Long, n: Long) = copyOfRange(at.toInt(), (at + n).toInt())

    @Test fun givesTheSameBytesAsTheFile() {
        // The picture and the sound at once, part after part, as the player does.
        val pool = Executors.newFixedThreadPool(2)
        (0..1).map { n -> pool.submit(Callable {
            val all = fake.files[n]; val head = fake.info.formats[n].head; val x = Sabr.indexOf(all.copyOf(head.toInt()), "video/mp4")
            assertArrayEquals(all.part(0, head), read(sabr, fake.url(n), 0, head))
            for (i in 0 until x.length) assertArrayEquals("part $i", all.part(x.offsets[i], x.sizes[i].toLong()), read(sabr, fake.url(n), x.offsets[i], x.sizes[i].toLong()))
        }) }.forEach { it.get() }
        pool.shutdown(); val parts = fake.asked.size; assertTrue("Every other part comes along with the one before: $parts", parts in 10..22)
        // And anywhere, also over the end of a part.
        val r = Random(3); repeat(25) { val at = r.nextLong(fake.files[0].size - 200_000L); assertArrayEquals("at $at", fake.files[0].part(at, 200_000), read(sabr, fake.url(0), at, 200_000)) }
        // With a picture, YouTube is told that all of the sound is already there.
        val q = fake.asked.first { it.second.bytes(17) != null }.second; assertEquals(140L, fields(fields(q.bytes(3)!!).bytes(1)!!).long(1))
        assertNull(fake.asked.first { fields(it.second.bytes(1)!!).long(40) == 1L }.second.bytes(3))
    }

    @Test fun doesWhatYouTubeAsks() {
        fun context(type: Long, value: String, send: Long) = FakeSabr.part(57, message { number(1, type); text(3, value); number(4, send) })
        fake.first = { n -> if (n == 1) FakeSabr.part(43, message { text(1, "https://other.test/play?y=2") }) + FakeSabr.part(35, message { number(4, 300); text(7, "cookie") }) + context(5, "tell", 1) + context(6, "keep", 0) to true else null }
        val began = System.currentTimeMillis(); val head = fake.info.formats[0].head
        assertArrayEquals(fake.files[0].part(0, head), read(sabr, fake.url(0), 0, head)); assertTrue("Waits first", System.currentTimeMillis() - began >= 290)
        val (to, q) = fake.asked[1]; assertEquals("https://other.test/play?y=2&rn=1", to)
        val c = fields(q.bytes(19)!!); assertEquals("cookie", c.bytes(3)!!.decodeToString()); assertEquals("tell", fields(c.bytes(5)!!).bytes(2)!!.decodeToString()); assertEquals(6L, c.long(6)); assertEquals(101L, fields(c.bytes(1)!!).long(16))
    }

    @Test fun saysWhenItIsRefused() {
        fake.first = { FakeSabr.part(44, message { text(1, "sabr.malformed") }) to true }
        val e = runCatching { read(sabr, fake.url(0), 0, 100) }.exceptionOrNull(); assertTrue("$e", e is IOException && e.message!!.contains("sabr.malformed"))
        fake.first = { ByteArray(0) to true }; assertTrue(runCatching { read(sabr, fake.url(1), 0, 100) }.exceptionOrNull() is IOException)
        // The next try starts afresh.
        fake.first = { null }; assertArrayEquals(fake.files[0].part(0, 100), read(sabr, fake.url(0), 0, 100))
        assertTrue(runCatching { read(sabr, "https://sabr.invalid/?itag=9&clen=1", 0, 1) }.exceptionOrNull() is IOException)
    }

    /** With MB_SABR, the way to a real video and some of its bytes got by ordinary links. */
    @Test fun realOnes() {
        val file = System.getenv("MB_SABR") ?: return
        val j = org.json.JSONObject(java.io.File(file).readText())
        val info = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString(Video.Sabr.serializer(), j.getString("sabr"))
        val real = Sabr(OkHttpDataSource.Factory(okhttp3.OkHttpClient()), info); val checks = j.getJSONArray("checks")
        for (i in 0 until checks.length()) { val c = checks.getJSONObject(i); val want = android.util.Base64.decode(c.getString("bytes"), 0); val t = System.currentTimeMillis()
            assertArrayEquals("check $i", want, read(real, c.getString("url"), c.getLong("at"), want.size.toLong())); println("SABR ${c.getString("what")} ${want.size} same in ${System.currentTimeMillis() - t} ms") }
    }
}
