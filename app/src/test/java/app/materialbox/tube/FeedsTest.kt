package app.materialbox.tube

import app.materialbox.tube.core.Core
import app.materialbox.tube.core.CoreInfo
import app.materialbox.tube.data.Channel
import app.materialbox.tube.data.ForYou
import app.materialbox.tube.data.GroupPages
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Subscriptions
import app.materialbox.tube.data.YouTube
import app.materialbox.tube.data.line
import java.io.ByteArrayOutputStream
import java.util.function.BiFunction
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedsTest {
    private val asked = ArrayList<String>()
    private fun youtube(answer: (String, String) -> String) = YouTube { Core(CoreInfo(1, 2, "", "", ""), BiFunction { call, a -> val x = a.substringAfter(":\"", "").substringBefore('"'); synchronized(asked) { asked += "$call $x" }; answer(call, x) }) }
    private fun items(vararg ids: String) = ids.joinToString(",", "[", "]") { """{"video":"$it","title":"T $it"}""" }
    private val offline = """{"error":{"kind":"offline","message":"x"}}"""

    @Test fun forYouFollowsWhatWasWatchedAndGoesOn() = runTest {
        val f = ForYou(youtube { _, id -> """{"ok":{"next":[{"items":${items("$id-1", "$id-2", "seen")}}]}}""" }, listOf(Item("seen", title = ""), Item("w", title = "")), listOf(Item("new", title = "")))
        val first = f.next().map { it.video }
        assertEquals("One from each, nothing twice, nothing already watched", listOf("seen-1", "w-1", "new-1", "new", "seen-2", "w-2", "new-2"), first)
        val second = f.next().map { it.video }; assertTrue("$second", second.isNotEmpty() && second.none { it in first })
    }

    @Test fun someoneNewGetsWhatIsPopular() = runTest {
        val f = ForYou(youtube { call, id -> if (call == "topic") """{"ok":[{"items":${items("$id-a")}}]}""" else """{"ok":{}}""" }, emptyList(), emptyList())
        assertEquals(listOf("news-a", "sports-a", "gaming-a", "live-a"), f.next().map { it.video })
    }

    @Test fun forYouCanBeTriedAgain() = runTest {
        var on = false
        val f = ForYou(youtube { _, id -> if (on) """{"ok":{"next":[{"items":${items("$id-1")}}]}}""" else offline }, listOf(Item("w", title = "")), emptyList())
        assertTrue(runCatching { f.next() }.isFailure); on = true; assertEquals("w-1", f.next().single().video)
    }

    @Test fun everyListOfATopicGoesOn() = runTest {
        val p = youtube { _, list -> when (list) { "1" -> """{"ok":{"items":${items("a2")},"list":"3"}}"""; "2" -> """{"ok":{"items":[]}}"""; else -> """{"ok":{"items":${items("a3")}}}""" } }.let { y -> GroupPages(y) { listOf(app.materialbox.tube.data.Group("A", listOf(Item("a1", title = "")), "1"), app.materialbox.tube.data.Group("B", listOf(Item("b1", title = "")), "2")) } }
        assertEquals(listOf("a1", "b1"), p.next().map { it.video }); assertEquals("a2", p.next().single().video); assertEquals("a3", p.next().single().video); assertTrue(p.next().isEmpty())
    }

    private val one = "UC" + "a".repeat(22); private val two = "UC" + "b".repeat(22)

    @Test fun subscriptionsComeFromFiles() {
        val csv = "\uFEFFChannel Id,Channel Url,Channel Title\n$one,http://www.youtube.com/channel/$one,Saltwind Workshop\n$two,http://www.youtube.com/channel/$two,\"Lane, Ivy\"\n\n"
        val both = listOf(Channel(one, "Saltwind Workshop"), Channel(two, "Lane, Ivy"))
        assertEquals(both, Subscriptions.read(csv.byteInputStream()))
        val zip = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> for ((n, t) in listOf("Takeout/index.html" to "<html>", "Takeout/other.csv" to "a,b,c", "Takeout/subscriptions.csv" to csv)) { z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() } } }
        assertEquals(both, Subscriptions.read(zip.toByteArray().inputStream()))
        assertEquals(listOf(Channel(one, "Ivy Lane")), Subscriptions.read("""{"app_version":"1","subscriptions":[{"service_id":0,"url":"https://www.youtube.com/channel/$one","name":"Ivy Lane"},{"service_id":1,"url":"https://else.where/x","name":"X"}]}""".byteInputStream()))
        assertTrue(Subscriptions.read("holiday photo".byteInputStream()).isEmpty()); assertTrue(Subscriptions.read("".byteInputStream()).isEmpty()); assertTrue(Subscriptions.read("{broken".byteInputStream()).isEmpty())
    }

    @Test fun aChannelThatGivesNoAnswerKeepsItsVideos() {
        fun v(id: String, c: String, at: Long) = Item(id, channel = c, title = id, published = at)
        assertEquals(listOf("a3", "b1", "a2"), Subscriptions.merge(listOf(v("b1", "b", 5), v("a1", "a", 1)), listOf(v("a2", "a", 2), v("a3", "a", 9))).map { it.video })
    }

    @Test fun theLineUnderATitle() {
        val day = 86_400_000L
        assertEquals("TED-Ed · 736.6K views · 4 days ago", Item("a", title = "", about = "TED-Ed • 736.6K • Tue Dec 22 2026", published = day).line(5 * day + 1))
        assertEquals("CNN · 862 watching", Item("a", title = "", about = "CNN     862 watching").line()); assertEquals("Ivy Lane · 1.2M views · 9d ago", Item("a", title = "", about = "Ivy Lane \u2022 1.2M \u2022 9d ago").line())
        assertEquals(null, Item("a", title = "", about = " ").line()); assertEquals("Ivy Lane", Item("a", title = "", about = "Ivy Lane").line())
    }
}
