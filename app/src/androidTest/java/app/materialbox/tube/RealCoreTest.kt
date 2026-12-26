package app.materialbox.tube

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.materialbox.tube.core.CoreInfo
import app.materialbox.tube.core.CoreStore
import app.materialbox.tube.core.CoreTrouble
import app.materialbox.tube.data.trouble
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNoException
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/** The real core inside the real app, on Android. A new core is only published when this passes. */
@RunWith(AndroidJUnit4::class)
class RealCoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container = (context.applicationContext as TubeApp).container
    private fun copy(name: String) = File(context.cacheDir, name).apply { delete(); outputStream().use { o -> context.assets.open("core.apk").use { it.copyTo(o) } } }

    @Test fun opensAndSearches() = runBlocking { withTimeout(90_000) {
        // Opening already ran the core's own check: its code, its files and the JavaScript engine.
        val core = container.cores.core(); assertTrue(core.info.number > 0)
        val found = container.youtube.search("big buck bunny").flatMap { it.items }
        assertTrue("found ${found.size}", found.count { it.video != null } > 5)
        assertTrue(container.youtube.about("aqz-KE-bpKQ").title!!.contains("Big Buck Bunny"))
    } }

    /** What Home, Subscriptions and channel pages are made of. */
    @Test fun givesPagesWithoutAnAccount() = runBlocking { withTimeout(90_000) {
        val id = "UCYO_jab_esuFRV4b17AJtAw"
        assertTrue("news", container.youtube.topic("news").flatMap { it.items }.any { it.video != null })
        assertTrue("channel", container.youtube.channel(id).flatMap { it.items }.count { it.video != null } > 5)
        assertTrue("feed", container.youtube.feed(listOf(id)).items.any { it.video != null && it.channel == id && it.published != null })
        assertTrue("card", container.youtube.card(id, "3Blue1Brown")?.image != null)
    } }

    /** YouTube often refuses to play videos for computers in data centres, which says nothing about the core. */
    @Test fun findsWhereToPlayAVideo() = runBlocking { withTimeout(150_000) {
        try {
            val v = container.youtube.video("aqz-KE-bpKQ")
            val sizes = Regex("height=\"(\\d+)\"").findAll(v.play.manifest.orEmpty()).map { it.groupValues[1].toInt() }.distinct().toList()
            Log.i("RealCoreTest", "plays as ${v.play.kind} up to ${sizes.maxOrNull()}, ${v.durationMs} ms")
            // It's a 4K video. Only the small file means that no client gave more.
            if (v.play.kind == "manifest") assertTrue("sizes $sizes", sizes.max() >= 720)
            assertTrue(v.play.url != null || v.play.manifest!!.contains("<MPD"))
        } catch (e: CoreTrouble) {
            Log.i("RealCoreTest", "no video: ${e.kind} ${e.message}")
            if (e.kind in setOf("unplayable", "sabr")) assumeNoException(e) else throw AssertionError("${e.kind}: ${e.message} / ${trouble(e)}", e)
        }
    } }

    /** Two cores in one go, as when the first doesn't work: each has to get the JavaScript engine. */
    @Test fun aSecondCoreOpensNextToTheFirst() = runBlocking {
        val first = container.cores.core()
        val file = copy("second.apk").apply { setReadOnly() }
        val second = container.cores.load(file, CoreStore.infoOf(file))
        assertEquals("true", second.callNow("check").let { (it as kotlinx.serialization.json.JsonObject)["engine"].toString() }); first.callNow("check"); Unit
    }

    @Test fun aChangedOrForeignCoreIsRefused() = runBlocking {
        container.cores.core()
        val changed = copy("changed.apk")
        RandomAccessFile(changed, "rw").use { it.seek(it.length() / 3); val b = it.read(); it.seek(it.length() / 3); it.write(b xor 0xFF) }
        val e = assertThrows(IOException::class.java) { container.cores.store.add(changed) }; assertTrue(e.message!!, "signed" in e.message!!)
        // Android's own framework is properly signed, but not by us.
        val foreign = File(context.cacheDir, "foreign.apk").apply { delete() }; File("/system/framework/framework-res.apk").copyTo(foreign)
        assertTrue("signed" in assertThrows(IOException::class.java) { container.cores.store.add(foreign) }.message!!)
        // Ours and untouched, but not newer: past the signature, stopped after it.
        assertTrue("newer" in assertThrows(IOException::class.java) { container.cores.store.add(copy("same.apk")) }.message!!)
    }
}
