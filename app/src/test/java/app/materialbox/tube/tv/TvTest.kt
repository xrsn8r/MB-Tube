package app.materialbox.tube.tv

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.onNodeWithText
import app.materialbox.tube.TubeApp
import app.materialbox.tube.core.Core
import app.materialbox.tube.core.CoreInfo
import app.materialbox.tube.data.About
import app.materialbox.tube.data.Chapter
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Segment
import app.materialbox.tube.player.Offer
import app.materialbox.tube.player.PlayState
import app.materialbox.tube.player.Playing
import app.materialbox.tube.player.Voice
import app.materialbox.tube.ui.LocalAppContainer
import app.materialbox.tube.ui.TubeTheme
import app.materialbox.tube.data.Look as LookOf
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.SuccessResult
import java.io.File
import java.util.function.BiFunction
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The app on a TV, used with nothing but the keys of a remote. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w960dp-h540dp-land-television-night-xhdpi")
class TvTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val container get() = (rule.activity.application as TubeApp).container
    private val id = "UC" + "a".repeat(22)
    private val photos = System.getenv("MB_ART")?.let { File(it).listFiles()!!.filter { f -> f.extension == "jpg" }.sorted() }.orEmpty()
    private val names = listOf("Building a small boat in one winter", "Three days across the salt flats", "How a lighthouse lamp works", "Baking bread with wild yeast", "The last night train north", "Restoring a 1962 radio", "Sketching harbours in ink", "A quiet week in the mountains")

    private fun v(n: Int, what: String) = """{"video":"$what$n","channel":"$id","title":"${names[n % names.size]}","about":"Ivy Lane • 1.${n}M views • ${n + 1} days ago","image":"https://i/${n * 3 + what.length}","badge":"1$n:20"}"""
    private fun some(what: String, count: Int = 8) = (0 until count).joinToString(",") { v(it, what) }

    private var talk: (String) -> String = { """{"error":{"kind":"offline","message":"x"}}""" }

    @Before fun start() {
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(rule.activity).components {
            add(Interceptor { chain ->
                val n = chain.request.data.toString().substringAfterLast('/').toIntOrNull() ?: 0
                val picture = photos.getOrNull(n % photos.size.coerceAtLeast(1))?.let { BitmapFactory.decodeFile(it.path) } ?: Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.HSVToColor(floatArrayOf(n * 47f % 360, 0.6f, 0.7f))) }
                SuccessResult(picture.asImage(), chain.request, DataSource.MEMORY)
            })
        }.build())
        container.prefs.change { copy(titles = false, pictures = false, dislikes = false, black = false, quality = 1080) }
        container.core = { Core(CoreInfo(1, 2, "", "", ""), BiFunction { call, asked ->
            when (call) {
                "comments" -> talk(asked)
                "topic" -> """{"ok":[{"title":"Top","items":[${some(asked.substringAfter(":\"").substringBefore('"'))}]}]}"""
                "signIn" -> """{"ok":{"code":"QRS TUV WXY"}}"""; "signing" -> """{"ok":{"waiting":true,"accounts":[]}}"""
                "search" -> """{"ok":[{"title":"Results","items":[{"channel":"$id","title":"Ivy Lane","about":"@ivy • 420K subscribers","image":"https://i/5"},${some("found")}]}]}"""
                "channel" -> """{"ok":[{"title":"Videos","items":[${some("hers", 12)}]},{"title":"Live","items":[${some("live", 3)}]}]}"""
                "feed" -> """{"ok":{"items":[${some("new")}]}}"""
                "about" -> """{"ok":{"title":"About it","author":"Ivy Lane","next":[{"title":"Next","items":[${some("next")}]}]}}"""; "tags" -> """{"ok":["small boats","small boat plans"]}"""
                else -> """{"error":{"kind":"offline","message":"x"}}"""
            }
        }) }
    }

    @After fun stop() = rule.runOnUiThread { container.playing.close(); container.history.change { emptyList() }; container.prefs.forgetPlaces(); container.subscriptions.all.value.forEach { container.subscriptions.toggle(it) } }

    private fun press(key: Key, times: Int = 1) = repeat(times) { if (key == Key.Back) rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() } else rule.onNode(isFocused()).performKeyInput { pressKey(key) }; rule.mainClock.advanceTimeBy(300); rule.waitForIdle() }
    private fun wait(text: String) = rule.waitUntilAtLeastOneExists(hasText(text), 8_000)
    /** After other test classes in the same process nothing tells the screen what changed, unless it's asked to look. */
    private fun until(what: String, how: () -> Boolean) = rule.waitUntil(what, 8_000) { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); how() }
    private fun focused() = rule.onAllNodes(isFocused()).fetchSemanticsNodes()
    private fun focusIsOn(name: String) = until("focus on $name") { rule.onAllNodes(isFocused().and(hasText(name, substring = true).or(hasContentDescription(name)))).fetchSemanticsNodes().isNotEmpty() }
    private fun shoot(name: String) { rule.mainClock.advanceTimeBy(1_000); rule.waitForIdle(); System.getenv("MB_SHOTS")?.let { d -> File(d, "tube-$name.png").outputStream().use { o -> rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 90, o) } } }

    private fun open(watching: Boolean = false) {
        if (watching) rule.runOnUiThread {
            container.history.change { (0..3).map { Item("seen$it", id, title = names[it + 2], about = "Ivy Lane • 1.2M views", image = "https://i/${it * 7 + 1}", badge = "18:24") } }
            (0..3).forEach { container.prefs.reached("seen$it", 200_000L + it * 150_000, 1_104_000) }
        }
        val black = container.prefs.choices.value.black
        rule.setContent { CompositionLocalProvider(LocalAppContainer provides container) { TubeTheme(LookOf.DARK, black) {
            TvRoot { Box(Modifier.fillMaxSize().background(Color(0xFF1B4B6B))) { photos.getOrNull(7)?.let { Image(BitmapFactory.decodeFile(it.path).asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } } }
        } } }
    }

    @Test fun opensOnTheVideoToCarryOnWith() {
        open(watching = true); wait("Carry on watching"); wait("For you"); shoot("tv-home")
        // Not on the side bar, which stays closed.
        assertTrue(rule.onAllNodes(hasText("Settings")).fetchSemanticsNodes().isEmpty()); assertEquals(1, focused().size)
        press(Key.DirectionRight); press(Key.DirectionDown); shoot("tv-home-row")
        // Left from the first card opens the side bar on Home.
        press(Key.DirectionLeft, 3); focusIsOn("Home"); shoot("tv-bar"); rule.onNodeWithText("Subscriptions").assertExists()
    }

    @Test fun goesThroughTheTabs() {
        rule.runOnUiThread { container.subscriptions.toggle(app.materialbox.tube.data.Channel(id, "Ivy Lane", "https://i/5")) }
        open(); wait("For you"); press(Key.DirectionLeft); focusIsOn("Home")
        press(Key.DirectionDown); wait("Your channels"); shoot("tv-subs")
        press(Key.DirectionDown); wait("Videos and channels"); shoot("tv-search-empty")
        press(Key.DirectionDown); wait("Sign in to YouTube"); press(Key.DirectionRight); focusIsOn("Sign in"); press(Key.DirectionCenter); wait("QRS TUV WXY"); shoot("tv-you")
        // The button that was pressed is gone, but not the way back.
        press(Key.DirectionLeft); press(Key.DirectionDown); wait("Picture size"); focusIsOn("Settings")
        press(Key.DirectionRight); focusIsOn("Picture size"); shoot("tv-settings")
        press(Key.DirectionRight); press(Key.DirectionDown, 3); press(Key.DirectionCenter); assertTrue(container.prefs.choices.value.quality != 1080 || focused().isNotEmpty())
        press(Key.Back); wait("For you")
    }

    @Test fun searchesAndOpensAChannel() {
        open(); wait("For you"); press(Key.DirectionLeft); press(Key.DirectionDown, 2); wait("Videos and channels")
        rule.runOnUiThread { container.searches.change { listOf("small boats") } }; wait("small boats")
        press(Key.DirectionRight); press(Key.DirectionDown); focusIsOn("small boats"); press(Key.DirectionCenter); wait("Channels"); shoot("tv-search")
        focusIsOn("Ivy Lane"); press(Key.DirectionCenter); wait("Subscribe"); focusIsOn("Subscribe"); shoot("tv-channel")
        press(Key.DirectionCenter); focusIsOn("Subscribed"); press(Key.DirectionDown); focusIsOn("Videos"); press(Key.DirectionDown); focusIsOn(names[0])
        // Back to the search as it was, on the channel that was opened.
        press(Key.Back); wait("Channels"); focusIsOn("Ivy Lane")
    }

    private fun show(s: PlayState, at: Long) {
        @Suppress("UNCHECKED_CAST") fun <T> flow(name: String) = Playing::class.java.getDeclaredField(name).apply { isAccessible = true }.get(container.playing) as MutableStateFlow<T>
        Playing::class.java.getDeclaredField("asking").apply { isAccessible = true }.set(container.playing, true)
        rule.runOnUiThread { flow<PlayState>("_state").value = s; flow<Long>("_at").value = at }
    }

    private val state = PlayState(
        Item("for0", id, title = names[0], image = "https://i/7"), about = About("Building a small boat in one winter", "Ivy Lane", channelId = id, views = "1.2M views", published = "Dec 20, 2026", chapters = listOf(Chapter("The frame", 0), Chapter("Planking", 300_000), Chapter("First sail", 800_000)), next = listOf(app.materialbox.tube.data.Group("Next", (0..6).map { Item("n$it", title = names[it], about = "Ivy Lane • 1M views", image = "https://i/${it + 20}") }))),
        playing = true, lengthMs = 1_104_000, offer = Offer(listOf(480, 720, 1080, 2160), listOf(Voice("a", "English", false)), showing = 1080), next = Item("n0", title = names[1], image = "https://i/9"),
    )

    @Test fun playsWithTheRemote() {
        open(); wait("For you"); press(Key.DirectionCenter); until("a video") { container.playing.state.value.item != null }; rule.waitForIdle()
        show(state, 400_000); wait("Building a small boat in one winter"); focusIsOn("Pause"); shoot("tv-player")
        // A list at the side, and back to the button it came from.
        press(Key.DirectionRight, 2); focusIsOn("1080p"); press(Key.DirectionCenter); wait("Auto"); focusIsOn("Auto"); shoot("tv-player-quality"); press(Key.DirectionDown, 2); press(Key.DirectionCenter)
        assertEquals(720, container.playing.state.value.size); focusIsOn("1080p")
        // Without controls the arrows go back and forward, a moment after the last press.
        press(Key.Back); rule.waitUntilDoesNotExist(hasContentDescription("Pause"), 5_000)
        rule.mainClock.autoAdvance = false
        rule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionRight); pressKey(Key.DirectionRight) }; rule.mainClock.advanceTimeBy(200)
        assertEquals(400_000, container.playing.at.value); rule.mainClock.autoAdvance = true; until("the jump") { container.playing.at.value == 420_000L }
        // What goes with it.
        press(Key.DirectionUp); focusIsOn("Pause"); press(Key.DirectionRight, 9); focusIsOn("More videos"); press(Key.DirectionCenter); wait("More videos"); shoot("tv-player-more"); press(Key.Back); focusIsOn("More videos")
        press(Key.Back); press(Key.Back); until("closed") { container.playing.state.value.item == null }; wait("For you")
    }

    @Test fun readsTheComments() {
        val long = (1..24).joinToString(" ") { "Line $it of a long story about a boat and the winter it was built in." }
        fun one(n: Int, text: String, more: String = "") = """{"id":"k$n","author":"@reader$n","image":"https://i/${n + 30}","text":"$text","date":"$n days ago","likes":"${n * 7}"$more}"""
        talk = { asked ->
            when (asked.substringAfter(":\"").substringBefore('"')) {
                "talk" -> """{"ok":{"items":[${one(1, "The steam bending at 4:10 is the best I have seen.", ""","replies":"2 replies","list":"under1"""")},${one(2, long)},${(3..12).joinToString(",") { one(it, "Comment number $it") }}],"next":"talk2"}}"""
                "talk2" -> """{"ok":{"items":[${one(13, "The very last one")}]}}"""
                "under1" -> """{"ok":{"items":[${one(21, "Agreed, I watched it twice")},${one(22, "What wood is it?")}]}}"""
                else -> """{"error":{"kind":"offline","message":"x"}}"""
            }
        }
        open(); wait("For you"); press(Key.DirectionCenter); until("a video") { container.playing.state.value.item != null }; rule.waitForIdle()
        show(state, 400_000); wait("Building a small boat in one winter"); focusIsOn("Pause"); press(Key.DirectionRight, 9); focusIsOn("More videos")
        // Only there when the video has comments.
        assertTrue(rule.onAllNodes(hasContentDescription("Comments")).fetchSemanticsNodes().isEmpty()); press(Key.Back)
        show(state.copy(about = state.about!!.copy(comments = "talk")), 400_000); press(Key.DirectionUp); focusIsOn("Pause"); press(Key.DirectionRight, 9); press(Key.DirectionLeft); focusIsOn("Comments")
        press(Key.DirectionCenter); wait("Comments"); focusIsOn("The steam bending"); shoot("tv-comments")
        // OK opens the replies, and closes them again.
        press(Key.DirectionCenter); wait("What wood is it?"); shoot("tv-comments-replies"); press(Key.DirectionDown); focusIsOn("Agreed"); press(Key.DirectionUp); press(Key.DirectionCenter); rule.waitUntilDoesNotExist(hasText("What wood is it?"), 5_000)
        // A long one is read to its end before the next.
        press(Key.DirectionDown); focusIsOn("a long story"); press(Key.DirectionCenter); press(Key.DirectionDown); focusIsOn("a long story"); shoot("tv-comments-long")
        press(Key.DirectionDown, 24); until("the last one") { rule.onAllNodes(hasText("The very last one", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        press(Key.DirectionLeft); assertTrue(focused().size == 1)
        press(Key.Back); focusIsOn("Comments"); assertTrue(container.playing.state.value.playing)
    }

    @Test fun offersToSkipAndToGoOn() {
        open(); wait("For you"); press(Key.DirectionCenter); until("a video") { container.playing.state.value.item != null }
        val part = Segment(390_000, 450_000, "sponsor")
        show(state.copy(segments = listOf(part), segment = part), 400_000); wait("Skip the sponsor"); press(Key.Back); focusIsOn("Skip the sponsor"); shoot("tv-player-skip"); press(Key.DirectionCenter); until("the skip") { container.playing.at.value == 450_000L }
        show(state.copy(playing = false, ended = true, countdown = 5), 1_104_000); wait("Up next in 5"); focusIsOn("Play now"); shoot("tv-player-next")
        press(Key.Back); rule.waitUntilDoesNotExist(hasText("Up next in 5"), 5_000); focusIsOn("Play again")
    }

    @Test fun saysWhatWentWrong() {
        open(); wait("For you"); press(Key.DirectionCenter); wait("Try again"); focusIsOn("Try again"); shoot("tv-player-trouble"); press(Key.DirectionRight); focusIsOn("Close"); press(Key.DirectionCenter); wait("For you")
        until("the card") { focused().isNotEmpty() }
    }

    @Test fun aHeldButtonGoesFaster() {
        val one = TvSeek.step(null, 100_000, 600_000, true, 0); assertEquals(110_000, one.to)
        assertEquals(170_000, TvSeek.step(one, 100_000, 600_000, true, 40).to); assertEquals(0, TvSeek.step(null, 5_000, 600_000, false, 0).to); assertEquals(599_000, TvSeek.step(null, 598_000, 600_000, true, 0).to)
        // A press after a jump starts from where that went.
        assertEquals(110_000, TvSeek.step(one.copy(sent = true), 100_000, 600_000, true, 0).from)
    }
}
