package app.materialbox.tube.core

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.system.Os
import app.materialbox.tube.BuildConfig
import com.android.apksig.ApkVerifier
import dalvik.system.DexClassLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import java.util.function.BiFunction
import java.util.zip.ZipInputStream

data class CoresState(
    val using: CoreInfo? = null,
    /** Downloaded, or gone back to: used from the next start. */
    val next: String? = null,
    val checking: Boolean = false,
    val progress: Float? = null,
    val checkedAt: Long = 0,
    val message: String? = null,
)

/** Opens the core when the app starts, and looks for newer ones on GitHub. */
class Cores(private val context: Context, private val http: OkHttpClient, private val scope: CoroutineScope) {
    private val prefs = context.getSharedPreferences("cores", Context.MODE_PRIVATE)
    private val memory = object : CoreMemory {
        @SuppressLint("ApplySharedPref") private fun put(name: String, value: Int) { prefs.edit().putInt(name, value).commit() }
        override var opening get() = prefs.getInt("opening", 0); set(v) = put("opening", v)
        override var crashes get() = prefs.getInt("crashes", 0); set(v) = put("crashes", v)
        override var proven get() = prefs.getInt("proven", 0); set(v) = put("proven", v)
        override var failures get() = prefs.getInt("failures", 0); set(v) = put("failures", v)
        override var bad: Set<Int> get() = prefs.getStringSet("bad", null).orEmpty().mapNotNull { it.toIntOrNull() }.toSet()
            @SuppressLint("ApplySharedPref") set(v) { prefs.edit().putStringSet("bad", v.map(Int::toString).toSet()).commit() }
    }
    private val builtIn: CoreInfo by lazy { builtInInfo() }
    internal val store by lazy { CoreStore(File(context.filesDir, "cores"), memory, builtIn, { to -> context.assets.open(ASSET).use { i -> to.outputStream().use(i::copyTo) } }, ::checkSignature) }
    private val _state = MutableStateFlow(CoresState(checkedAt = prefs.getLong("checked", 0)))
    val state: StateFlow<CoresState> = _state
    private val opened = CompletableDeferred<Core>()
    private val updating = Mutex()
    private val started = AtomicBoolean()

    /** Off the main thread: it takes a moment, and nothing on screen needs it yet. */
    fun start() { if (started.compareAndSet(false, true)) scope.launch(Dispatchers.IO) {
        runCatching { store.open(::load) }.fold({ core ->
            core.onAnswer = { call, trouble -> if (store.learn(core.info.number, call, trouble)) _state.value = _state.value.copy(next = "the last version that worked") }
            _state.value = _state.value.copy(using = core.info); opened.complete(core)
        }, { opened.completeExceptionally(CoreTrouble("broken", "The YouTube core couldn't start. Restart the app, or update it.")) })
    } }

    suspend fun core(): Core { start(); return opened.await() }

    /** The core has its own copy of every library it uses, so nothing in the app has to match it. */
    internal fun load(file: File, info: CoreInfo): Core {
        // Android lets each class loader have the engine only through a path of its own.
        val engine = File(context.codeCacheDir, "engine/${info.number}-${System.nanoTime()}").apply { parentFile?.deleteRecursively(); mkdirs() }
        Os.symlink("${context.applicationInfo.nativeLibraryDir}/libj2v8.so", File(engine, "libj2v8.so").path)
        val loader = DexClassLoader(file.path, null, engine.path, Context::class.java.classLoader)
        @Suppress("UNCHECKED_CAST")
        val entry = loader.loadClass("app.materialbox.tube.core.Entry").getConstructor(Context::class.java, String::class.java).newInstance(context, file.path) as BiFunction<String, String, String>
        return Core(info, entry).also { it.callNow("check") }
    }

    private fun builtInInfo(): CoreInfo = ZipInputStream(context.assets.open(ASSET)).use { zip ->
        generateSequence { zip.nextEntry }.first { it.name == "assets/core.json" }
        Core.json.decodeFromString(CoreInfo.serializer(), zip.readBytes().decodeToString())
    }

