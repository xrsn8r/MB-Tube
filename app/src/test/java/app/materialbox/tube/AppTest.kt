package app.materialbox.tube

import app.materialbox.tube.data.Item
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import app.materialbox.tube.core.Core
import app.materialbox.tube.core.CoreInfo
import app.materialbox.tube.data.Channel
import app.materialbox.tube.ui.AppRoot
import app.materialbox.tube.ui.LocalAppContainer
import app.materialbox.tube.ui.TubeTheme
import java.util.function.BiFunction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
    private val told = ArrayList<String>()

    @Before fun start() {
        fun v(n: String) = """{"video":"$n","channel":"$id","title":"Video $n","about":"Ivy Lane • 1.2M • 9d ago"}"""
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
                "tags" -> """{"ok":[]}"""
                else -> """{"error":{"kind":"offline","message":"x"}}"""
            }
        }) }
    }

    @org.junit.After fun stop() = rule.runOnUiThread { container.playing.close() }

    private fun wait(text: String) = rule.waitUntilAtLeastOneExists(hasText(text), 5_000)

    @Test fun theBarMakesRoomWhileScrolling() {
        rule.setContent { CompositionLocalProvider(LocalAppContainer provides container) { TubeTheme { AppRoot() } } }
        wait("Video popular news"); rule.onNodeWithText("Video popular news").performClick(); wait("Chapters")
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

    @Test fun choosesInASheet() {
        rule.setContent { CompositionLocalProvider(LocalAppContainer provides container) { TubeTheme { AppRoot() } } }
        wait("Video popular news"); rule.onNodeWithText("Video popular news").performClick()
        wait("Chapters"); rule.onNodeWithText("Chapters").performClick(); wait("The middle"); rule.waitForIdle()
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
        rule.onNodeWithText("Sports").performClick(); wait("Video popular sports"); rule.onNodeWithContentDescription("Settings").performClick(); wait("SponsorBlock")
        assertTrue(rule.onAllNodes(hasContentDescription("Search")).fetchSemanticsNodes().isEmpty())
    }

    private fun shoot(name: String) { rule.waitForIdle(); System.getenv("MB_SHOTS")?.let { dir -> java.io.File(dir, "tube-$name.png").outputStream().use { o -> rule.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o) } } }

    /** The page follows the finger to the side, and the one before is under it. */
    @Test fun swipingBackSlidesThePageAway() {
        val back = androidx.navigationevent.DirectNavigationEventInput(); val edge = androidx.navigationevent.NavigationEvent.EDGE_RIGHT
        rule.setContent { val d = androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner.current!!.navigationEventDispatcher; androidx.compose.runtime.LaunchedEffect(Unit) { d.addInput(back) }
            CompositionLocalProvider(LocalAppContainer provides container) { TubeTheme(pureBlack = true) { AppRoot() } } }
        wait("Video popular news")
        fun half(name: String, go: () -> Unit, there: String) {
            go(); wait(there); rule.waitForIdle()
            rule.runOnUiThread { back.backStarted(androidx.navigationevent.NavigationEvent(edge, 0f)) }; rule.waitForIdle()
            rule.runOnUiThread { back.backProgressed(androidx.navigationevent.NavigationEvent(edge, 0.5f)) }; rule.waitForIdle(); shoot(name)
            rule.onNodeWithText("Video popular news").assertExists(); rule.onNodeWithText(there).assertExists()
            rule.runOnUiThread { back.backCompleted() }; rule.waitForIdle(); rule.waitUntilDoesNotExist(hasText(there), 5_000); rule.onNodeWithContentDescription("Home").assertIsSelected()
        }
        half("back-you", { rule.onNodeWithContentDescription("You").performClick() }, "Sign in to YouTube")
        half("back-settings", { rule.onNodeWithContentDescription("Settings").performClick() }, "SponsorBlock")
    }

    @Test fun signsInAndUsesTheAccount() {
        rule.setContent { CompositionLocalProvider(LocalAppContainer provides container) { TubeTheme { AppRoot() } } }
        rule.onNodeWithContentDescription("You").performClick(); wait("Sign in to YouTube"); shoot("you-out")
        rule.onNodeWithText("Sign in").performClick(); wait("QRS TUV WXY"); shoot("you-code")
        entered = true; rule.waitUntilAtLeastOneExists(hasText("@alex"), 8_000); wait("Video seen before"); wait("Watch later"); shoot("you-in")
        rule.onNodeWithText("Watch later").performClick(); wait("Video kept"); rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithContentDescription("Home").performClick(); wait("Video for Alex"); rule.onNodeWithText("Video for Alex").performClick()
        wait("Like"); rule.onNodeWithText("Like").performClick(); wait("Liked"); shoot("watch-in")
        rule.onNodeWithText("Save").performClick(); wait("Save to"); rule.onNodeWithText("Watch later").performClick()
        rule.waitUntil(5_000) { synchronized(told) { told.size == 2 } }
        assertEquals("""like {"id":"for Alex","to":1,"from":0}""", told[0]); assertEquals("""save {"id":"for Alex","list":"WL","on":true}""", told[1])
        rule.runOnIdle { container.accounts.signOut() }
    }
}
