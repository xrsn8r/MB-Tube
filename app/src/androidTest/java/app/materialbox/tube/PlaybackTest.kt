@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package app.materialbox.tube

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Rect
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import android.view.KeyEvent
import androidx.lifecycle.Lifecycle
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.MediaNotification
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.materialbox.tube.core.Core
import app.materialbox.tube.core.CoreInfo
import app.materialbox.tube.data.Choices
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Leaving
import app.materialbox.tube.player.ShortsPlayer
import app.materialbox.tube.player.PipButton
import app.materialbox.tube.player.PlayState
import app.materialbox.tube.player.PlaybackService
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.function.BiFunction
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real playback on Android, of a made-up clip that stands in for YouTube's videos. It's MPEG-4 Part 2, which Android
 * decodes in software: the emulator's own H.264 decoder sometimes never gives a picture after a jump.
 */
@RunWith(AndroidJUnit4::class)
class PlaybackTest {
    private val on = InstrumentationRegistry.getInstrumentation()
    private val app = on.targetContext.applicationContext as TubeApp
    private val playing get() = app.container.playing
    private val clip = File(app.cacheDir, "clip.mp4")
    private val state: PlayState get() = playing.state.value
    @Volatile private var pages = 0
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before fun start() {
        clip.outputStream().use { o -> on.context.assets.open("clip.mp4").use { it.copyTo(o) } }
        val answers = BiFunction { call: String, asked: String ->
            val id = asked.substringAfter(":\"", "").substringBefore('"')
            when (call) {
                "video" -> """{"ok":{"id":"$id","title":"Clip $id","author":"Ivy Lane","durationMs":40000,"play":{"kind":"file","url":"file://${clip.path}"}}}"""
                "about" -> """{"ok":{"title":"Clip $id","author":"Ivy Lane","views":"1.2M views","upNext":{"video":"${id}n","title":"After $id"},"chapters":[{"title":"Start","startMs":0},{"title":"Middle","startMs":20000}]}}"""
                "segments" -> if (id == "marked") """{"ok":[{"startMs":3000,"endMs":15000,"kind":"sponsor"}]}""" else """{"ok":[]}"""
                "shorts" -> """{"ok":{"items":[{"video":"up${++pages}","title":"","short":true},{"video":"up${++pages}","title":"","short":true}],"list":"more"}}"""
                else -> """{"ok":[]}"""
            }
        }
        main { app.container.prefs.change { Choices(titles = false, pictures = false, dislikes = false) } }
        app.container.core = { Core(CoreInfo(1, 1, "", "", ""), answers) }
        scenario = ActivityScenario.launch(MainActivity::class.java)
    }

    @After fun end() { main { playing.close() }; scenario?.close(); app.container.core = { app.container.cores.core() } }

    private fun <T> main(what: () -> T): T { var r: Result<T>? = null; on.runOnMainSync { r = runCatching(what) }; return r!!.getOrThrow() }
    private fun until(what: String, seconds: Int = 20, met: () -> Boolean) {
        val end = System.currentTimeMillis() + seconds * 1_000
        while (System.currentTimeMillis() < end) { if (main(met)) return; Thread.sleep(100) }
        throw AssertionError("Not in $seconds s: $what. ${main { "$state at ${playing.position}" }}")
    }
    private fun open(id: String) { main { playing.open(Item(id, title = "Clip $id")) }; until("$id plays") { state.playing && !state.loading && playing.position > 700 } }
    /** Kept outside the app, which is removed after the tests. */
    private fun shot(name: String) { Thread.sleep(700); on.uiAutomation.executeShellCommand("screencap -p /data/local/tmp/shot-$name.png").use { p -> ParcelFileDescriptor.AutoCloseInputStream(p).use { it.readBytes() } } }

