package app.materialbox.tube.core

import com.liskovsoft.youtubeapi.app.AppService
import com.liskovsoft.sharedutils.prefs.GlobalPreferences
import com.liskovsoft.sharedutils.helpers.Helpers
import com.liskovsoft.mediaserviceinterfaces.ServiceManager
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import com.liskovsoft.googlecommon.service.oauth.YouTubeAccount
import com.liskovsoft.youtubeapi.service.YouTubeSignInService
import io.reactivex.disposables.Disposable
import java.lang.reflect.Proxy
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject

/**
 * Signing in the way a TV does: YouTube gives a code, and someone types it in on youtube.com. No password comes near the
 * app. SmartTube keeps what it gets in the app's own folder.
 */
internal class AccountCalls(private val youtube: ServiceManager) {
    private class Signing { val code = CompletableFuture<String>(); @Volatile var over = false; @Volatile var stop: Disposable? = null }
    @Volatile private var now: Signing? = null
    private val service get() = youtube.signInService

    fun signIn(): JSONObject {
        stop()
        val s = Signing(); now = s
        s.stop = service.signInObserve().subscribe({ s.code.complete(it) }, { s.over = true; s.code.completeExceptionally(it) }, { s.over = true; s.code.completeExceptionally(Trouble("empty", "YouTube didn't give a code")) })
        val code = try { s.code.get(30, TimeUnit.SECONDS) } catch (e: ExecutionException) {
            // SmartTube's own words can have parts of the sign-in in them, so they stay here.
            throw if (e.cause?.let(::kindOf) == "offline") Trouble("offline", "No connection") else Trouble("empty", "YouTube didn't give a code")
        } catch (_: Exception) { stop(); throw Trouble("empty", "YouTube didn't give a code") }
        return JSONObject().put("code", code)
    }

    /** Whether the code is still waited for. When it isn't, there either is an account or it didn't work. */
    fun signing(): JSONObject = JSONObject().put("waiting", now?.over == false).put("accounts", all())

    fun stop() { now?.stop?.dispose(); now = null }

    fun all() = JSONArray(service.accounts.orEmpty().filterNotNull().map { JSONObject().put("name", it.name).put("about", it.email).put("image", it.avatarImageUrl).put("on", it.isSelected) })

    fun use(at: Int) { service.selectAccount(service.accounts?.getOrNull(at) ?: throw Trouble("gone", "That account isn't there any more")); apply() }

    /** Forgets it here and tells Google, so nothing that's left could be used again. */
    fun signOut() {
        val tokens = service.accounts.orEmpty().mapNotNull { (it as? YouTubeAccount)?.refreshToken }.distinct()
        forget()
        for (t in tokens) runCatching { revoke(t) }
    }

    fun forget() { stop(); service.accounts.orEmpty().toList().forEach(service::removeAccount); apply() }

    /** Asks Google a second time, as whoever SmartTube says it is by now, before a sign-in is given up. */
    fun ended(): Boolean {
        Thread.sleep(2_000)
        AppService.instance().invalidateCache(); YouTubeSignInService.instance().invalidateCache()
        return try { apply(); false } catch (e: Exception) { if (refused(e)) true else throw e }
    }

    fun required() { if (service.selectedAccount == null) throw Trouble("signedOut", "Sign in first") }

    /** 0 is nothing, 1 a like and 2 a dislike. */
    fun like(id: String, to: Int, from: Int) {
        val v = only(id)
        youtube.mediaItemService.run { when (to) { 1 -> setLike(v); 2 -> setDislike(v); else -> if (from == 2) removeDislike(v) else removeLike(v) } }
    }

    /** The next request already goes out as the right one. */
    private fun apply() { YouTubeSignInService.instance().checkAuth() }

    private fun revoke(token: String) {
        val c = URL("https://oauth2.googleapis.com/revoke").openConnection() as HttpURLConnection
        try { c.requestMethod = "POST"; c.connectTimeout = 8_000; c.readTimeout = 8_000; c.doOutput = true; c.outputStream.use { it.write("token=${java.net.URLEncoder.encode(token, "UTF-8")}".toByteArray()) }; c.responseCode } finally { c.disconnect() }
    }
}

/**
 * SmartTube reads the kept accounts on a thread of its own. Until that's done it says that nobody is signed in, which
 * must not reach the app: it would believe it.
 */
internal fun restored() {
    val service = YouTubeSignInService.instance()
    val kept = Helpers.splitArray(GlobalPreferences.sInstance.mediaServiceAccountData).orEmpty().count { !it.isNullOrBlank() }
    val until = System.currentTimeMillis() + 10_000
    while (service.accounts.orEmpty().size < kept) {
        if (System.currentTimeMillis() > until) throw Trouble("empty", "The accounts couldn't be read")
        Thread.sleep(10)
    }
}

/** SmartTube wants an item of its own, but only looks at the video's id. */
private fun only(id: String): MediaItem = Proxy.newProxyInstance(MediaItem::class.java.classLoader, arrayOf(MediaItem::class.java)) { _, m, _ ->
    when { m.name == "getVideoId" -> id; m.returnType == Boolean::class.java -> false; m.returnType == Int::class.java -> 0; m.returnType == Long::class.java -> 0L; m.returnType == Float::class.java -> 0f; else -> null }
} as MediaItem

/** Google doesn't accept the sign-in any more. */
internal fun refused(e: Throwable) = generateSequence(e) { it.cause.takeIf { c -> c !== it } }.take(8).any { it.message?.contains(Regex("invalid_grant|expired or revoked")) == true }
