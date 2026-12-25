package app.materialbox.tube

import app.materialbox.tube.core.CoreInfo
import app.materialbox.tube.core.CoreMemory
import app.materialbox.tube.core.CoreStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class CoreStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private class Memory(override var opening: Int = 0, override var crashes: Int = 0, override var bad: Set<Int> = emptySet(), override var proven: Int = 0, override var failures: Int = 0) : CoreMemory
    private val memory = Memory()
    private val folder by lazy { File(tmp.root, "cores") }
    private val builtIn = CoreInfo(100, 1, "aaa", "2026-12-01", "v8")
    private val signedWrong = mutableSetOf<String>()
    /** As after a restart: only the files and the memory are left. */
    private fun store(own: CoreInfo = builtIn) = CoreStore(folder, memory, own, { pack(it, own) }, { if (it.name in signedWrong) throw IOException("not ours") })
    private fun pack(file: File, i: CoreInfo) = ZipOutputStream(file.outputStream()).use { it.putNextEntry(ZipEntry("assets/core.json")); it.write("""{"number":${i.number},"contract":${i.contract},"smartTube":"${i.smartTube}","date":"${i.date}","engine":"${i.engine}"}""".toByteArray()) }
    private fun download(number: Int, contract: Int = 1, engine: String = "v8", name: String = "new-$number") = File(tmp.root, name).also { pack(it, CoreInfo(number, contract, "bbb", "2026-12-20", engine)) }
    private fun CoreStore.number(broken: Set<Int> = emptySet()) = open { _, i -> if (i.number in broken) throw LinkageError("broken") else i.number }
    private fun files() = folder.list()!!.sorted()

    @Test fun startsWithItsOwnCore() { assertEquals(100, store().number()); assertEquals(listOf("100.apk"), files()); assertFalse(File(folder, "100.apk").canWrite() && System.getProperty("user.name") != "root") }

    @Test fun aNewCoreIsUsedFromTheNextStart() {
        store().apply { number(); add(download(110)) }
        assertEquals(110, store().number())
        assertEquals(listOf("100.apk", "110.apk"), files())
    }

    @Test fun onlyNewerFittingAndSignedCoresGetIn() {
        val s = store().apply { number(); add(download(110)) }
        for (n in listOf(110, 105, 100)) assertThrows(IOException::class.java) { s.add(download(n)) }
        assertThrows(IOException::class.java) { s.add(download(120, contract = 2)) }
        assertThrows(IOException::class.java) { s.add(download(120, engine = "v9")) }
        signedWrong += "forged"; assertThrows(IOException::class.java) { s.add(download(130, name = "forged")) }
        assertThrows(IOException::class.java) { s.add(File(tmp.root, "x").apply { ZipOutputStream(outputStream()).use { it.putNextEntry(ZipEntry("a")) } }) }
        assertEquals(110, store().number())
    }

    @Test fun aCoreThatFailsIsLeftForTheOneBefore() {
        store().apply { number(); add(download(110)); add(download(120)) }
        assertEquals(110, store().number(broken = setOf(120)))
        assertEquals("Not tried again", 110, store().number())
        assertFalse(store().wants(CoreInfo(120, 1, "", "", "v8"))); assertTrue(store().wants(CoreInfo(121, 1, "", "", "v8")))
    }

    @Test fun aCoreThatEndsTheAppIsLeftAfterTheSecondTime() {
        store().apply { number(); add(download(110)) }
        memory.opening = 110; assertEquals("Once can be bad luck", 110, store().number())
        memory.opening = 110; memory.crashes = 0; store().run { memory.opening = 110; memory.crashes = 1 }
        assertEquals(100, store().number()); assertEquals(setOf(110), memory.bad)
    }

    @Test fun failingAnswersCountOnlyWhenItsTheCore() {
        val s = store().apply { number(); add(download(110)) }
        repeat(20) { assertFalse(s.learn(110, "video", "offline")); assertFalse(s.learn(110, "video", "unplayable")) }
        assertFalse(s.learn(110, "search", "broken")); assertFalse(s.learn(110, "search", "broken")); s.learn(110, "search", null)
        assertFalse(s.learn(110, "video", "broken")); assertFalse(s.learn(110, "video", "broken")); assertTrue(s.learn(110, "video", "broken"))
        assertEquals(100, store().number())
    }

    @Test fun oneThatHasWorkedGetsMorePatience() {
        val s = store().apply { number(); add(download(110)) }
        s.learn(110, "video", null); assertEquals(110, memory.proven)
        repeat(11) { assertFalse(s.learn(110, "video", "broken")) }; assertTrue(s.learn(110, "video", "broken"))
    }

    @Test fun theBuiltInCoreIsNeverGivenUp() {
        val s = store().apply { number() }
        repeat(30) { assertFalse(s.learn(100, "video", "broken")) }
        memory.opening = 100; memory.crashes = 5; assertEquals(100, store().number())
        assertThrows(IOException::class.java) { store().number(broken = setOf(100)) }; assertEquals(100, store().number())
    }

    @Test fun oldCoresAreCleanedUp() {
        for (n in listOf(110, 120, 130)) { store().number(); store().add(download(n)); assertEquals(n, store().number()) }
        assertEquals(listOf("100.apk", "120.apk", "130.apk"), files())
    }

    @Test fun aNewAppBringsItsOwnCore() {
        store().apply { number(); add(download(110)) }; store().number()
        val newer = builtIn.copy(number = 200, contract = 2)
        assertEquals(200, store(newer).number())
        assertEquals("Older ones for the old app don't count", 200, store(newer).number())
        // An app update that comes with an older core than the one already here keeps the newer one.
        store(newer).add(download(210, contract = 2)); assertEquals(210, store(newer.copy(number = 205)).number())
    }
}