    @Test fun playsAndSkipsWhatIsMarked() {
        open("marked"); assertEquals(1.78f, state.aspect!!, 0.05f); shot("watch")
        until("the sponsor is skipped") { playing.position >= 15_000 }; shot("skipped")
        main { playing.seekTo(5_000) }; until("it's offered, not skipped again") { state.segment != null && playing.position in 5_000..14_000 }
        main { playing.skip() }; until("skipped by hand") { playing.position >= 15_000 }
        main { playing.hurry(true) }; assertEquals(2f, main { playing.player.value!!.playbackParameters.speed }); main { playing.hurry(false) }
        assertEquals(1f, main { playing.player.value!!.playbackParameters.speed })
    }

    /** Real touches on the real page. */
    @Test fun movesUnderTheFinger() {
        open("moved"); val m = app.resources.displayMetrics; val w = m.widthPixels; val h = m.heightPixels
        fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, ms: Int = 200) { on.uiAutomation.executeShellCommand("input swipe ${(w * x1).toInt()} ${(h * y1).toInt()} ${(w * x2).toInt()} ${(h * y2).toInt()} $ms").use { p -> ParcelFileDescriptor.AutoCloseInputStream(p).use { it.readBytes() } }; Thread.sleep(1_200) }
        shot("page"); swipe(0.3f, 0.12f, 0.3f, 0.8f); shot("small")
        assertTrue("It never stopped", state.playing)
        // It sits above the nav bar.
        val metrics = app.getSystemService(android.view.WindowManager::class.java).maximumWindowMetrics; val tall = metrics.bounds.height()
        val y = 1f - (metrics.windowInsets.getInsets(android.view.WindowInsets.Type.navigationBars()).bottom + 120 * m.density) / tall
        val tapY = (y * tall / h); swipe(0.1f, tapY, 0.1f, tapY, 40); shot("back")
        fun way() = app.resources.configuration.orientation
        // From the second on it starts on a button: coming back shows the controls.
        repeat(4) {
            swipe(0.3f, 0.2f, 0.3f, 0.06f, 100); until("swipe ${it + 1} opens fullscreen") { way() == Configuration.ORIENTATION_LANDSCAPE }; if (it == 0) shot("full")
            on.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK); until("back to its page") { way() == Configuration.ORIENTATION_PORTRAIT }; Thread.sleep(800)
        }
        assertTrue("It never stopped", state.playing); assertTrue("No button was pressed", main { playing.position } > 8_000)
    }

    /** A link from another app, and Shorts one after the other. */
    @Test fun opensLinksAndPlaysShorts() {
        fun visit(link: String) = app.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link), app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        visit("https://youtu.be/abcdefghijk?t=20"); until("the link plays from its time") { state.item?.video == "abcdefghijk" && state.playing && !state.loading && playing.position in 20_500..39_000 }
        fun short() = ShortsPlayer.open
        fun goes(what: String, met: (ShortsPlayer) -> Boolean) = try { until(what) { short()?.let { it.playing && !it.loading && it.player.currentPosition > 500 && met(it) } == true } } catch (e: AssertionError) {
            shot("short-trouble"); throw AssertionError(main { short()?.let { "Not in time: $what. ${it.item?.video}, playing ${it.playing}, loading ${it.loading}, ${it.trouble}, at ${it.player.currentPosition}, number ${app.container.shorts.at} of ${app.container.shorts.state.value.items.map { i -> i.video }}" } ?: "No Shorts" }, e)
        }
        visit("https://www.youtube.com/shorts/ABCDEFGHIJK"); goes("the Short plays") { it.item?.video == "ABCDEFGHIJK" }; assertFalse("The video made way", state.playing); shot("short")
        val one = main { short()!! }; main { one.player.seekTo(39_000) }; goes("it starts over") { it.player.currentPosition < 20_000 }
        assertTrue("Watched whole", "ABCDEFGHIJK" in app.container.shorts.liked)
        val m = app.resources.displayMetrics; val x = m.widthPixels / 3
        // Over more than half of the screen, which counts no matter how slowly an emulator moves the finger.
        on.uiAutomation.executeShellCommand("input swipe $x ${m.heightPixels * 7 / 10} $x ${m.heightPixels / 10} 250").use { p -> ParcelFileDescriptor.AutoCloseInputStream(p).use { it.readBytes() } }
        goes("the next one plays") { it.item?.video?.startsWith("up") == true }; shot("short-next")
        scenario!!.moveToState(Lifecycle.State.CREATED); until("it's quiet once the app is left") { !one.playing }
        scenario!!.moveToState(Lifecycle.State.RESUMED); goes("and goes on afterwards") { true }
        main { playing.open(Item("over", title = "Clip over")) }; until("the big player takes over") { state.playing && !state.loading && !one.playing }
        main { app.container.shorts.forget() }
    }

    @Test fun carriesOnInTheBackground() {
        main { app.container.prefs.change { copy(leaving = Leaving.SOUND) } }
        open("back"); scenario!!.moveToState(Lifecycle.State.CREATED)
        val from = main { playing.position }; until("the sound goes on") { state.playing && playing.position > from + 1_500 }
        assertTrue("No picture is fetched", main { C.TRACK_TYPE_VIDEO in playing.player.value!!.trackSelectionParameters.disabledTrackTypes })
        val notes = app.getSystemService(NotificationManager::class.java); until("there's a notification") { notes.activeNotifications.isNotEmpty() }
        // Headphones and the notification use this way in.
        val coming = main { MediaController.Builder(app, SessionToken(app, ComponentName(app, PlaybackService::class.java))).buildAsync() }
        val outside = coming.get(10, TimeUnit.SECONDS)
        try {
            main { outside.pause() }; until("paused from outside") { !state.playing }
            main { outside.play() }; until("played from outside") { state.playing }
            until("what's next is known") { state.next != null }
            main { outside.seekToNext() }; until("the next one plays") { state.item?.video == "backn" && state.playing && !state.loading }
            assertEquals("Clip backn", main { outside.mediaMetadata.title.toString() })
            main { playing.seekTo(36_000) }; until("the one after starts by itself") { state.item?.video == "backnn" && state.playing && !state.loading && playing.position > 300 }
        } finally { main { outside.release() } }
        scenario!!.moveToState(Lifecycle.State.RESUMED)
        until("the picture is back") { C.TRACK_TYPE_VIDEO !in playing.player.value!!.trackSelectionParameters.disabledTrackTypes }
        main { playing.close() }; until("the notification is gone") { notes.activeNotifications.isEmpty() }; assertNull(main { playing.player.value })
    }

    @Test fun leavingMakesASmallWindow() {
        open("window"); var activity: MainActivity? = null; scenario!!.onActivity { activity = it }
        until("the way in is ready") { state.playing }; Thread.sleep(500)
        on.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        until("it's in a small window", 60) { activity!!.isInPictureInPictureMode }; shot("window")
        val from = main { playing.position }; until("it plays on") { state.playing && playing.position > from + 1_000 }
        // A busy phone stops the app while the window opens, and a very busy one takes long to start it again.
        until("with the picture", 60) { C.TRACK_TYPE_VIDEO !in playing.player.value!!.trackSelectionParameters.disabledTrackTypes }
        // Locking the phone leaves the sound on.
        val power = app.getSystemService(android.os.PowerManager::class.java)
        fun press(key: String) = on.uiAutomation.executeShellCommand("input keyevent $key").use { p -> ParcelFileDescriptor.AutoCloseInputStream(p).use { it.readBytes() } }
        try {
            press("KEYCODE_SLEEP"); until("the screen is off and the app stopped") { !power.isInteractive && !activity!!.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) }
            val dark = main { playing.position }; until("it's heard with the screen off") { state.playing && playing.position > dark + 1_500 }
        } finally { press("KEYCODE_WAKEUP"); press("KEYCODE_MENU") }
    }

    /** Dragged down to the X, like a finger does. */
    @Test fun closingTheSmallWindowPauses() {
        open("closed"); var activity: MainActivity? = null; scenario!!.onActivity { activity = it }; Thread.sleep(500)
        on.uiAutomation.serviceInfo = on.uiAutomation.serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        on.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        val at = Rect(); fun window() = on.uiAutomation.windows.firstOrNull { it.isInPictureInPictureMode }?.also { it.getBoundsInScreen(at) }
        until("it's in a small window", 60) { activity!!.isInPictureInPictureMode }; Thread.sleep(2_000); assertTrue("It plays on", state.playing)
        val screen = app.getSystemService(android.view.WindowManager::class.java).maximumWindowMetrics.bounds
        for (i in 1..3) {
            if (window() == null) break
            on.uiAutomation.executeShellCommand("input draganddrop ${at.centerX()} ${at.centerY()} ${screen.width() / 2} ${screen.height() - 150} 1500").use { p -> ParcelFileDescriptor.AutoCloseInputStream(p).use { it.readBytes() } }
            Thread.sleep(2_000)
        }
        assertNull("The window is gone", window()); until("closing it paused") { !state.playing }
    }

    /** Android tells of a notification that went away like this, sometimes only once the next video plays. */
    @Test fun survivesItsNotificationGoingAway() {
        fun gone() { app.startService(Intent(Intent.ACTION_MEDIA_BUTTON, Uri.parse("androidx://media3.session/"), app, PlaybackService::class.java)
            .putExtra(MediaNotification.NOTIFICATION_DISMISSED_EVENT_KEY, true).putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_STOP))); Thread.sleep(1_500) }
        fun loaded() = main { playing.player.value!!.playbackState != Player.STATE_IDLE }
        open("swiped"); gone(); assertTrue("It plays on", state.playing && loaded())
        main { playing.pause() }; until("it's paused") { !state.playing }; gone(); assertFalse("It's stopped", loaded())
        val left = main { playing.position }; main { playing.toggle() }; until("it goes on where it was") { state.playing && !state.loading && playing.position in left + 500..left + 15_000 }
    }

    /** The headphones button takes the small window away and leaves the sound. */
    @Test fun listensWithoutTheWindow() {
        open("listen"); var activity: MainActivity? = null; scenario!!.onActivity { activity = it }; Thread.sleep(500)
        on.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        until("it's in a small window", 60) { activity!!.isInPictureInPictureMode }; Thread.sleep(800)
        fun press(b: PipButton) = b.intent(app).send()
        press(PipButton.PAUSE); until("paused") { !state.playing }; press(PipButton.PLAY); until("plays again") { state.playing }
        press(PipButton.LISTEN)
        until("the window is gone") { !activity!!.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) }; Log.i("PlaybackTest", "window gone, finished=${activity!!.isFinishing}")
        Thread.sleep(1_000); shot("listening"); val from = main { playing.position }; until("it's still heard") { state.playing && playing.position > from + 1_500 }
        assertTrue("Without the picture", main { C.TRACK_TYPE_VIDEO in playing.player.value!!.trackSelectionParameters.disabledTrackTypes })
    }

    @Test fun waitsAfterTheAppIsClosed() {
        val notes = app.getSystemService(NotificationManager::class.java)
        open("later"); main { playing.seekTo(20_000) }; until("it's there") { playing.position > 20_500 && !state.loading }
        main { playing.leave() }; until("the notification is gone") { notes.activeNotifications.isEmpty() }; assertTrue(main { playing.waiting }); assertEquals("later", state.item?.video)
        main { playing.toggle() }; until("it goes on") { state.playing && !state.loading && playing.position > 20_500 }
    }

    @Test fun picksUpWhereItWasLeft() {
        open("place"); main { playing.seekTo(20_000) }; until("it's there") { playing.position > 20_500 && !state.loading }
        main { playing.close() }; assertNotNull(app.container.prefs.watched.value["place"])
        open("place"); assertTrue("at ${main { playing.position }}", main { playing.position } >= 20_000)
        main { playing.seekTo(36_000) }; until("it counts down to the next one") { state.countdown != null }
        main { playing.stay() }; shot("ended"); Thread.sleep(1_500); assertEquals("place", main { state.item?.video })
        Log.i("PlaybackTest", "finished ${app.container.prefs.watched.value.keys}"); assertNull(app.container.prefs.watched.value["place"])
    }
}
