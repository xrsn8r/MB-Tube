package app.materialbox.tube

import androidx.compose.material.icons.rounded.BrightnessMedium
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.OkHttpClient
import androidx.compose.foundation.layout.offset
import app.materialbox.tube.data.id
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import app.materialbox.tube.data.ProfilePage
import app.materialbox.tube.data.ProfileAbout
import app.materialbox.tube.data.Profile
import app.materialbox.tube.data.Post
import app.materialbox.tube.ui.TabState
import app.materialbox.tube.ui.Open
import app.materialbox.tube.ui.ChannelDo
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.performTouchInput
import app.materialbox.tube.data.Channel
import app.materialbox.tube.data.NewsState
import app.materialbox.tube.ui.Search
import app.materialbox.tube.ui.Subscribed
import app.materialbox.tube.ui.ChannelPage
import app.materialbox.tube.ui.ChannelState
import app.materialbox.tube.ui.StreamState
import app.materialbox.tube.ui.Topic
import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.foundation.layout.size
import androidx.compose.ui.test.performClick
import app.materialbox.tube.core.CoreInfo
import app.materialbox.tube.core.CoreTrouble
import app.materialbox.tube.core.Core
import app.materialbox.tube.core.CoresState
import app.materialbox.tube.data.About
import app.materialbox.tube.data.age
import app.materialbox.tube.data.Chapter
import app.materialbox.tube.data.Choices
import app.materialbox.tube.data.Prefs
import app.materialbox.tube.data.Segment
import app.materialbox.tube.player.Choice
import app.materialbox.tube.player.Choices
import app.materialbox.tube.player.Controls
import app.materialbox.tube.player.pieces
import app.materialbox.tube.data.Previews
import app.materialbox.tube.data.Video
import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertFalse
import app.materialbox.tube.player.Doing
import app.materialbox.tube.player.MiniBar
import app.materialbox.tube.player.Offer
import app.materialbox.tube.player.PlayState
import app.materialbox.tube.player.SkipButton
import app.materialbox.tube.player.Voice
import app.materialbox.tube.player.WatchPage
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.unit.dp
import app.materialbox.tube.data.Group
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.YouTube
import app.materialbox.tube.data.trouble
import app.materialbox.tube.ui.Home
import app.materialbox.tube.ui.SearchState
import app.materialbox.tube.ui.Settings
import app.materialbox.tube.ui.TubeTheme
import app.materialbox.tube.ui.clock
import app.materialbox.tube.update.UpdateState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.function.BiFunction

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-night-420dpi", application = Application::class)
class ScreensTest {
    @get:Rule val rule = createComposeRule()
    private fun show(name: String, content: @Composable () -> Unit) {
        rule.setContent { TubeTheme { Box(Modifier.background(MaterialTheme.colorScheme.background)) { content() } } }
        rule.waitForIdle()
        System.getenv("MB_SHOTS")?.let { dir -> File(dir, "tube-$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }
    private fun shoot(name: String) { rule.waitForIdle(); System.getenv("MB_SHOTS")?.let { dir -> File(dir, "tube-$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) } } }
    private val some = listOf(Item("a1", title = "How a lighthouse lens is made", about = "Saltwind Workshop • 1.2M views • 3 months ago", badge = "18:24"), Item("b2", title = "Building a small wooden boat from start to finish in one summer", about = "Ivy Lane • 420K views • 1 year ago", badge = "42:10"))

    @Test fun searching() {
        var opened: Channel? = null
        show("search") { Search(SearchState("saltwind", results = some, channels = listOf(Item(channel = "UC1", title = "Saltwind Workshop", about = "@saltwind • 310K subscribers"))), {}, {}, {}, emptyMap(), {}, { opened = it }) }
        rule.onAllNodesWithText("Saltwind Workshop")[0].performClick(); assertEquals("UC1", opened?.id)
    }

    @Test fun following() {
        var opened: Channel? = null
        show("subscriptions") { Subscribed(listOf(Channel("UC1", "Saltwind Workshop"), Channel("UC2", "Ivy Lane"), Channel("UC3", "Paper Harbour")), some, NewsState(), null, emptyMap(), {}, {}, {}, { opened = it }) }
        rule.onAllNodesWithText("Ivy Lane")[0].performClick(); assertEquals("UC2", opened?.id)
    }

    @Test fun pickingWhatToSeeOfTheSubscriptions() {
        var all = false; val kind = androidx.compose.runtime.mutableStateOf(app.materialbox.tube.data.Kind.ALL)
        val names = listOf("Saltwind Workshop", "Ivy Lane", "Paper Harbour", "Copper Kettle", "North Pier", "Slow Bicycle")
        val more = some + Item("s1", title = "A tiny knot", about = "Ivy Lane • 2 hours ago", short = true)
        show("subscriptions-account") { Subscribed(names.mapIndexed { n, t -> Channel("UC$n", t, fresh = n in 1..2) }, more, NewsState(), null, emptyMap(), {}, {}, {}, {}, signedIn = true, kind = kind.value, onKind = { kind.value = it }, onAll = { all = true }) }
        assertEquals(2, rule.onAllNodesWithContentDescription("New").fetchSemanticsNodes().size)
        rule.onNodeWithText("Shorts").assertDoesNotExist(); rule.onNodeWithContentDescription("What to show").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Shorts").performClick(); rule.waitForIdle(); rule.onNodeWithText("A tiny knot").assertIsDisplayed(); rule.onNodeWithText("How a lighthouse lens is made").assertDoesNotExist()
        rule.onNodeWithText("Live").performClick(); rule.waitForIdle(); rule.onNodeWithText("No live videos from your channels right now").assertIsDisplayed()
        // Putting the choices away shows everything again.
        rule.onNodeWithContentDescription("What to show").performClick(); rule.waitForIdle(); assertEquals(app.materialbox.tube.data.Kind.ALL, kind.value); rule.onNode(androidx.compose.ui.test.hasScrollToIndexAction() and androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.HorizontalScrollAxisRange) and androidx.compose.ui.test.hasAnyChild(androidx.compose.ui.test.hasText("Ivy Lane"))).performScrollToIndex(names.size); rule.onNodeWithText("All").performClick(); assertTrue(all)
    }

    /** With Shorts hidden they're gone from both lists, and can't be picked. */
    @Test fun hidesShorts() {
        val more = some + Item("s1", title = "A tiny knot", about = "Ivy Lane • 2 hours ago", short = true); val home = androidx.compose.runtime.mutableStateOf(true)
        show("hides-shorts") { if (home.value) Home(Topic.YOU, StreamState(more.reversed()), emptyMap(), {}, {}, {}, {}, shorts = false) else Subscribed(listOf(Channel("UC1", "Ivy Lane")), more.reversed(), NewsState(), null, emptyMap(), {}, {}, {}, {}, signedIn = true, kind = app.materialbox.tube.data.Kind.SHORTS, shorts = false) }
        rule.onNodeWithText("A tiny knot").assertDoesNotExist(); home.value = false; rule.waitForIdle(); rule.onNodeWithText("A tiny knot").assertDoesNotExist(); rule.onNodeWithText("Shorts").assertDoesNotExist(); rule.onNodeWithText("Live").assertExists()
    }

    @Test fun aBackupIsAskedAboutFirst() {
        val b = app.materialbox.tube.data.Backup(1, channels = listOf(Channel("UC1", "Ivy Lane")), history = some); val found = androidx.compose.runtime.mutableStateOf<app.materialbox.tube.data.Backup?>(null); var restored = false
        show("backup") { Settings(Choices(), {}, CoresState(), false, UpdateState.UpToDate, {}, {}, {}, {}, {}, {}, backup = { app.materialbox.tube.ui.BackupBox(found.value, null, {}, { found.value = b }, { found.value = null }) { restored = true } }) }
        rule.onNodeWithText("Backup").performScrollTo().performClick(); rule.mainClock.advanceTimeBy(1_500); rule.waitForIdle(); shoot("backup-save")
        rule.onNodeWithText("Restore").performScrollTo().performClick(); rule.waitForIdle(); assertFalse(restored); rule.onNodeWithText("1 channel", substring = true).assertExists(); shoot("backup-found")
        rule.onNodeWithText("Restore").performClick(); assertTrue(restored)
    }

    @Test fun wordsOnGlass() {
        show("pill") { val haze = dev.chrisbanes.haze.rememberHazeState(); Box(Modifier.fillMaxWidth().aspectRatio(16f / 9)) {
            Column(Modifier.fillMaxSize().hazeSource(haze)) { listOf(0xFFE8B04A, 0xFFF5F1E6, 0xFF3E7CB1, 0xFFB23A48, 0xFF4F772D, 0xFFF2C14E).forEach { c -> androidx.compose.foundation.layout.Row(Modifier.weight(1f).fillMaxWidth()) { repeat(8) { n -> Box(Modifier.weight(1f).fillMaxSize().background(Color(c).copy(alpha = if (n % 2 == 0) 1f else 0.4f))) } } } }
            app.materialbox.tube.player.Pill("2\u00d7 speed", true, haze, Modifier.align(androidx.compose.ui.Alignment.TopCenter).padding(top = 12.dp))
            app.materialbox.tube.player.FeedbackBubble(app.materialbox.tube.player.GestureFeedback(androidx.compose.material.icons.Icons.Rounded.BrightnessMedium, "60%", 0.6f), haze, Modifier.align(androidx.compose.ui.Alignment.Center))
        } }
        rule.onNodeWithText("2\u00d7 speed").assertIsDisplayed(); rule.onNodeWithText("60%").assertIsDisplayed()
    }

    @Test fun everyChannel() {
        var gone: Channel? = null; val a = Channel("UC" + "a".repeat(22), "Saltwind Workshop"); val b = Channel("UC" + "b".repeat(22), "Ivy Lane")
        show("channels") { app.materialbox.tube.ui.AllChannels(listOf(a, b), setOf(b.id), { gone = it }, {}, {}) }
        rule.onAllNodesWithText("Subscribed")[0].performClick(); assertEquals("By name", b, gone)
    }

    @Test fun nobodyFollowedYet() {
        var asked = false
        show("subscriptions-none") { Subscribed(emptyList(), emptyList(), NewsState(), null, emptyMap(), { asked = true }, {}, {}, {}) }
        rule.onNodeWithText("Open a file").performClick(); assertTrue(asked)
    }

    /** With MB_DUMP, real answers of the core's. */
    @Test fun readsWhatTheCoreGives() {
        val all = java.io.File(System.getenv("MB_DUMP") ?: return).listFiles()!!.filter { it.extension == "json" }; val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        for (f in all) when (f.name.substringBefore('-')) {
            "profile" -> json.decodeFromString(Profile.serializer(), f.readText()).let { println("READ ${f.name} ${it.title} ${it.tabs.map { t -> t.title }} ${it.first?.shelves?.size}") }
            "about" -> println("READ ${f.name} " + json.decodeFromString(ProfileAbout.serializer(), f.readText()).links.size)
            else -> json.decodeFromString(ProfilePage.serializer(), f.readText()).let { p -> println("READ ${f.name} ${p.items.size} ${p.orders.map { it.title to it.on }} next ${p.next != null}"); assertTrue(p.items.all { it.id.isNotEmpty() }) }
        }
        assertTrue(all.isNotEmpty())
    }

    private val saltwind = Channel("UC" + "s".repeat(22), "Saltwind Workshop")
    private val shorts = (1..5).map { Item("sh$it", title = "A tiny knot, part $it", about = "${it}2K views", short = true) }
    private val lists = listOf(Item(playlist = "PL1", title = "Boats from start to finish", about = "24 videos"), Item(playlist = "PL2", title = "Tools", about = "8 videos"))
    private val posts = listOf(Item(title = "", post = Post("p1", "The new workshop is open.\nCome and have a look, there's tea.", "2 days ago", "1.2K", "84", listOf("https://x.test/a.jpg", "https://x.test/b.jpg"))), Item(title = "", post = Post("p2", "What should we build next?", "3 weeks ago", "310", "92", poll = listOf("A rowing boat", "A kite"), votes = "4K votes")))
    private val profile = Profile("Saltwind Workshop", banner = "https://x.test/b.jpg", handle = "@saltwind", subscribers = "310K subscribers", videos = "117 videos", verified = true, description = "We build small boats by the sea.\nNew videos on Fridays.", link = "saltwind.test and 2 more links", more = "m", search = "s",
        tabs = listOf("Home", "Videos", "Shorts", "Playlists", "Posts").map { Profile.Tab(it, it) })
    private val home = ProfilePage(listOf(ProfilePage.Shelf("Videos", some), ProfilePage.Shelf("Shorts", shorts), ProfilePage.Shelf("Created playlists", lists), ProfilePage.Shelf("Posts", posts), ProfilePage.Shelf("Friends", listOf(Item(channel = "UC2", title = "Ivy Lane")))), some.take(1))

    @Test fun aChannel() {
        val s = androidx.compose.runtime.mutableStateOf(ChannelState("UC1", profile, 0, mapOf(0 to TabState(home, false), 1 to TabState(ProfilePage(items = some + (1..6).map { Item("v$it", title = "Boat number $it", about = "${it}K views") }, orders = listOf(ProfilePage.Order("Latest", "l", true), ProfilePage.Order("Popular", "p"))), false),
            2 to TabState(ProfilePage(items = shorts), false), 3 to TabState(ProfilePage(items = lists), false), 4 to TabState(ProfilePage(items = posts), false)), loading = false))
        var followed = false; var order = ""; var list = ""; var asked = false
        show("channel") { ChannelPage(saltwind, s.value, false, emptyMap(), ChannelDo({ followed = true }, onTab = { s.value = s.value.copy(tab = it) }, onOrder = { order = it }, onAbout = { asked = true; s.value = s.value.copy(about = ProfileAbout(profile.description, "Joined Mar 21, 2008", "5M views", "Norway", listOf(ProfileAbout.Link("Our site", "saltwind.test", "https://saltwind.test")))) }, onSeek = { s.value = s.value.copy(sought = it, found = TabState(ProfilePage(items = if (it.isNullOrBlank()) emptyList() else some), false)) }, open = Open(list = { t, id -> list = "$t $id" }))) }
        rule.onNodeWithText("@saltwind · 310K subscribers · 117 videos").assertIsDisplayed(); rule.onNodeWithText("Subscribe").performClick(); assertTrue(followed)
        fun shoot(n: String) { rule.waitForIdle(); System.getenv("MB_SHOTS")?.let { d -> java.io.File(d, "tube-channel-$n.png").outputStream().use { o -> rule.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 90, o) } } }
        for (t in listOf("Videos", "Shorts", "Playlists", "Posts")) { rule.onAllNodesWithText(t)[0].performClick(); shoot(t.lowercase()) }
        rule.onNodeWithText("The new workshop is open.", substring = true).assertExists()
        rule.onAllNodesWithText("Playlists")[0].performClick(); rule.waitForIdle(); rule.onNodeWithText("Tools").performClick(); assertEquals("Tools VLPL2", list)
        rule.onAllNodesWithText("Videos")[0].performClick(); rule.waitForIdle(); rule.onNodeWithText("Popular").performClick(); assertEquals("p", order)
        // Scrolled down, the name and the tabs stay at the top.
        rule.onNode(androidx.compose.ui.test.hasScrollToIndexAction()).performTouchInput { swipeUp(bottom * 0.8f, bottom * 0.2f) }; shoot("scrolled"); rule.onAllNodesWithText("Posts")[0].assertIsDisplayed(); rule.onAllNodesWithText("Saltwind Workshop")[0].assertIsDisplayed()
        rule.onNodeWithContentDescription("Search this channel").performClick(); rule.onNode(androidx.compose.ui.test.hasSetTextAction()).run { performTextInput("lens"); performImeAction() }; rule.waitForIdle(); assertEquals("lens", s.value.sought); shoot("found")
        rule.onNodeWithContentDescription("Back to the channel").performClick(); rule.waitForIdle(); assertEquals(null, s.value.sought)
        rule.onNode(androidx.compose.ui.test.hasScrollToIndexAction()).performScrollToIndex(0); rule.onNodeWithText("We build small boats by the sea.").performClick(); assertTrue(asked); rule.waitForIdle(); rule.onNodeWithText("Our site").assertIsDisplayed()
    }

    @Test fun aBellForAChannel() {
        val rings = androidx.compose.runtime.mutableStateOf(false)
        show("bell") { ChannelPage(saltwind, ChannelState("UC1", profile, 0, mapOf(0 to TabState(home, false)), loading = false), true, emptyMap(), ChannelDo(onBell = { rings.value = !rings.value }), rings.value) }
        rule.onNodeWithContentDescription("Tell me about new videos").performClick(); assertTrue(rings.value); rule.onNodeWithContentDescription("Stop telling me about new videos").assertIsDisplayed(); shoot("bell")
    }

    /** DeArrow's title is on the page, and YouTube's own stays in the details. */
    @Test fun whatViewersAdd() {
        val http = OkHttpClient.Builder().addInterceptor { c -> okhttp3.Response.Builder().request(c.request()).protocol(okhttp3.Protocol.HTTP_1_1).code(200).message("").body("""{"a1":{"titles":[{"title":"Lighthouse lenses are ground by hand","votes":2}]}}""".toResponseBody()).build() }.build()
        val from = app.materialbox.tube.data.Community(http, java.nio.file.Files.createTempDirectory("tube").toFile(), kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default)); val s = state.copy(dislikes = "1.3K")
        show("dearrow") { androidx.compose.runtime.CompositionLocalProvider(app.materialbox.tube.ui.LocalArrow provides app.materialbox.tube.ui.Arrow(from, true, true)) { Column { Player(s, true, Modifier.fillMaxWidth().aspectRatio(16f / 9)); WatchPage(s, emptyMap(), {}, {}, {}, {}, following = true, onLike = {}) } } }
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Lighthouse lenses are ground by hand").fetchSemanticsNodes().isNotEmpty() }; rule.onNodeWithContentDescription("1.3K dislikes").assertIsDisplayed(); shoot("dearrow")
    }

    /** A phone's connection picks the size, and Settings has one for each. */
    @Test fun aSizeForEachConnection() {
        val c = androidx.compose.runtime.mutableStateOf(Choices())
        show("settings-new") { Settings(c.value, { c.value = c.value.it() }, CoresState(), false, UpdateState.UpToDate, {}, {}, {}, {}, {}, {}) }
        rule.onNodeWithText("1080p on Wi-Fi, 720p on mobile data").assertIsDisplayed(); rule.onNodeWithText("Picture size on mobile data").assertDoesNotExist()
        rule.onNodeWithText("Picture size").performClick(); rule.waitForIdle(); rule.onNodeWithText("Picture size on mobile data").assertIsDisplayed(); rule.onNodeWithText("360p").performClick(); assertEquals(360, c.value.mobile); assertEquals(1080, c.value.quality)
        rule.onNodeWithText("1080p on Wi-Fi, 360p on mobile data").assertIsDisplayed(); shoot("settings-size")
        rule.onNodeWithText("Picture size").performClick(); rule.waitForIdle(); rule.onNodeWithText("360p").assertDoesNotExist()
        rule.onNodeWithText("DeArrow and dislikes").performClick(); rule.waitForIdle(); rule.onNodeWithText("Dislikes").performClick(); assertFalse(c.value.dislikes); rule.onNodeWithText("DeArrow").assertExists(); shoot("settings-dearrow")
        // The last one opens below the screen's edge, so the page moves up.
        rule.onNodeWithText("Thanks to").performScrollTo().performClick(); rule.mainClock.advanceTimeBy(1_500); rule.waitForIdle(); rule.onNodeWithText("SmartTube by yuliskov", substring = true).assertIsDisplayed(); shoot("settings-last")
    }

    @Test fun startingOnHome() {
        var opened: Item? = null; var topic = Topic.YOU
        show("home") { Home(Topic.YOU, StreamState(some), mapOf("b2" to Prefs.Place(3, 10, 0)), { topic = it }, {}, {}, { opened = it }) }
        rule.onNodeWithText("How a lighthouse lens is made").performClick(); assertEquals("a1", opened?.video)
        rule.onNodeWithContentDescription("Topics").performClick(); rule.waitForIdle(); rule.onNodeWithText("Sports").performClick(); assertEquals(Topic.SPORTS, topic)
    }

    @Test fun trouble() {
        var again = ""
        show("trouble") { Search(SearchState("boat", trouble = "Can't reach YouTube. Check your connection."), {}, { again = it }, {}, emptyMap(), {}, {}) }
        rule.onNodeWithText("Try again").performClick(); assertEquals("boat", again)
    }

    private val state = PlayState(
        some[0], about = About("How a lighthouse lens is made", "Saltwind Workshop", description = "Two hundred pieces of glass, one lamp. We follow the whole thing from sand to light, with the people who still know how.", views = "1.2M views", published = "3 months ago", likes = "48K", subscribers = "310K subscribers", next = listOf(Group(items = some.reversed())),
            chapters = listOf(Chapter("Sand", 0), Chapter("Grinding the prisms", 240_000), Chapter("Up the tower", 800_000))),
        playing = true, lengthMs = 1_104_000, segments = listOf(Segment(500_000, 560_000, "sponsor")), offer = Offer(listOf(2160, 1080, 720), listOf(Voice("en", "English", true)), showing = 1080), next = some[1],
    )

    @Test @Config(qualifiers = "w891dp-h411dp-land-night") fun upNextIsGlassOverThePicture() = show("upnext") {
        val haze = rememberHazeState()
        val motion = app.materialbox.tube.player.rememberPlayerMotion(app.materialbox.tube.player.PlayerMode.FULL, androidx.compose.runtime.remember { app.materialbox.tube.player.PlayerUi() }, false, false)
        androidx.compose.runtime.LaunchedEffect(Unit) { motion.reveal.snapTo(1f) }
        Box(Modifier.fillMaxSize()) {
            // Hard stripes, so it shows whether they are blurred.
            Box(Modifier.fillMaxSize().hazeSource(haze).background(Brush.linearGradient(0f to Color(0xFF1B4B6B), 0.5f to Color(0xFF1B4B6B), 0.5f to Color(0xFFD9835B), 1f to Color(0xFFD9835B), start = androidx.compose.ui.geometry.Offset.Zero, end = androidx.compose.ui.geometry.Offset(90f, 60f), tileMode = androidx.compose.ui.graphics.TileMode.Repeated)))
            app.materialbox.tube.player.NextOverlay(motion, haze, some, emptyMap()) {}
        }
    }

    @Composable private fun Player(s: PlayState, compact: Boolean, modifier: Modifier) {
        val haze = rememberHazeState()
        Box(modifier) {
            Box(Modifier.fillMaxSize().hazeSource(haze).background(Brush.linearGradient(listOf(Color(0xFF1B4B6B), Color(0xFFD9835B), Color(0xFF2A1B3D)))))
            Controls(s, 312_000, compact, true, true, Doing({}, {}, {}, {}, {}, {}, {}))
            SkipButton(Segment(0, 1, "sponsor"), !compact, haze, {}, {}, Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = if (compact) 92.dp else 168.dp))
        }
    }

    @Test fun watching() {
        val sheets = ArrayList<app.materialbox.tube.player.Sheet>()
        show("watch") { Column { Player(state, true, Modifier.fillMaxWidth().aspectRatio(16f / 9)); WatchPage(state, emptyMap(), sheets::add, {}, {}, {}, following = false) } }
        rule.onAllNodesWithText("Saltwind Workshop")[0].assertIsDisplayed(); rule.onNodeWithText("Skip the sponsor").assertIsDisplayed()
        rule.onNodeWithText("\u00b7 Grinding the prisms").assertIsDisplayed(); rule.onNodeWithText("more").performClick(); rule.onNodeWithContentDescription("More").performClick(); assertEquals(listOf(app.materialbox.tube.player.Sheet.ABOUT, app.materialbox.tube.player.Sheet.MORE), sheets)
    }

    /** Waiting has to run the main thread too: that's where the comments arrive. */
    @Test fun readingComments() {
        val youtube = YouTube { app.materialbox.tube.core.Core(app.materialbox.tube.core.CoreInfo(1, 2, "", "", ""), BiFunction { _, a -> if ("replies" in a) """{"ok":{"items":[{"id":"r","author":"@saltwind","text":"Thank you!","date":"1 day ago"}]}}""" else """{"ok":{"items":[{"id":"1","author":"@ivylane","text":"I could watch this all day.\nThe part with the prisms is wonderful.","date":"2 days ago","likes":"1.4K","replies":"12 replies","list":"replies"},{"id":"2","author":"@northpier","text":"We have one of these in our town.","date":"3 days ago","likes":"0"}]}}""" }) }
        val comments = app.materialbox.tube.data.Comments(youtube, kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main), "k"); val open = androidx.compose.runtime.mutableStateOf(false)
        show("comments-closed") { Column { Player(state, true, Modifier.fillMaxWidth().aspectRatio(16f / 9)); WatchPage(state, emptyMap(), {}, {}, {}, {}, following = true, onLike = {}, comments = comments, reading = open.value, onRead = { open.value = it }) } }
        rule.waitUntil(5_000) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); comments.state.value.comments.size == 2 }; shoot("comments-closed"); rule.onNodeWithText("Up next").assertIsDisplayed()
        rule.onNodeWithText("Comments").performClick(); rule.waitForIdle(); rule.onNodeWithText("Up next").assertDoesNotExist(); rule.onNodeWithText("We have one of these in our town.").assertIsDisplayed()
        rule.onNodeWithText("12 replies").performClick(); rule.waitUntil(5_000) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); rule.onAllNodesWithText("Thank you!").fetchSemanticsNodes().isNotEmpty() }; shoot("comments-open")
        rule.onNodeWithText("How a lighthouse lens is made").assertIsDisplayed()
        rule.onNodeWithText("Comments").performClick(); rule.waitForIdle(); rule.onNodeWithText("Up next").assertIsDisplayed()
    }

    /** A sheet of 25 little pictures, all different, in a file. */
    private fun sheet(n: Int): String {
        val file = File(org.robolectric.RuntimeEnvironment.getApplication().cacheDir, "sheet$n.png"); val b = Bitmap.createBitmap(800, 450, Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(b)
        val art = System.getenv("MB_ART")?.let { File(it).listFiles()?.filter { f -> f.extension == "jpg" }?.sortedBy { f -> f.name } }.orEmpty()
        for (i in 0 until 25) {
            val to = android.graphics.Rect(i % 5 * 160, i / 5 * 90, i % 5 * 160 + 160, i / 5 * 90 + 90)
            val picture = art.getOrNull((n * 25 + i) % art.size.coerceAtLeast(1))?.let { android.graphics.BitmapFactory.decodeFile(it.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 }) }
            if (picture != null) c.drawBitmap(picture, null, to, null) else c.drawRect(to, android.graphics.Paint().apply { color = android.graphics.Color.HSVToColor(floatArrayOf(i * 14f, 0.5f, 0.8f)) })
        }
        file.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; return file.toURI().toString()
    }

    private fun slides(name: String, compact: Boolean) {
        val sought = ArrayList<Long>(); val sheets = ArrayList<app.materialbox.tube.player.Sheet>(); var sliding = false
        val s = state.copy(video = Video("a1", play = Video.Play("file"), previews = Previews(10_000, 160, 90, 5, 5, (0..4).map(::sheet))))
        rule.setContent { TubeTheme { Box(if (compact) Modifier.fillMaxWidth().aspectRatio(16f / 9) else Modifier.fillMaxSize()) {
            coil3.compose.AsyncImage(System.getenv("MB_ART")?.let { File(it, "106.jpg") }, null, Modifier.fillMaxSize().background(Color(0xFF1B4B6B)), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            Controls(s, 312_000, compact, true, true, Doing({}, {}, {}, {}, {}, sought::add, sheets::add) { sliding = it })
        } } }
        fun settle() = repeat(20) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); rule.mainClock.advanceTimeBy(50); rule.waitForIdle(); Thread.sleep(20) }
        settle(); shoot(name)
        val line = rule.onNodeWithContentDescription("Position")
        line.performTouchInput { down(Offset(width * 0.3f, height / 2f)); moveTo(Offset(width * 0.4f, height / 2f)); moveTo(Offset(width * 0.5f, height / 2f)) }
        settle(); shoot("$name-sliding"); assertTrue(sliding); assertTrue("Only when it lets go", sought.isEmpty())
        rule.onNodeWithText("9:12 \u00b7 Grinding the prisms").assertIsDisplayed()
        line.performTouchInput { up() }; settle(); assertFalse(sliding); assertEquals(552_000f, sought.single().toFloat(), 2_000f)
        rule.onNodeWithText("9:12 \u00b7 Grinding the prisms").assertDoesNotExist()
        if (compact) return
        // Another chapter's name goes there, the one that's playing shows them all.
        rule.onNodeWithText("Up the tower").performClick(); assertEquals(800_000L, sought.last())
        rule.onNodeWithText("Grinding the prisms").performClick(); assertEquals(listOf(app.materialbox.tube.player.Sheet.CHAPTERS), sheets)
    }
    @Test fun slidingShowsWhereItLands() = slides("line", true)
    @Test @Config(qualifiers = "w891dp-h411dp-land-night-420dpi") fun slidingShowsWhereItLandsInFullscreen() = slides("full-line", false)
    @Test fun aLineIsCutIntoItsChapters() {
        assertEquals(listOf(0f..1f), pieces(emptyList(), 100)); assertEquals(listOf(0f..0.5f, 0.5f..1f), pieces(listOf(Chapter("a", 0), Chapter("b", 50)), 100))
        assertEquals("One that starts later, twice and past the end", listOf(0f..0.2f, 0.2f..1f), pieces(listOf(Chapter("a", 20), Chapter("a", 20), Chapter("b", 130)), 100))
    }

    @Test @Config(qualifiers = "w891dp-h411dp-land-night-420dpi") fun fullscreen() { show("full") { Player(state, false, Modifier.fillMaxSize()) }; rule.onNodeWithContentDescription("Leave fullscreen").assertIsDisplayed() }

    @Test fun whatComesNext() {
        var stayed = false
        show("next") { WatchPage(state.copy(countdown = 4), emptyMap(), {}, {}, {}, { stayed = true }) }
        rule.onNodeWithText("Play in 4").assertIsDisplayed(); rule.onNodeWithText("Cancel").performClick(); assertTrue(stayed)
    }

    @Test fun theDetails() {
        show("details") { androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) { app.materialbox.tube.player.Details(state.about!!.copy(published = "Published on Aug 20, 2026"), "") } }
        rule.onNodeWithText("Two hundred pieces", substring = true).assertIsDisplayed(); rule.onNodeWithText("1.2M").assertIsDisplayed(); rule.onNodeWithText("Aug 20, 2026").assertIsDisplayed()
    }

    @Test fun agesAreShort() {
        fun age(text: String, day: String): String? { val now = java.time.Instant.parse(day + "T12:00:00Z").toEpochMilli(); return About("", published = text).age(now) }
        assertEquals("4mo ago", age("Published on Aug 20, 2026", "2026-12-26")); assertEquals("today", age("Dec 26, 2026", "2026-12-26")); assertEquals("3d ago", age("3 days ago", "2026-12-26")); assertEquals("2y ago", age("Dec 1, 2024", "2026-12-26"))
    }

    @Test fun choosing() {
        var picked = ""
        show("choices") { Choices("Quality", listOf(Choice("Auto", true, "Follows your connection") {}, Choice("4K", false) { picked = "4K" }, Choice("1080p", false) {})) {} }
        rule.onNodeWithText("4K").performClick(); assertEquals("4K", picked)
    }

    @Test fun small() {
        var skipped = false
        show("mini") { Box(Modifier.padding(12.dp).fillMaxWidth().height(64.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh)) { MiniBar(state, 312_000, 1f, 96.dp, {}, { skipped = true }) {} } }
        rule.onNodeWithText("14 min left · Saltwind Workshop").assertIsDisplayed(); rule.onNodeWithContentDescription("Next").performClick(); assertTrue(skipped)
    }

    @Test fun aNewCoreIsReady() {
        var restarted = false
        show("settings") { Settings(Choices(), {}, CoresState(CoreInfo(26122522, 2, "4e0f0f4037", "2026-12-21", "v8"), next = "SmartTube from 2026-12-24", checkedAt = System.currentTimeMillis() - 7_200_000), true, UpdateState.UpToDate, {}, {}, {}, { restarted = true }, {}, {}) }
        rule.onNodeWithText("A new core is ready").performScrollTo().performClick(); rule.waitForIdle(); shoot("settings-core"); rule.onNodeWithText("Restart now").performScrollTo().performClick(); assertTrue(restarted)
    }

    @Test fun whatTheCoreSays() = runTest {
        fun youtube(answer: String) = YouTube { Core(CoreInfo(1, 1, "", "", ""), BiFunction { _, _ -> answer }) }
        val g = youtube("""{"ok":[{"title":"Results","items":[{"video":"a","title":"T","about":null,"watched":-1,"new":7}],"list":"3"}]}""").search("x")
        assertEquals("a", g.single().items.single().video); assertEquals("3", g.single().list)
        val e = runCatching { youtube("""{"error":{"kind":"offline","message":"x"}}""").video("a") }.exceptionOrNull()!!
        assertEquals("Can't reach YouTube. Check your connection.", trouble(e))
        assertEquals("broken", (runCatching { youtube("""{"ok":{"nothing":1}}""").video("a") }.exceptionOrNull() as CoreTrouble).kind)
        assertEquals("1:02:03", clock(3_723_000)); assertEquals("0:09", clock(9_000))
    }

    @Test fun downloads() {
        var paused = ""
        val all = listOf(app.materialbox.tube.data.Download(some[0], 1080, bytes = 240_000_000), app.materialbox.tube.data.Download(some[1], 720, bytes = 90_000_000), app.materialbox.tube.data.Download(some[0].copy(video = "c3"), 720, trouble = "The connection was lost"), app.materialbox.tube.data.Download(some[1].copy(video = "d4"), 1440, bytes = 1_300_000_000, done = true))
        show("downloads") { app.materialbox.tube.ui.DownloadList(all.reversed(), mapOf("a1" to 100_800_000), false, emptyMap(), {}, {}, {}, free = 40_000_000_000) { paused = it.id } }
        rule.onNodeWithText("42% of 240 MB").assertExists(); rule.onNodeWithText("Waiting its turn").assertExists(); rule.onNodeWithText("The connection was lost").assertExists(); rule.onNodeWithText("1440p \u00b7 1.3 GB", substring = true).assertExists()
        rule.onNodeWithText("1.3 GB").assertExists(); rule.onNodeWithText("40.0 GB free").assertExists(); rule.onAllNodesWithContentDescription("Pause How a lighthouse lens is made")[0].performClick(); assertEquals("a1", paused)
    }

    /** Black in the dark, but never in the light. */
    @Test fun pureBlackIsBlack() {
        val look = androidx.compose.runtime.mutableStateOf(app.materialbox.tube.data.Look.SYSTEM); var back = Color.Red
        rule.setContent { TubeTheme(look.value, pureBlack = true) { back = MaterialTheme.colorScheme.background; Box(Modifier.background(back)) { Settings(Choices(look = look.value, black = true), {}, CoresState(), false, UpdateState.UpToDate, {}, {}, {}, {}, {}, {}, 3) {} } } }
        rule.onNodeWithText("Appearance").performScrollTo().performClick(); rule.mainClock.advanceTimeBy(1_500); rule.waitForIdle(); shoot("settings-black"); assertEquals(Color.Black, back); rule.onNodeWithText("Pure black").assertIsDisplayed()
        look.value = app.materialbox.tube.data.Look.LIGHT; rule.waitForIdle(); assertTrue(back != Color.Black); rule.onNodeWithText("Used with the dark theme").assertIsDisplayed()
        look.value = app.materialbox.tube.data.Look.DARK; rule.waitForIdle(); assertEquals(Color.Black, back)
    }

    /** Only what to watch next moves under the finger. */
    @Test fun commentsStayPut() {
        val youtube = YouTube { app.materialbox.tube.core.Core(app.materialbox.tube.core.CoreInfo(1, 2, "", "", ""), BiFunction { _, _ -> """{"ok":{"items":[{"id":"1","author":"@ivylane","text":"I could watch this all day."}]}}""" }) }
        val comments = app.materialbox.tube.data.Comments(youtube, kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main), "k")
        val more = state.copy(about = state.about!!.copy(next = listOf(Group(items = (1..9).map { Item("v$it", title = "Boat number $it") }))))
        rule.setContent { TubeTheme(pureBlack = true) { Column(Modifier.background(MaterialTheme.colorScheme.background)) { Player(more, true, Modifier.fillMaxWidth().aspectRatio(16f / 9)); WatchPage(more, emptyMap(), {}, {}, {}, {}, following = false, comments = comments) } } }
        rule.onNodeWithText("Comments").assertIsDisplayed()
        rule.onNodeWithText("Up next").performTouchInput { swipeUp(startY = centerY, endY = centerY - 900f, durationMillis = 400) }
        rule.waitForIdle(); shoot("watch-black"); rule.onNodeWithText("Up next").assertDoesNotExist(); rule.onNodeWithText("Comments").assertIsDisplayed(); rule.onNodeWithText("Subscribe").assertIsDisplayed()
    }

    @Test fun picturesGoOnBehindTheHeader() {
        val colours = listOf(0xFFE0A030, 0xFF2E9E8F, 0xFFD0506A, 0xFFF2F2F2, 0xFF3F6FD8).map { androidx.compose.ui.graphics.Color(it) }
        show("glass") {
            app.materialbox.tube.ui.GlassPage({ androidx.compose.material3.Text("MB Tube", androidx.compose.ui.Modifier.padding(16.dp), style = androidx.compose.material3.MaterialTheme.typography.headlineLarge); androidx.compose.material3.Text("For you", androidx.compose.ui.Modifier.padding(16.dp)) }) {
                // Scrolled a little, so the first one goes past the top of the screen.
                androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.offset(y = (-50).dp)) { for (c in colours) androidx.compose.foundation.layout.Row { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.padding(start = 16.dp, top = 12.dp).size(200.dp, 70.dp).background(c)); androidx.compose.material3.Text("A title behind it", androidx.compose.ui.Modifier.padding(16.dp)) } }
            }
        }
        rule.onNodeWithText("For you").assertIsDisplayed()
    }
}
