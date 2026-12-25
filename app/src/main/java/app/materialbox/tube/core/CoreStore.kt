package app.materialbox.tube.core

import java.io.File
import java.io.IOException
import java.util.zip.ZipFile

/** What has to outlast a restart. Writes have to be on disk when they return: the next thing may be a crash. */
interface CoreMemory {
    /** The core that was being opened, or 0. Still set at the next start means that opening it ended the app. */
    var opening: Int
    /** How many starts in a row ended while opening a core. */
    var crashes: Int
    /** Cores that didn't work, or that were withdrawn. They're never opened or downloaded again. */
    var bad: Set<Int>
    /** The newest core that has given a video to play. */
    var proven: Int
    /** How many times in a row the core itself failed. */
    var failures: Int
}

/**
 * The cores on this phone: the one that came with the app, and downloaded ones. Pure bookkeeping, so all of it can be
 * tested; opening a file and checking its signature are given.
 */
class CoreStore(
    private val folder: File,
    private val memory: CoreMemory,
    private val builtIn: CoreInfo,
    private val copyBuiltIn: (File) -> Unit,
    /** Throws unless the file was signed with the app's own key. */
    private val checkSignature: (File) -> Unit,
) {
    init { folder.mkdirs() }
    private fun file(number: Int) = File(folder, "$number.apk")
    private fun installed() = folder.listFiles().orEmpty().mapNotNull { it.name.removeSuffix(".apk").takeIf { _ -> it.name.endsWith(".apk") }?.toIntOrNull() }

    fun fits(info: CoreInfo) = info.contract == builtIn.contract && info.engine == builtIn.engine
    /** Worth downloading: newer than what's here, and nothing is known against it. */
    fun wants(info: CoreInfo) = fits(info) && info.number > (installed() + builtIn.number).max() && info.number !in memory.bad

    /** Takes a downloaded file in, to be used from the next start. */
    fun add(from: File): CoreInfo {
        checkSignature(from)
        val info = infoOf(from)
        if (!wants(info)) throw IOException("This core isn't newer, or isn't made for this version of the app")
        val to = file(info.number)
        // Android only runs downloaded code that can't be changed any more.
        if (!from.renameTo(to)) { from.copyTo(to, overwrite = true); from.delete() }
        to.setReadOnly()
        return info
    }

    /** Opens the newest core that works. One that fails is never tried again; the built-in one always is. */
    fun <T : Any> open(opener: (File, CoreInfo) -> T): T {
        val crashed = memory.opening
        // Once can be the phone running out of battery. Twice is the core.
        if (crashed != 0) { memory.crashes += 1; if (memory.crashes >= 2) { markBad(crashed); memory.crashes = 0 } }
        prepareBuiltIn()
        var last: Throwable? = null
        for (number in (installed().filter { it > builtIn.number && it !in memory.bad } + builtIn.number).distinct().sortedDescending()) {
            memory.opening = number
            try {
                val info = if (number == builtIn.number) builtIn else infoOf(file(number)).also { if (!fits(it)) throw IOException("Made for another version of the app") }
                return opener(file(number), info).also { memory.opening = 0; memory.crashes = 0; tidy(number) }
            } catch (e: Throwable) {
                memory.opening = 0; last = e
                if (number != builtIn.number) markBad(number)
            }
        }
        throw IOException("No core could be opened", last)
    }

    private fun prepareBuiltIn() {
        val to = file(builtIn.number)
        if (to.exists()) return
        val part = File(folder, "built-in.part")
        copyBuiltIn(part)
        part.setReadOnly()
        if (!part.renameTo(to)) throw IOException("The app's own core couldn't be unpacked")
    }

    /** Keeps the one in use, the one before it, the last one that's known to work and the built-in one. */
    private fun tidy(using: Int) {
        val all = installed(); val keep = setOfNotNull(using, builtIn.number, memory.proven, all.filter { it < using && it !in memory.bad }.maxOrNull())
        all.filter { it < using && it !in keep || it in memory.bad }.forEach { file(it).delete() }
    }

    fun markBad(number: Int) { if (number != builtIn.number) memory.bad = memory.bad + number; memory.failures = 0 }

    /** Learns from an answer. True when [number] has turned out not to work, and the one before it should be used from the next start. */
    fun learn(number: Int, call: String, trouble: String?): Boolean {
        if (trouble == null) { memory.failures = 0; if (call == "video" && number > memory.proven) memory.proven = number; return false }
        if (trouble != "broken" || number == builtIn.number || number in memory.bad) return false
        memory.failures += 1
        // One that has worked before gets more patience: then it's more likely YouTube that has changed something.
        if (memory.failures < if (number == memory.proven) 12 else 3) return false
        markBad(number); return true
    }

    companion object {
        fun infoOf(file: File): CoreInfo = ZipFile(file).use { zip ->
            val entry = zip.getEntry("assets/core.json") ?: throw IOException("This file isn't a core")
            Core.json.decodeFromString(CoreInfo.serializer(), zip.getInputStream(entry).use { it.readBytes().decodeToString() })
        }
    }
}
