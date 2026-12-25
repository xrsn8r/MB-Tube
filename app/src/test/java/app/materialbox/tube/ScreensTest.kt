package app.materialbox.tube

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
import androidx.compose.ui.test.performClick
import app.materialbox.tube.core.CoreInfo
import app.materialbox.tube.core.CoreTrouble
import app.materialbox.tube.core.Core
import app.materialbox.tube.core.CoresState
import app.materialbox.tube.data.About
import app.materialbox.tube.data.Group
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.YouTube
import app.materialbox.tube.data.trouble
import app.materialbox.tube.ui.Home
import app.materialbox.tube.ui.SearchState
import app.materialbox.tube.ui.Settings
import app.materialbox.tube.ui.TubeTheme
import app.materialbox.tube.ui.Watch
import app.materialbox.tube.ui.WatchState
import app.materialbox.tube.ui.clock
import app.materialbox.tube.update.UpdateState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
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
    private val some = listOf(Item("a1", title = "How a lighthouse lens is made", about = "Saltwind Workshop • 1.2M views • 3 months ago", badge = "18:24"), Item("b2", title = "Building a small wooden boat from start to finish in one summer", about = "Ivy Lane • 420K views • 1 year ago", badge = "42:10"))

    @Test fun searching() {
        var opened: Item? = null; var settings = false
        show("home") { Home(SearchState("wooden boat", results = some), {}, {}, {}, { opened = it }, { settings = true }) }
        rule.onNodeWithText("How a lighthouse lens is made").performClick(); assertEquals("a1", opened?.video)
        rule.onNodeWithContentDescription("Settings").performClick(); assertTrue(settings)
    }

    @Test fun trouble() {
        var again = ""
        show("trouble") { Home(SearchState("boat", trouble = "Can't reach YouTube. Check your connection."), {}, { again = it }, {}, {}, {}) }
        rule.onNodeWithText("Try again").performClick(); assertEquals("boat", again)
    }

    @Test fun watching() {
        show("watch") { Watch(WatchState(About("How a lighthouse lens is made", "Saltwind Workshop", description = "Two hundred pieces of glass, one lamp.", views = "1.2M views", published = "3 months ago", likes = "48K", subscribers = "310K subscribers", next = listOf(Group(items = some))), loading = false, lengthMs = 1_104_000), "", null, {}, {}) }
        rule.onNodeWithText("Up next").assertIsDisplayed(); rule.onNodeWithText("Saltwind Workshop").assertIsDisplayed()
    }

    @Test fun aNewCoreIsReady() {
        var restarted = false
        show("settings") { Settings(CoresState(CoreInfo(26122522, 1, "4e0f0f4037", "2026-12-21", "v8"), next = "SmartTube from 2026-12-24", checkedAt = System.currentTimeMillis() - 7_200_000), true, UpdateState.UpToDate, {}, {}, {}, { restarted = true }, {}, {}) }
        rule.onNodeWithText("Restart now").performClick(); assertTrue(restarted)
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
}