    private fun checkSignature(file: File) {
        val answer = ApkVerifier.Builder(file).setMinCheckedPlatformVersion(31).build().verify()
        val mine = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners.orEmpty().map { it.toByteArray().toList() }
        if (!answer.isVerified || mine.isEmpty() || answer.signerCertificates.map { it.encoded.toList() }.toSet() != mine.toSet()) throw IOException("The new core isn't signed by MB Tube")
    }

    /** When the app comes to the front, a few times a day. */
    fun appOpened() { if (System.currentTimeMillis() - _state.value.checkedAt > 6 * 3_600_000L) check(manual = false) }

    fun check(manual: Boolean = true) { scope.launch {
        if (!updating.tryLock()) return@launch
        _state.value = _state.value.copy(checking = true, message = null)
        val now = System.currentTimeMillis()
        try {
            val found = withContext(Dispatchers.IO) { update() }
            prefs.edit().putLong("checked", now).apply()
            _state.value = _state.value.copy(checkedAt = now, next = found ?: _state.value.next, message = if (found == null && manual) "You have the newest core" else null)
        } catch (e: IOException) {
            if (manual) _state.value = _state.value.copy(message = e.message?.takeIf { it.startsWith("The new core") } ?: "Couldn't check for a new core. Try again later.")
        } finally { _state.value = _state.value.copy(checking = false, progress = null); updating.unlock() }
    } }

    private fun update(): String? {
        // Nothing has been published yet.
        val list = http.newCall(Request.Builder().url("$PLACE/cores.json").build()).execute().use { if (it.code == 404) return null; if (!it.isSuccessful) throw IOException("GitHub answered ${it.code}"); Core.json.decodeFromString(CoreList.serializer(), it.body.string()) }
        val using = _state.value.using?.number
        (list.withdrawn.toSet() - memory.bad).forEach(store::markBad)
        val back = if (using != null && using in list.withdrawn) "an earlier version" else null
        val best = list.cores.filter { store.wants(it.info) }.maxByOrNull { it.info.number } ?: return back
        val part = File(context.cacheDir, "core.part")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            http.newCall(Request.Builder().url("$PLACE/${best.file}").build()).execute().use { answer ->
                if (!answer.isSuccessful) throw IOException("GitHub answered ${answer.code}")
                part.outputStream().use { out ->
                    val input = answer.body.byteStream(); val buffer = ByteArray(64 * 1024); var read = 0L
                    while (true) { val n = input.read(buffer); if (n < 0) break; out.write(buffer, 0, n); digest.update(buffer, 0, n); read += n; _state.value = _state.value.copy(progress = (read.toFloat() / best.size.coerceAtLeast(1)).coerceIn(0f, 1f)) }
                }
            }
            if (digest.digest().joinToString("") { "%02x".format(it) } != best.sha256) throw IOException("The new core didn't download correctly")
            return "SmartTube from ${store.add(part).date}"
        } finally { part.delete() }
    }

    /** For when a video doesn't play and the core before this one did better. */
    fun goBack() { val n = _state.value.using?.number ?: return; if (n == builtIn.number) return; store.markBad(n); _state.value = _state.value.copy(next = "an earlier version") }
    val canGoBack get() = _state.value.using?.let { it.number != builtIn.number } == true

    companion object {
        /** Goes back to the core that came with the app, until there's one newer than those here. Before any is opened. */
        @SuppressLint("ApplySharedPref") internal fun onlyBuiltIn(context: Context) {
            val here = File(context.filesDir, "cores").list().orEmpty().mapNotNull { it.removeSuffix(".apk").toIntOrNull() }.map(Int::toString)
            val prefs = context.getSharedPreferences("cores", Context.MODE_PRIVATE)
            prefs.edit().putStringSet("bad", prefs.getStringSet("bad", null).orEmpty() + here).putInt("opening", 0).putInt("crashes", 0).commit()
        }
        private const val ASSET = "core.apk"
        /** One release that always holds the newest cores. */
        private const val PLACE = "https://github.com/${BuildConfig.REPO}/releases/download/cores"
    }
}

/** cores.json on GitHub: what there is to download, and what turned out to be bad. */
@Serializable
data class CoreList(val cores: List<Offer> = emptyList(), val withdrawn: List<Int> = emptyList()) {
    @Serializable data class Offer(val info: CoreInfo, val file: String, val size: Long, val sha256: String)
}
