package app.materialbox.tube.player

import kotlinx.serialization.builtins.serializer
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.runtime.CompositionLocalProvider
import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.test.core.app.ApplicationProvider
import app.materialbox.tube.core.Core
import app.materialbox.tube.core.CoreInfo
import app.materialbox.tube.data.Chapter
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Leaving
import app.materialbox.tube.data.Part
import app.materialbox.tube.data.Prefs
import app.materialbox.tube.data.Skipping
import app.materialbox.tube.data.Video
import app.materialbox.tube.data.YouTube
import app.materialbox.tube.ui.TubeTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.function.BiFunction

/** The player over the app, moved by touch. YouTube answers with a file that isn't there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-port", application = Application::class)
class PlayerTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val context: Context = ApplicationProvider.getApplicationContext()
    /** The channel a page names. */
    private var maker: String? = null
    private val answers = BiFunction { call: String, asked: String ->
        val id = asked.substringAfter(":\"", "").substringBefore('"')
        when (call) {
            "about" -> """{"ok":{"title":"Title $id","author":"Ivy Lane",${maker?.let { "\"channelId\":\"$it\"," }.orEmpty()}"upNext":{"video":"b","title":"Second"},"next":[{"items":[{"video":"a","title":"First"},{"video":"b","title":"Second"},{"video":"c","title":"Third"}]}],"chapters":[{"title":"Start","startMs":0}]}}"""
            "video" -> """{"error":{"kind":"unplayable","message":"Not for sale in this test"}}"""
            else -> """{"error":{"kind":"unknown","message":"older core"}}"""
        }
    }
    private val prefs = Prefs(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val youtube = YouTube { Core(CoreInfo(1, 1, "", "", ""), answers, Dispatchers.Unconfined) }
    private val playing = Playing(context, youtube, OkHttpClient(), prefs, scope, app.materialbox.tube.data.Downloads(java.io.File(context.filesDir, "downloads"), youtube, OkHttpClient(), scope, kotlinx.coroutines.flow.flowOf(true), { app.materialbox.tube.player.Streams() }))
    private var below = 0
    private var haptics: HapticFeedback? = null

    private fun show() {
        rule.setContent { TubeTheme {
            Box(Modifier.fillMaxSize().clickable { below++ })
            CompositionLocalProvider(LocalHapticFeedback provides (haptics ?: LocalHapticFeedback.current)) { if (playing.state.collectAsState().value.item != null) PlayerHost(playing, prefs, app.materialbox.tube.data.Subscriptions(context.cacheDir, YouTube { error("not asked") }, CoroutineScope(SupervisorJob())), false, 16.dp, null, {}) }
        } }
        rule.runOnUiThread { playing.open(Item("a", title = "First")) }; settle()
    }
    @After fun close() = rule.runOnUiThread { playing.close() }
    private fun settle() { rule.mainClock.advanceTimeBy(1_500); rule.waitForIdle() }
    private fun drag(from: Offset, to: Offset, ms: Long = 250) { rule.onRoot().performTouchInput { swipe(Offset(width * from.x, height * from.y), Offset(width * to.x, height * to.y), ms) }; settle() }
    private fun tap(x: Float, y: Float) { rule.onRoot().performTouchInput { click(Offset(width * x, height * y)) }; settle() }
    /** The small player's words, which can be closed without a swipe too. */
    private val bar = androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.CustomActions)
    private fun small() = rule.onAllNodes(bar).fetchSemanticsNodes().isNotEmpty()

    @Test fun opensAboveItsPageAndSaysWhatIsWrong() {
        show()
        rule.onNodeWithText("Not for sale in this test").assertExists(); rule.onNodeWithText("Title a").assertExists(); rule.onNodeWithContentDescription("More").assertExists()
        assertEquals("b", playing.state.value.next?.video)
        tap(0.5f, 0.95f); assertEquals("The app behind it isn't touched", 0, below)
    }

    @Test fun swipesSmallAndBackAndAway() {
        show(); assertFalse(small())
        drag(Offset(0.2f, 0.06f), Offset(0.2f, 0.8f)); assertTrue(small())
        tap(0.5f, 0.3f); assertEquals("The app can be used around it", 1, below)
        val y = 1f - 48f / 891
        tap(0.1f, y); assertFalse(small())
        drag(Offset(0.2f, 0.06f), Offset(0.2f, 0.8f)); drag(Offset(0.3f, y), Offset(0.95f, y)); assertNull(playing.state.value.item)
    }

    @Test fun openingAnotherBringsItUp() {
        show(); drag(Offset(0.2f, 0.06f), Offset(0.2f, 0.8f)); assertTrue(small())
        rule.runOnUiThread { playing.open(Item("c", title = "Third")) }; settle(); assertFalse(small())
        rule.onNodeWithText("Title c").assertExists()
        // YouTube suggests b; a was just watched, so it isn't suggested again after that.
        rule.runOnUiThread { playing.next() }; settle(); assertEquals("b", playing.state.value.item?.video); assertNull(playing.state.value.next)
        rule.runOnUiThread { playing.previous() }; settle(); assertEquals("c", playing.state.value.item?.video)
    }

    @Test fun swipesUpIntoFullscreenAndDownOutOfIt() {
        show(); drag(Offset(0.2f, 0.2f), Offset(0.2f, 0.02f), 100)
        assertEquals(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, rule.activity.requestedOrientation)
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; settle()
        rule.onNodeWithContentDescription("More").assertExists(); assertFalse(small())
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; settle(); assertTrue(small())
        rule.runOnUiThread { rule.onNode(bar).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.CustomActions].single().action() }; settle(); assertNull(playing.state.value.item)
    }

    @Test fun aSlowSwipeUpIsEnoughButASmallOneIsnt() {
        show(); drag(Offset(0.2f, 0.17f), Offset(0.2f, 0.13f), 600); rule.onNodeWithContentDescription("More").assertExists()
        assertTrue(rule.activity.requestedOrientation != android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE)
        drag(Offset(0.2f, 0.17f), Offset(0.2f, 0.07f), 900)
        assertEquals(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, rule.activity.requestedOrientation)
    }

    /** Leaving Wi-Fi in the middle of a video makes the picture smaller, and coming back undoes it. */
    @Test fun followsTheConnection() {
        val free = kotlinx.coroutines.flow.MutableStateFlow(true); playing.largest = { if (free.value) 1080 else 360 }; playing.resized = free
        fun widest() = playing.player.value!!.trackSelectionParameters.maxVideoWidth
        show(); val large = widest(); rule.runOnUiThread { free.value = false }; settle(); assertTrue("$large ${widest()}", widest() in 640 until 854 && large >= 1920)
        rule.runOnUiThread { free.value = true }; settle(); assertEquals(large, widest())
    }

    /** The app was closed with a video open: it waits in the small player until it's wanted. */
    @Test fun waitsWhereItWasLeft() {
        val file = java.io.File(context.filesDir, "open.json"); val list = kotlinx.serialization.builtins.ListSerializer(Item.serializer())
        fun kept() = app.materialbox.tube.data.Kept(file, list, emptyList(), scope)
        prefs.reached("a", 60_000, 600_000); file.writeText("""[{"video":"a","title":"First"}]""")
        rule.runOnUiThread { playing.remember(kept()) }
        rule.setContent { TubeTheme { if (playing.state.collectAsState().value.item != null) PlayerHost(playing, prefs, app.materialbox.tube.data.Subscriptions(context.cacheDir, YouTube { error("not asked") }, CoroutineScope(SupervisorJob())), false, 16.dp, null, {}) } }
        settle(); assertTrue(small()); assertTrue(playing.waiting); assertFalse(playing.state.value.playing); assertNull(playing.player.value)
        assertEquals(60_000L, playing.position); assertEquals(600_000L, playing.state.value.lengthMs)
        // Opening it goes on with it, and it isn't the one before itself.
        tap(0.4f, 0.945f); assertFalse(playing.waiting); assertFalse(small()); assertFalse(playing.hasPrevious)
        // Closing the app again keeps it; swiping it away doesn't.
        rule.runOnUiThread { playing.leave() }; assertTrue(playing.waiting); assertEquals("a", playing.state.value.item?.video); assertNull(playing.player.value)
        rule.runOnUiThread { playing.close() }; assertNull(playing.state.value.item)
        rule.waitUntil(5_000) { file.readText() == "[]" }
    }

    private fun item(id: String) = Item(id, title = "Title $id")
    private fun line() = playing.queue.value.map { it.video }

    @Test fun playsWhatWasLinedUp() {
        show(); rule.runOnUiThread { playing.addToQueue(item("x")); playing.addToQueue(item("y")); playing.playNext(item("z")) }; settle()
        assertEquals(listOf("z", "x", "y"), line()); assertEquals("Before what YouTube suggests", "z", playing.state.value.next?.video)
        rule.runOnUiThread { playing.addToQueue(item("z")) }; assertEquals("Only once", listOf("x", "y", "z"), line())
        rule.runOnUiThread { playing.moveInQueue("z", 0); playing.removeFromQueue("x") }; settle(); assertEquals(listOf("z", "y"), line())
        rule.onNodeWithText("Queue \u00b7 2").assertExists()
        rule.runOnUiThread { playing.next() }; settle(); assertEquals("z", playing.state.value.item?.video); assertEquals(listOf("y"), line())
        rule.runOnUiThread { playing.next() }; settle(); assertEquals("y", playing.state.value.item?.video); assertTrue(line().isEmpty())
        rule.runOnUiThread { playing.playAll(listOf(item("p"), item("q"), item("q"), item("r"))) }; settle(); assertEquals("p", playing.state.value.item?.video); assertEquals(listOf("q", "r"), line())
        rule.runOnUiThread { playing.jumpTo("r") }; settle(); assertEquals("r", playing.state.value.item?.video); assertTrue(line().isEmpty())
    }

    @Test fun stopsWhenItsTimeToSleep() {
        show(); rule.runOnUiThread { playing.sleepAtEnd() }; assertEquals("After this video", playing.sleep.value.told())
        rule.runOnUiThread { playing.sleepIn(10) }; assertTrue(playing.sleep.value!!.until!! > System.currentTimeMillis() + 590_000); assertTrue(playing.sleep.value.told()!!.startsWith("At "))
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMinutes(11)); assertNull(playing.sleep.value)
        rule.runOnUiThread { playing.sleepIn(10); playing.awake() }; assertNull(playing.sleep.value)
    }

    @Test fun choicesAndPlacesAreKept() {
        prefs.change { copy(autoplay = false, leaving = Leaving.SOUND, quality = 720, skipping = Skipping.BUTTON, parts = setOf(Part.INTRO), subtitles = "English") }
        assertEquals(prefs.choices.value, Prefs(context).choices.value)
        prefs.reached("x", 5_000, 600_000); assertNull("Only just begun", prefs.watched.value["x"])
        prefs.reached("x", 300_000, 600_000, now = 7); assertEquals(0.5f, Prefs(context).watched.value["x"]!!.part, 0.001f)
        prefs.reached("x", 595_000, 600_000); assertNull("Finished", Prefs(context).watched.value["x"])
        repeat(Prefs.KEPT + 5) { prefs.reached("v$it", 60_000, 600_000, now = it.toLong()) }
        assertEquals(Prefs.KEPT, prefs.watched.value.size); assertNull(prefs.watched.value["v0"]); assertEquals(prefs.watched.value, Prefs(context).watched.value)
    }

    /** A speed belongs to the channel it was picked for, also when that's only known later. */
    @Test fun eachChannelHasItsSpeed() {
        val file = java.io.File(context.filesDir, "speeds.json"); val form = kotlinx.serialization.builtins.MapSerializer(String.serializer(), Float.serializer())
        fun kept() = app.materialbox.tube.data.Kept(file, form, emptyMap(), scope)
        val ivy = "UC" + "i".repeat(22); val pier = "UC" + "p".repeat(22); val speeds = kept(); playing.speeds = speeds
        fun plays(x: Float) { assertEquals(x, playing.state.value.speed); assertEquals(x, playing.player.value!!.playbackParameters.speed) }
        show(); fun open(v: String, by: String?, live: Boolean = false) { rule.runOnUiThread { playing.open(Item(v, channel = by, title = v, live = live)) }; settle() }
        open("i1", ivy); plays(1f); rule.runOnUiThread { playing.speed(1.5f) }; plays(1.5f)
        open("p1", pier); plays(1f); open("i2", ivy); plays(1.5f); open("i3", ivy, live = true); plays(1f)
        // Its page tells the channel. A speed that was picked before that counts too.
        maker = ivy; open("later", null); plays(1.5f)
        maker = null; open("unknown", null); plays(1f); rule.runOnUiThread { playing.speed(2f) }; plays(2f); assertEquals(mapOf(ivy to 1.5f), speeds.state.value)
        // Held down it's fast for a moment, and then the channel's own again.
        open("i4", ivy); rule.runOnUiThread { playing.hurry(true) }; assertEquals(2f, playing.player.value!!.playbackParameters.speed); rule.runOnUiThread { playing.hurry(false) }; plays(1.5f)
        rule.waitUntil(5_000) { kept().state.value == mapOf(ivy to 1.5f) }
        rule.runOnUiThread { playing.speed(1f) }; assertTrue(speeds.state.value.isEmpty())
    }

    @Test fun holdingIsFeltAndSeen() {
        val felt = ArrayList<HapticFeedbackType>()
        haptics = object : HapticFeedback { override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) { felt += hapticFeedbackType } }
        show(); rule.runOnUiThread { playing.speed(1.25f) }
        rule.onRoot().performTouchInput { down(Offset(width * 0.3f, height * 0.06f)); advanceEventTime(900) }; settle()
        assertEquals(listOf(HapticFeedbackType.LongPress), felt); assertEquals(2f, playing.player.value!!.playbackParameters.speed); rule.onNodeWithText("2\u00d7 speed").assertExists()
        rule.onRoot().performTouchInput { up() }; settle()
        assertEquals(listOf(HapticFeedbackType.LongPress, HapticFeedbackType.GestureEnd), felt); assertEquals(1.25f, playing.player.value!!.playbackParameters.speed); rule.onNodeWithText("2\u00d7 speed").assertDoesNotExist()
        // A tap isn't a hold.
        tap(0.3f, 0.06f); assertEquals(2, felt.size)
    }

    @Test fun sizesAreNamedLikeOnYouTube() {
        assertEquals(1080, sizeOf(1920, 1080)); assertEquals("A wide film", 1080, sizeOf(1920, 800)); assertEquals("Upright", 1080, sizeOf(1080, 1920)); assertEquals(480, sizeOf(854, 480)); assertEquals(1080, sizeOf(1440, 1080)); assertNull(sizeOf(0, 0))
        assertEquals("4K", sizeName(2160)); assertEquals("1.25×", speedName(1.25f)); assertEquals("2×", speedName(2f))
        assertEquals("Second", chapterAt(listOf(Chapter("First", 0), Chapter("Second", 5_000)), 5_000)?.title); assertNull(chapterAt(emptyList(), 0))
        assertEquals("Within what Android takes", 2.38f, pipShape(3.5f).toFloat(), 0.01f)
    }

    @Test fun languagesAreNamedAndFound() {
        fun group(type: String, language: String) = Tracks.Group(TrackGroup(Format.Builder().setSampleMimeType(type).setLanguage(language).build()), false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(false))
        val video = Video("a", play = Video.Play("file"), subtitles = listOf(Video.Subtitle("", "English (auto-generated)", "en"), Video.Subtitle("", "Deutsch", "de")))
        val offer = offerOf(Tracks(listOf(group("text/vtt", "English (auto-generated)"), group("text/vtt", "Deutsch"), group("audio/mp4a-latm", "en (dubbed)"), group("audio/mp4a-latm", "ja (original)"))), video)
        assertEquals(listOf("English (auto-generated)", "Deutsch"), offer.subtitles.map { it.label })
        assertEquals(listOf("English (dubbed)", "Japanese (original)"), offer.audio.map { it.label }); assertEquals("Japanese (original)", original(offer)?.label)
        assertEquals("English (auto-generated)", wanted(offer, "English")?.label); assertNull(wanted(offer, "Français")); assertNull(wanted(offer, null))
    }

    @Test fun tellsAClosedWindowFromABusyPhone() {
        val pip = PipWindow()
        assertFalse("Stopped on the way in", pip.stopped()); pip.resumed(); assertFalse(pip.changed(true, stopped = false))
        assertFalse("Stopped with the window there", pip.stopped()); pip.resumed()
        assertFalse("The screen went off", pip.stopped()); assertTrue("Closed", pip.changed(false, stopped = true)); assertFalse("Only once", pip.stopped())
        pip.changed(true, stopped = false); assertFalse(pip.changed(false, stopped = false)); assertTrue("Closed, told before it stopped", pip.stopped())
        pip.changed(true, stopped = false); assertFalse("Opened up", pip.changed(false, stopped = false)); pip.resumed(); assertFalse("Left later on", pip.stopped())
    }
}
