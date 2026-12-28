package app.materialbox.tube

import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import app.materialbox.tube.core.Core
import app.materialbox.tube.core.CoreInfo
import app.materialbox.tube.data.About
import app.materialbox.tube.data.Channel
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Look
import app.materialbox.tube.data.Prefs
import app.materialbox.tube.data.Save
import app.materialbox.tube.data.Subscriptions
import app.materialbox.tube.data.Video
import app.materialbox.tube.data.YouTube
import app.materialbox.tube.data.restore
import app.materialbox.tube.player.Sleep
import app.materialbox.tube.player.video
import app.materialbox.tube.ui.AppRoot
import app.materialbox.tube.ui.Home
import app.materialbox.tube.ui.LocalAppContainer
import app.materialbox.tube.ui.Search
import app.materialbox.tube.ui.Subscribed
import app.materialbox.tube.ui.TubeTheme
import app.materialbox.tube.ui.You
import java.util.function.BiFunction
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The whole app, with made-up answers from YouTube. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-night-420dpi")
class AppTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val container get() = (rule.activity.application as TubeApp).container
    private val id = "UC" + "a".repeat(22)

    @Volatile private var entered = false
    @Volatile private var pages = 0
    private val told = ArrayList<String>()

    @Before fun start() {
        fun v(n: String) = """{"video":"$n","channel":"$id","title":"Video $n","about":"Ivy Lane • 1.2M • 9d ago"}"""
        // Nothing here asks the real services.
        container.prefs.change { copy(titles = false, pictures = false, dislikes = false) }
        container.core = { Core(CoreInfo(1, 2, "", "", ""), BiFunction { call, asked ->
            when (call) {
                "signIn" -> """{"ok":{"code":"QRS TUV WXY"}}"""
                "signing" -> """{"ok":{"waiting":${!entered},"accounts":[${if (entered) """{"name":"Alex","about":"@alex","on":true}""" else ""}]}}"""
                "recommended" -> """{"ok":{"items":[${v("for Alex")}]}}"""; "history" -> """{"ok":{"items":[${v("seen before")}]}}"""
                "playlists" -> """{"ok":{"items":[{"channel":"VLWL","title":"Watch later"}]}}"""; "playlist" -> """{"ok":[{"items":[${v("kept")}]}]}"""
                "saves" -> """{"ok":[{"id":"WL","title":"Watch later","on":false}]}"""
                "like", "save" -> { synchronized(told) { told += "$call $asked" }; """{"ok":true}""" }
                "topic" -> """{"ok":[{"title":"Top","items":[${v("popular " + asked.substringAfter(":\"").substringBefore('"'))}]}]}"""
                "search" -> """{"ok":[{"title":"Results","items":[{"channel":"$id","title":"Ivy Lane","about":"@ivy • 420K subscribers"},${v("found")}]}]}"""
                "channel" -> """{"ok":[{"title":"Videos","items":[${v("hers")}]},{"title":"Posts","items":[]}]}"""
                "feed" -> """{"ok":{"items":[${v("newest").dropLast(1)},"published":${System.currentTimeMillis() - 7_200_000}}]}}"""
                "about" -> """{"ok":{"title":"About it","author":"Ivy Lane","chapters":[{"title":"Opening","startMs":0},{"title":"The middle","startMs":60000}]}}"""
                "shorts" -> """{"ok":{"items":[{"video":"short${++pages}","title":"","short":true},{"video":"short${++pages}","title":"","short":true}],"list":"more"}}"""
                "channelAt" -> """{"ok":{"id":"$id"}}"""
                "tags" -> """{"ok":[]}"""
                else -> """{"error":{"kind":"offline","message":"x"}}"""
            }
        }) }
    }

    @org.junit.After fun stop() = rule.runOnUiThread { container.playing.close() }

    private fun wait(text: String) = rule.waitUntilAtLeastOneExists(hasText(text), 5_000)
    private fun waitFor(says: String) = rule.waitUntilAtLeastOneExists(hasContentDescription(says), 5_000)

    @Test fun theBarMakesRoomWhileScrolling() {
        rule.setContent { CompositionLocalProvider(LocalAppContainer provides container) { TubeTheme { AppRoot() } } }
        wait("Video popular news"); rule.onNodeWithText("Video popular news").performClick(); waitFor("More")
        rule.onAllNodes(hasContentDescription("Minimise"))[0].performClick(); rule.waitUntilAtLeastOneExists(hasContentDescription("Close player"), 5_000); shoot("bar")
        val list = rule.onAllNodes(androidx.compose.ui.test.hasScrollToIndexAction()).onLast()
        list.performTouchInput { swipeUp(bottom * 0.7f, bottom * 0.3f) }; rule.waitUntilAtLeastOneExists(hasContentDescription("Show tabs"), 5_000)
        // Between the two buttons there's only room for play.
        shoot("bar-small"); assertTrue(rule.onAllNodes(hasContentDescription("Close player")).fetchSemanticsNodes().isEmpty())
        rule.onNodeWithContentDescription("Show tabs").performClick(); rule.waitUntilDoesNotExist(hasContentDescription("Show tabs"), 5_000); rule.onNodeWithContentDescription("Subscriptions").assertExists()
        list.performTouchInput { swipeUp(bottom * 0.7f, bottom * 0.3f) }; rule.waitUntilAtLeastOneExists(hasContentDescription("Show tabs"), 5_000)
        list.performTouchInput { swipeDown(bottom * 0.3f, bottom * 0.5f) }; rule.waitUntilDoesNotExist(hasContentDescription("Show tabs"), 5_000)
    }

    /** After the app was closed, its last video is over the tabs. */
    @Test fun theLastVideoWaitsOverTheTabs() {
        rule.runOnUiThread { container.prefs.reached("popular", 200_000, 600_000); container.playing.open(Item("popular", title = "Building a small boat", about = "Saltwind Workshop")); container.playing.leave() }
        rule.setContent { CompositionLocalProvider(LocalAppContainer provides container) { TubeTheme { AppRoot() } } }
        wait("Building a small boat"); rule.onNodeWithContentDescription("Close player").assertExists(); assertTrue(container.playing.waiting); shoot("waiting")
        rule.onNodeWithContentDescription("Close player").performClick(); rule.waitUntilDoesNotExist(hasText("Building a small boat"), 5_000)
    }

    /** Watched on another device and then, further down, here today. */
    @Test fun aHistoryFromTwoDevicesOpens() {
        val mixed = listOf(Item("elsewhere", title = "Watched on the TV"), Item("here", title = "Watched here", seen = System.currentTimeMillis()))
        rule.setContent { CompositionLocalProvider(LocalAppContainer provides container) { TubeTheme { app.materialbox.tube.ui.History(app.materialbox.tube.ui.StreamState(mixed), emptyMap(), {}, {}, {}, {}) } } }
        wait("Watched on the TV"); wait("Watched here"); rule.onAllNodesWithText("Today").fetchSemanticsNodes().let { assertEquals(1, it.size) }
    }

    /** Never far enough to have a place, and without a picture or a maker. */
    @Test fun aVideoWithoutALengthWaitsToo() {
        rule.runOnUiThread { container.playing.open(Item("bare", title = "Only a title")); container.playing.leave() }
        rule.setContent { CompositionLocalProvider(LocalAppContainer provides container) { TubeTheme { AppRoot() } } }
        wait("Only a title"); rule.waitForIdle(); shoot("waiting-bare"); rule.onNodeWithContentDescription("Close player").assertExists()
    }

    @Test fun choosesInASheet() {
        rule.setContent { CompositionLocalProvider(LocalAppContainer provides container) { TubeTheme { AppRoot() } } }
        wait("Video popular news"); rule.onNodeWithText("Video popular news").performClick()
        waitFor("More"); rule.onNodeWithContentDescription("More").performClick(); wait("Chapters"); rule.onNodeWithText("Chapters").performClick(); wait("The middle"); rule.waitForIdle()
        System.getenv("MB_SHOTS")?.let { dir -> java.io.File(dir, "tube-sheet.png").outputStream().use { o -> rule.onNode(androidx.compose.ui.test.isDialog()).captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 90, o) } }
        rule.onNodeWithText("The middle").performClick(); rule.waitUntilDoesNotExist(hasText("The middle"), 5_000)
    }

    @Test fun findsAChannelAndFollowsIt() {
        rule.setContent { CompositionLocalProvider(LocalAppContainer provides container) { TubeTheme { AppRoot() } } }
        wait("Video popular news")
        rule.onNodeWithContentDescription("Subscriptions").performClick(); wait("Follow channels without an account")
        rule.onNodeWithContentDescription("Search").performClick()
        rule.onNode(hasSetTextAction()).run { performTextInput("ivy"); performImeAction() }
        wait("@ivy · 420K subscribers"); rule.onNodeWithText("Ivy Lane").performClick()
        wait("Video hers"); wait("Subscribe"); rule.onNodeWithText("Subscribe").performClick(); wait("Subscribed")
        assertEquals(listOf(id), container.subscriptions.all.value.map(Channel::id))
        rule.onNodeWithContentDescription("Subscriptions").performClick(); wait("Video newest"); wait("Ivy Lane · 1.2M views · 2 hours ago")
        rule.onNodeWithContentDescription("Subscriptions").assertIsSelected()
        System.getenv("MB_SHOTS")?.let { dir -> java.io.File(dir, "tube-app.png").outputStream().use { o -> rule.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o) } }
        // The tab keeps the channel's page; going back leads home.
        rule.onNodeWithContentDescription("Home").performClick(); wait("Video popular news")
        rule.onNodeWithContentDescription("Topics").performClick(); wait("Sports"); rule.onNodeWithText("Sports").performClick(); wait("Video popular sports"); rule.onNodeWithContentDescription("You").performClick(); waitFor("Settings"); rule.onNodeWithContentDescription("Settings").performClick(); wait("SponsorBlock")
        assertTrue(rule.onAllNodes(hasContentDescription("Search")).fetchSemanticsNodes().isEmpty())
    }

    private fun shoot(name: String) { rule.waitForIdle(); System.getenv("MB_SHOTS")?.let { dir -> java.io.File(dir, "tube-$name.png").outputStream().use { o -> rule.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o) } } }

    /** The page follows the finger to the side, and the one before is under it. */
    @Test fun swipingBackSlidesThePageAway() {
        val back = androidx.navigationevent.DirectNavigationEventInput(); val edge = androidx.navigationevent.NavigationEvent.EDGE_RIGHT
        rule.setContent { val d = androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner.current!!.navigationEventDispatcher; androidx.compose.runtime.LaunchedEffect(Unit) { d.addInput(back) }
            CompositionLocalProvider(LocalAppContainer provides container) { TubeTheme(pureBlack = true) { AppRoot() } } }
        wait("Video popular news")
        fun half(name: String, go: () -> Unit, there: String, under: String = "Video popular news", tab: String = "Home") {
            go(); wait(there); rule.waitForIdle()
            rule.runOnUiThread { back.backStarted(androidx.navigationevent.NavigationEvent(edge, 0f)) }; rule.waitForIdle()
            rule.runOnUiThread { back.backProgressed(androidx.navigationevent.NavigationEvent(edge, 0.5f)) }; rule.waitForIdle(); shoot(name)
            rule.onNodeWithText(under).assertExists(); rule.onNodeWithText(there).assertExists()
            rule.runOnUiThread { back.backCompleted() }; rule.waitForIdle(); rule.waitUntilDoesNotExist(hasText(there), 5_000); rule.onNodeWithContentDescription(tab).assertIsSelected()
        }
        half("back-you", { rule.onNodeWithContentDescription("You").performClick() }, "Sign in to YouTube")
        rule.onNodeWithContentDescription("You").performClick(); waitFor("Settings"); half("back-settings", { rule.onNodeWithContentDescription("Settings").performClick() }, "SponsorBlock", "Sign in to YouTube", "You")
    }

    /** Without Shorts there's no tab for them, the tabs after it still work, and a link to one plays like any video. */
    /** The whole way through Settings, with a server in this test. */
    @Test fun syncsThroughAServer() {
        val server = FakeSync(); val http = okhttp3.OkHttpClient()
        fun post(path: String, body: String, token: String = "") = http.newCall(okhttp3.Request.Builder().url(server.url + path).header("Authorization", "Bearer $token").method("POST", okhttp3.RequestBody.create(null, body)).build()).execute().use { it.body.string() }
        try {
            rule.runOnUiThread { container.history.change { listOf(Item("kept", title = "Video kept", seen = 5)) } }
            rule.setContent { CompositionLocalProvider(LocalAppContainer provides container) { TubeTheme { AppRoot() } } }; waitFor("You")
            rule.onNodeWithContentDescription("You").performClick(); waitFor("Settings"); rule.onNodeWithContentDescription("Settings").performClick(); wait("Sync")
            rule.onNodeWithText("Sync").performScrollTo().performClick(); wait("Get a code"); shoot("sync-out")
            rule.onNodeWithText("Your server's address").performTextInput(server.url); rule.onNodeWithText("Get a code").performScrollTo().performClick(); wait("Open the page"); shoot("sync-code")
            val code = server.waitingCode(); val token = Regex("\"token\":\"([^\"]+)").find(post("/api/recovery", """{"code":"${FakeSync.CODE}"}"""))!!.groupValues[1]; post("/api/pair/approve", """{"code":"$code"}""", token)
            rule.waitUntil(15_000) { container.sync.state.value.signedIn }; rule.waitForIdle(); shoot("sync-profiles")
            if (container.sync.state.value.profile == null) { val name = kotlinx.coroutines.runBlocking { container.sync.profiles() }.first { !it.locked }.name; wait(name); rule.onNodeWithText(name).performScrollTo().performClick() }
            wait("Sync now"); rule.waitUntil(10_000) { container.sync.state.value.last > 0 }; wait("Synced just now"); shoot("sync-in"); assertFalse("Video kept" in server.seenText)
            rule.onNodeWithText("Add a device").performScrollTo().performClick(); wait("The other one shows a code"); shoot("sync-add")
        } finally { kotlinx.coroutines.runBlocking { container.sync.signOut() }; server.close() }
    }

    @Test fun withoutShorts() {
        container.prefs.change { copy(shorts = false) }
        rule.setContent { CompositionLocalProvider(LocalAppContainer provides container) { TubeTheme { AppRoot() } } }
        wait("Video popular news"); rule.onNodeWithContentDescription("Shorts").assertDoesNotExist(); shoot("no-shorts")
        rule.onNodeWithContentDescription("Subscriptions").performClick(); wait("Follow channels without an account"); rule.onNodeWithContentDescription("Subscriptions").assertIsSelected()
        rule.onNodeWithContentDescription("You").performClick(); wait("Sign in to YouTube"); rule.onNodeWithContentDescription("You").assertIsSelected()
        rule.runOnUiThread { container.link.value = "https://www.youtube.com/shorts/abcdefghijk" }; rule.waitUntil(5_000) { container.playing.state.value.item?.video == "abcdefghijk" }
        rule.runOnUiThread { container.playing.close(); container.prefs.change { copy(shorts = true) } }; rule.waitForIdle(); rule.onNodeWithContentDescription("Shorts").assertExists()
    }

    /** Everything that's only on the phone comes back from a backup, next to what's there. */
    @Test fun backsUpAndRestores() {
        val other = "UC" + "b".repeat(22); val c = container
        fun v(n: String) = Item(n, title = "Video $n")
        c.prefs.change { copy(quality = 1440, black = true, shorts = false, notify = app.materialbox.tube.data.Notify.ALL) }; c.speeds.change { mapOf(id to 1.5f) }; c.newVideos.ring(id, true)
        c.history.change { listOf(v("one"), v("two")) }; c.prefs.addPlaces(mapOf("one" to Prefs.Place(60_000, 600_000, 5))); c.subscriptions.add(listOf(Channel(id, "Ivy Lane"))); c.shorts.addLiked(listOf("s1"))
        val text = app.materialbox.tube.data.Backup.of(c).text()
        // Another phone, with a few things of its own.
        c.prefs.forgetPlaces(); c.prefs.change { app.materialbox.tube.data.Choices(titles = false, pictures = false, dislikes = false) }; c.speeds.change { mapOf(other to 2f) }; c.bells.change { app.materialbox.tube.data.Bells(on = setOf(other)) }
        c.history.change { listOf(v("three"), v("two")) }; c.prefs.addPlaces(mapOf("one" to Prefs.Place(90_000, 600_000, 9))); c.shorts.forget(); rule.runOnUiThread { c.subscriptions.toggle(Channel(id, "Ivy Lane")) }
        assertTrue(c.subscriptions.own.value.isEmpty())
        rule.runOnUiThread { c.restore(app.materialbox.tube.data.Backup.read(text)) }
        c.prefs.choices.value.let { assertEquals(1440, it.quality); assertTrue(it.black); assertEquals(false, it.shorts); assertEquals("Android is asked first", app.materialbox.tube.data.Notify.OFF, it.notify) }
        assertEquals(mapOf(other to 2f, id to 1.5f), c.speeds.state.value); assertEquals(setOf(other, id), c.bells.state.value.on); assertEquals(listOf("three", "two", "one"), c.history.state.value.map { it.video })
        assertEquals("The newer place", 90_000L, c.prefs.watched.value["one"]!!.atMs); assertEquals(listOf(id), c.subscriptions.own.value.map { it.id }); assertEquals(listOf("s1"), c.shorts.taste)
        fun says(t: String) = runCatching { app.materialbox.tube.data.Backup.read(t) }.exceptionOrNull()?.message
        assertEquals("That isn't a backup of MB Tube", says("{}")); assertEquals("That isn't a backup of MB Tube", says("hello")); assertTrue(says("""{"mbTube":2}""")!!.contains("newer"))
    }

    @Test fun swipesThroughShorts() {
        rule.setContent { CompositionLocalProvider(LocalAppContainer provides container) { TubeTheme { AppRoot() } } }
        rule.onNodeWithContentDescription("Shorts").performClick(); wait("About it"); rule.waitForIdle()
        val feed = container.shorts; assertEquals(0, feed.at); assertTrue(feed.state.value.items.size >= 4); assertEquals(feed.state.value.items.size, feed.state.value.items.map { it.video }.toSet().size)
        // Without an account a like stays on the phone.
        rule.onNodeWithContentDescription("Like").performClick(); waitFor("Liked"); assertTrue(told.isEmpty()); shoot("shorts")
        rule.onRoot().performTouchInput { swipeUp(bottom * 0.7f, bottom * 0.2f) }; rule.waitUntil(5_000) { feed.at == 1 }
        rule.onNodeWithContentDescription("Home").performClick(); wait("Video popular news")
        rule.onNodeWithContentDescription("Shorts").performClick(); rule.waitForIdle(); assertEquals("It's where it was", 1, feed.at)
    }

    @Test fun opensLinksFromOtherApps() {
        rule.setContent { CompositionLocalProvider(LocalAppContainer provides container) { TubeTheme { AppRoot() } } }
        wait("Video popular news")
        fun open(link: String) { rule.runOnUiThread { container.link.value = link }; rule.waitUntil(5_000) { container.link.value == null }; rule.waitForIdle() }
        open("Look at this! https://youtu.be/abcdefghijk?t=90"); assertEquals("abcdefghijk", container.playing.state.value.item?.video); wait("About it")
        open("https://www.youtube.com/shorts/ABCDEFGHIJK"); waitFor("Close player"); rule.onNodeWithContentDescription("Shorts").assertIsSelected(); assertEquals("ABCDEFGHIJK", container.shorts.state.value.items.first().video)
        open("https://youtube.com/@ivy"); wait("Video hers")
        open("https://www.youtube.com/playlist?list=PLabc"); wait("Play all"); shoot("playlist"); rule.onNodeWithText("Play all").performClick(); rule.waitUntil(5_000) { container.playing.state.value.item?.video == "kept" }
    }

    @Test fun linesUpFromAnyList() {
        rule.setContent { CompositionLocalProvider(LocalAppContainer provides container) { TubeTheme { AppRoot() } } }
        wait("Video popular news"); rule.runOnUiThread { container.playing.open(Item("first", title = "First")); container.playing.addToQueue(Item("second", title = "Second")) }
        waitFor("Minimise"); rule.onAllNodes(hasContentDescription("Minimise"))[0].performClick(); waitFor("Next")
        rule.onNodeWithContentDescription("More for Video popular news").performClick(); wait("Play next"); sheet("menu"); rule.onNodeWithText("Play next").performClick()
        assertEquals(listOf("popular news", "second"), container.playing.queue.value.map { it.video })
        rule.runOnUiThread { container.playing.open(Item("third", title = "Third")) }; waitFor("More"); shoot("watch-queue"); rule.onNodeWithContentDescription("More").performClick(); wait("Sleep timer"); sheet("more")
        rule.onNodeWithText("Sleep timer").performClick(); wait("After this video"); rule.onNodeWithText("After this video").performClick(); assertTrue(container.playing.sleep.value != null)
        rule.waitUntilDoesNotExist(hasText("30 minutes"), 5_000); rule.onNodeWithContentDescription("More").performClick(); wait("Queue"); rule.onNodeWithText("Queue").performClick(); wait("Clear"); sheet("queue")
        rule.onNodeWithText("Clear").performClick(); wait("Nothing yet.", part = true); assertTrue(container.playing.queue.value.isEmpty())
    }
    private fun wait(text: String, part: Boolean) = rule.waitUntilAtLeastOneExists(hasText(text, substring = part), 5_000)
    private fun sheet(name: String) { rule.waitForIdle(); System.getenv("MB_SHOTS")?.let { dir -> java.io.File(dir, "tube-$name.png").outputStream().use { o -> rule.onNode(androidx.compose.ui.test.isDialog()).captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 90, o) } } }

    @Test fun signsInAndUsesTheAccount() {
        rule.setContent { CompositionLocalProvider(LocalAppContainer provides container) { TubeTheme { AppRoot() } } }
        rule.onNodeWithContentDescription("You").performClick(); wait("Sign in to YouTube"); shoot("you-out")
        rule.onNodeWithText("Sign in").performClick(); wait("QRS TUV WXY"); shoot("you-code")
        entered = true; rule.waitUntilAtLeastOneExists(hasText("@alex"), 8_000); wait("Video seen before"); wait("Watch later"); shoot("you-in")
        rule.onNodeWithText("Watch later").performClick(); wait("Video kept"); rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithContentDescription("Home").performClick(); wait("Video for Alex"); rule.onNodeWithText("Video for Alex").performClick()
        waitFor("Like"); rule.onNodeWithContentDescription("Like").performClick(); waitFor("Liked"); shoot("watch-in")
        rule.onNodeWithText("Save").performClick(); wait("Save to"); rule.onNodeWithText("Watch later").performClick()
        rule.waitUntil(5_000) { synchronized(told) { told.size == 2 } }
        assertEquals("""like {"id":"for Alex","to":1,"from":0}""", told[0]); assertEquals("""save {"id":"for Alex","list":"WL","on":true}""", told[1])
        rule.runOnIdle { container.accounts.signOut() }
    }
}
