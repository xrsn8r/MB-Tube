package app.materialbox.tube

import app.materialbox.common.pureBlack
import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.materialbox.tube.core.CoresState
import app.materialbox.common.UpdateState
import app.materialbox.tube.data.*
import app.materialbox.tube.player.MiniBar
import app.materialbox.tube.player.PlayState
import app.materialbox.tube.player.WatchPage
import app.materialbox.tube.ui.*
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.SuccessResult
import dev.chrisbanes.haze.rememberHazeState
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Every page, lit by its first picture. With MB_ART, a folder of photos, instead of plain colours. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-night-420dpi", application = Application::class)
class LookTest {
    @get:Rule val rule = createComposeRule()
    private val photos = System.getenv("MB_ART")?.let { File(it).listFiles()!!.filter { f -> f.extension == "jpg" }.sorted() }.orEmpty()

    @Before fun pictures() = SingletonImageLoader.setUnsafe(ImageLoader.Builder(ApplicationProvider.getApplicationContext<Application>()).components {
        add(Interceptor { chain ->
            val n = chain.request.data.toString().substringAfterLast('/').toIntOrNull() ?: 0
            val picture = photos.getOrNull(n % photos.size.coerceAtLeast(1))?.let { BitmapFactory.decodeFile(it.path) } ?: Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.HSVToColor(floatArrayOf(n * 47f % 360, 0.7f, 0.7f))) }
            SuccessResult(picture.asImage(), chain.request, DataSource.MEMORY)
        })
    }.build())

    private val names = listOf(
        "How a lighthouse lens is made" to "Saltwind Workshop", "Four days alone on the ridge" to "Ivy Lane", "The quiet end of the harbour" to "Paper Harbour", "A cabin from fallen trees" to "North Pier",
        "Bread the slow way, in a clay oven" to "Copper Kettle", "Building a small wooden boat from start to finish in one summer" to "Saltwind Workshop", "Night trains across the north" to "Slow Bicycle", "Why old maps got the coast wrong" to "Ivy Lane",
        "A garden on a roof" to "Copper Kettle", "The last ferry of the year" to "Paper Harbour", "Fixing a clock that stopped in 1911" to "North Pier", "Three weeks with a paper map" to "Slow Bicycle",
    )
    private val ages = listOf("2 hours ago", "5 hours ago", "9 hours ago", "1 day ago", "1 day ago", "3 days ago", "4 days ago", "2 weeks ago", "1 month ago", "3 months ago", "1 year ago", "2 years ago")
    private val videos = names.mapIndexed { n, (t, who) -> Item("v$n", title = t, about = "$who • ${(n * 37 + 41) % 90 + 4}K views • ${ages[n]}", badge = "${n + 8}:${(n * 17 % 50) + 10}", image = "https://x.test/${n * 3 + 2}") }
    private val channels = names.map { it.second }.distinct().mapIndexed { n, t -> Channel("UC$n", t, "https://x.test/${n * 5 + 1}", fresh = n < 3) }
    private val watched = mapOf("v1" to Prefs.Place(500_000, 1_500_000, 0), "v4" to Prefs.Place(900_000, 1_200_000, 0), "v7" to Prefs.Place(200_000, 1_200_000, 0))
    private val about = About("How a lighthouse lens is made", "Saltwind Workshop", description = "Two hundred pieces of glass.", views = "1.2M views", published = "3 months ago", likes = "48K", subscribers = "310K subscribers", authorImage = "https://x.test/1", channelId = "UC0", next = listOf(Group(items = videos.drop(1))))
    private val state = PlayState(videos[0], about = about, playing = true, lengthMs = 1_104_000, next = videos[1], dislikes = "1.3K")
    private val profile = Profile("Saltwind Workshop", banner = "https://x.test/29", handle = "@saltwind", subscribers = "310K subscribers", videos = "117 videos", verified = true, description = "We build small boats by the sea.", link = "saltwind.test", more = "m", search = "s", tabs = listOf("Home", "Videos", "Shorts", "Playlists", "Posts").map { Profile.Tab(it, it) })

    private val pages: List<Pair<String, @Composable () -> Unit>> = listOf(
        "home" to { Home(Topic.YOU, StreamState(videos), watched, {}, {}, {}, {}) },
        "subscriptions" to { Subscribed(channels, videos, NewsState(), null, watched, {}, {}, {}, {}, signedIn = true) },
        "you" to { You(Account("Alex", "@alex", "https://x.test/12", on = true), SignIn(), YouState(lists = listOf(Item(channel = "VLa", title = "Watch later", about = "32 videos", image = "https://x.test/20"), Item(channel = "VLb", title = "Boats", about = "9 videos", image = "https://x.test/7"), Item(channel = "VLc", title = "Bread", about = "14 videos", image = "https://x.test/14")), history = videos.drop(1).mapIndexed { n, v -> v.copy(seen = System.currentTimeMillis() - n / 3 * 86_400_000L) }), watched, {}, {}, {}, {}, { _, _ -> }) {} },
        "search" to { Search(SearchState(""), {}, {}, {}, emptyMap(), {}, {}, listOf("wooden boat", "sourdough", "night trains")) },
        "found" to { Search(SearchState("saltwind", results = videos, channels = listOf(Item(channel = "UC0", title = "Saltwind Workshop", about = "@saltwind • 310K subscribers", image = "https://x.test/1"))), {}, {}, {}, watched, {}, {}) },
        "channel" to { ChannelPage(channels[0], ChannelState("UC0", profile, 0, mapOf(0 to TabState(ProfilePage(listOf(ProfilePage.Shelf("Videos", videos.drop(4))), videos.take(3)), false)), loading = false), true, watched, ChannelDo()) },
        "playlist" to { Playlist("Boats from start to finish", StreamState(videos, more = false), watched, {}, {}, {}, {}, {}, {}) {} },
        "history" to { History(StreamState(videos.mapIndexed { n, v -> v.copy(seen = System.currentTimeMillis() - n / 3 * 86_400_000L) }, more = false), watched, {}, {}, {}) {} },
        "downloads" to { DownloadList(listOf(Download(videos[0], 1080, bytes = 240_000_000, done = true), Download(videos[1], 1440, bytes = 1_300_000_000, done = true), Download(videos[2], 720, bytes = 90_000_000), Download(videos[3], 1080, bytes = 400_000_000, paused = true)), mapOf("v2" to 40_000_000, "v3" to 120_000_000), false, watched, {}, {}, {}, 40_000_000_000, listOf(Download(videos[0], 1080, bytes = 240_000_000, done = true))) },
        "settings" to { Settings(Choices(), {}, CoresState(), false, UpdateState.UpToDate, {}, {}, {}, {}, {}, {}) },
        "channels" to { AllChannels(channels, setOf("UC1"), {}, {}, {}) },
        "watch" to { Column { Box(Modifier.fillMaxWidth().aspectRatio(16f / 9).background(Color.Black)); WatchPage(state, watched, {}, {}, {}, {}, following = false, onLike = {}, autoplay = true) } },
        "short" to { Box(Modifier.fillMaxSize().background(Color(0xFF35506A))) { ShortInfo(about.copy(comments = "k"), rememberHazeState(), false, {}, {}, {}, {}, {}, {}) { Box(Modifier.fillMaxWidth().height(4.dp).background(Color.White)) } } },
        "mini" to { Box(Modifier.fillMaxSize(), Alignment.BottomCenter) { Box(Modifier.padding(16.dp).fillMaxWidth().height(68.dp).clip(RoundedCornerShape(26.dp)).background(barTint(LocalPageLight.current))) { MiniBar(state, 312_000, 1f, 96.dp, {}, {}) {} } } },
    )

    @Test fun dark() = all("dark", Look.DARK, false)
    @Test fun black() = all("black", Look.DARK, true)
    @Test fun light() = all("light", Look.LIGHT, false)

    private fun all(name: String, look: Look, black: Boolean) {
        var at by mutableIntStateOf(0); var light: PageLight? by mutableStateOf(null)
        rule.setContent {
            TubeTheme(look, pureBlack = black) { key(at) {
                val now = androidx.compose.runtime.remember { PageLight() }; light = now; FollowPicture(now)
                CompositionLocalProvider(LocalPageLight provides now) { Box(Modifier.fillMaxSize().lit(now, MaterialTheme.colorScheme.background)) { pages[at].second() } }
            } }
        }
        for (n in pages.indices) {
            at = n; rule.waitForIdle()
            // The colours are worked out away from the main thread.
            if (pages[n].first == "home") rule.waitUntil(5_000) { light?.tones != null }
            if (System.getenv("MB_SHOTS") == null) continue
            repeat(6) { Thread.sleep(60); rule.mainClock.advanceTimeBy(300); rule.waitForIdle() }
            File(System.getenv("MB_SHOTS")!!, "tube-$name-${pages[n].first}.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun aPageTakesThePicturesColour() {
        val red = Tones.of(0xFFB03020.toInt(), dark = true, black = false); val blue = Tones.of(0xFF2050B0.toInt(), dark = true, black = false)
        assertNotEquals(red.page, blue.page); assertEquals("Black stays black", Color.Black, Tones.of(0xFFB03020.toInt(), dark = true, black = true).page)
        assertTrue(PictureColours.main(IntArray(400) { 0xFFB03020.toInt() }) != null)
    }

    /** It was once made after the text styles, which then had none. */
    @Test fun everyTextIsInOurFont() = AppTypography.run { listOf(displayLarge, headlineLarge, titleLarge, titleSmall, bodyLarge, bodySmall, labelLarge, labelSmall) }.forEach { assertEquals(AppFont, it.fontFamily); assertTrue(it.fontFamily != null) }

    /** A video watched on another device, which has no time, above one watched here today. It closed the app. */
    @Test fun aHistoryHasEachDayOnce() {
        val now = System.currentTimeMillis(); fun v(id: String, seen: Long?) = Item(id, title = id, seen = seen)
        val mixed = listOf(v("elsewhere", null), v("here", now), v("between", null), v("old", now - 3 * 86_400_000L))
        assertEquals(listOf(Day.TODAY to 3, Day.WEEK to 1), app.materialbox.tube.ui.daysOf(mixed).map { it.first to it.second.size })
        assertEquals(listOf<Day?>(null), app.materialbox.tube.ui.daysOf(mixed.take(1)).map { it.first })
    }

    @Test fun splitsByDay() {
        val now = System.currentTimeMillis(); fun v(about: String?) = Item(about, title = "", about = about)
        assertEquals(listOf(0, 1, 9, 14, 60, null), listOf("A • 3 hours ago", "1 day ago", "A • 9d ago", "2 weeks ago", "2 months ago", null).map { v(it).daysAgo(now) })
        // One that doesn't say, or that's out of order, doesn't start a day again.
        val days = byDay(listOf("1 hour ago", null, "1 day ago", "2 hours ago", "4 days ago", "3 weeks ago").map(::v)) { it.daysAgo(now) }
        assertEquals(listOf(Day.TODAY to 2, Day.YESTERDAY to 2, Day.WEEK to 1, Day.EARLIER to 1), days.map { it.first to it.second.size })
        assertEquals(listOf<Day?>(null), byDay(listOf(v(null), v(null))) { it.daysAgo(now) }.map { it.first })
    }

    @Test fun tellsWhoFromWhat() {
        assertEquals("Ivy Lane" to "1.2M views · 2 hours ago", Item(title = "", about = "Ivy Lane • 1.2M views • 2 hours ago").told()); assertEquals(null, Item(title = "", about = "1.2M views • 2 hours ago").told().first)
        assertEquals("17 min left", timeLeft(16 * 60_000 + 5_000)); assertEquals("1 h 2 min left", timeLeft(62 * 60_000)); assertEquals(null, timeLeft(0))
        assertEquals(3_723_000, Item(title = "", badge = "1:02:03").lengthMs()); assertEquals("12 videos · 2 h 46 min · 3 watched", facts(StreamState(videos, more = false), watched).replace(Regex("\\d+ h \\d+ min"), "2 h 46 min"))
    }
}
