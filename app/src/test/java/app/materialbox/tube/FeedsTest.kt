package app.materialbox.tube

import app.materialbox.tube.core.Core
import app.materialbox.tube.core.CoreInfo
import app.materialbox.tube.data.Channel
import app.materialbox.tube.ui.page
import app.materialbox.tube.player.leftAt
import app.materialbox.tube.data.Watching
import app.materialbox.tube.data.Recommended
import app.materialbox.tube.data.Accounts
import app.materialbox.tube.data.Account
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

    @Test fun signingInWaitsForTheCode() = runTest {
        var turn = 0; var entered = false; val folder = java.nio.file.Files.createTempDirectory("tube").toFile()
        val a = Accounts(folder, youtube { call, _ -> when (call) {
            "signIn" -> """{"ok":{"code":"ABC DEF GHI"}}"""
            // Offline for a moment, then waiting until the code is entered.
            "signing" -> when { ++turn == 1 -> offline; !entered -> """{"ok":{"waiting":true,"accounts":[]}}"""; else -> """{"ok":{"waiting":false,"accounts":[{"name":"Alex","about":"@alex","on":false},{"name":"Ivy Lane","on":true}]}}""" }
            else -> """{"ok":true}"""
        } }, backgroundScope)
        a.start(); waitFor { a.signIn.value.code == "ABC DEF GHI" }
        assertEquals(null, a.me.value); waitFor { turn > 2 }; entered = true; waitFor { a.me.value?.name == "Ivy Lane" }; waitFor { a.signIn.value == app.materialbox.tube.data.SignIn() }
        a.signOut(); waitFor { a.me.value == null }; waitFor { synchronized(asked) { "signOut " in asked } }
    }

    /** The core can say "nobody" while it's still reading who it is. That mustn't sign anyone out. */
    @Test fun oneNobodyDoesNotSignOut() = runTest {
        val folder = java.nio.file.Files.createTempDirectory("tube").toFile(); val alex = """[{"name":"Alex","on":true}]"""
        var turn = 0; var answers = listOf(alex)
        val a = Accounts(folder, youtube { call, _ -> if (call == "accounts") """{"ok":${answers[minOf(turn++, answers.lastIndex)]}}""" else """{"ok":true}""" }, backgroundScope)
        // The app thinks nobody is signed in, but the core kept the account.
        a.check(); waitFor { a.me.value?.name == "Alex" }
        turn = 0; answers = listOf("[]", alex); a.check(); waitFor { turn == 2 }
        repeat(20) { testScheduler.advanceTimeBy(100); testScheduler.runCurrent() }; assertEquals("Alex", a.me.value?.name)
        turn = 0; answers = listOf("[]"); a.check(); waitFor { a.me.value == null }; assertTrue(turn >= 2); assertTrue("Google ended" in a.signIn.value.trouble!!)
    }

    @Test fun aCodeThatRanOutSaysSo() = runTest {
        val a = Accounts(java.nio.file.Files.createTempDirectory("tube").toFile(), youtube { call, _ -> if (call == "signIn") """{"ok":{"code":"X"}}""" else """{"ok":{"waiting":false,"accounts":[]}}""" }, backgroundScope)
        a.start(); waitFor { a.signIn.value.trouble != null }; assertEquals(null, a.signIn.value.code)
    }

    /** The core answers on a thread of its own, so both clocks have to go on. */
    private suspend fun kotlinx.coroutines.test.TestScope.waitFor(what: () -> Boolean) { repeat(400) { if (what()) return; testScheduler.advanceTimeBy(100); testScheduler.runCurrent(); kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Thread.sleep(5) } }; org.junit.Assert.fail("Never happened after ${synchronized(asked) { asked.toList() }}") }

    @Test fun recommendationsFallBackToTheAppsOwn() = runTest {
        val own = app.materialbox.tube.data.Pages { listOf(Item("own", title = "")) }
        assertEquals("theirs", Recommended(youtube { _, _ -> """{"ok":{"items":${items("theirs")}}}""" }) { own }.next().single().video)
        assertEquals("own", Recommended(youtube { _, _ -> """{"ok":{"items":[]}}""" }) { own }.next().single().video)
        assertEquals("own", Recommended(youtube { _, _ -> """{"error":{"kind":"empty","message":"x"}}""" }) { own }.next().single().video)
        assertTrue(runCatching { Recommended(youtube { _, _ -> offline }) { own }.next() }.isFailure)
    }

    @Test fun theAccountsChannelsReplaceThePhones() = runTest {
        val me = kotlinx.coroutines.flow.MutableStateFlow<Account?>(null); var fails = false
        val s = Subscriptions(java.nio.file.Files.createTempDirectory("tube").toFile(), youtube { call, _ -> when (call) {
            "subscriptions" -> """{"ok":{"items":${items("s1", "s2")},"list":"9"}}"""; "more" -> """{"ok":{"items":${items("s2", "s3")}}}"""
            "channels" -> """{"ok":{"items":[{"channel":"FEall","title":"All"},{"channel":"$two","title":"Paper Harbour"}]}}"""
            else -> if (fails) offline else """{"ok":true}"""
        } }, backgroundScope, me)
        s.add(listOf(Channel(one, "Ivy Lane"))); waitFor { s.all.value.map { it.id } == listOf(one) }
        me.value = Account("Alex", on = true); s.changed(); waitFor { s.all.value.map { it.id } == listOf(two) }; waitFor { s.news.value.videos.map { it.video } == listOf("s1", "s2") }; waitFor { !s.state.value.loading }
        s.more(); waitFor { s.news.value.videos.map { it.video } == listOf("s1", "s2", "s3") }
        s.toggle(Channel(one, "Ivy Lane")); waitFor { synchronized(asked) { "subscribe $one" in asked } }; assertTrue(s.has(one))
        fails = true; s.toggle(Channel(two, "Paper Harbour")); assertTrue(!s.has(two)); waitFor { s.has(two) }
        me.value = null; s.changed(); waitFor { s.all.value.map { it.id } == listOf(one) }; assertTrue(s.news.value.videos.isEmpty())
    }

    @Test fun newOnesAreMarkedUntilTheyreOpened() {
        val now = System.currentTimeMillis(); val day = 86_400_000L; val a = Channel(one, "A"); val b = Channel(two, "B")
        val videos = listOf(Item("n", channel = one, title = "", published = now - day), Item("o", channel = one, title = "", published = now - 9 * day), Item("p", channel = two, title = "", published = now - 5 * day))
        assertEquals(setOf(one), Subscriptions.fresh(listOf(a, b), videos)); assertEquals("YouTube knows better", setOf(two), Subscriptions.fresh(listOf(a.copy(fresh = false), b.copy(fresh = true)), videos))
        assertEquals(setOf(one), Subscriptions.unseen(setOf(one), videos, mapOf(one to "o"))); assertTrue(Subscriptions.unseen(setOf(one), videos, mapOf(one to "n")).isEmpty())
    }

    @Test fun knowsWhatIsFromToday() {
        fun today(about: String) = with(app.materialbox.tube.data.Kind.TODAY) { has(Item("x", title = "", about = about)) }
        assertTrue(today("Ivy Lane • 1.2K views • 3 hours ago") && today("Ivy Lane • 12h ago") && today("Ivy Lane • 5 minutes ago"))
        assertTrue(!today("Ivy Lane • 1 day ago") && !today("Ivy Lane • 3 months ago") && !today("Ivy Lane • 2mo ago") && !today("Ivy Lane"))
    }

    @Test fun commentsGoOnAndCanBeTriedAgain() = runTest {
        var on = true
        val c = app.materialbox.tube.data.Comments(youtube { _, k -> if (!on) offline else if (k == "k") """{"ok":{"items":[{"id":"1","text":"a"},{"id":"2","text":"b"}],"next":"n"}}""" else """{"ok":{"items":[{"id":"2","text":"b"},{"id":"3","text":"c"}]}}""" }, backgroundScope, "k")
        c.start(); waitFor { c.state.value.comments.size == 2 }; on = false; c.more(); waitFor { c.state.value.trouble != null }; assertEquals(2, c.state.value.comments.size)
        on = true; c.more(); waitFor { c.state.value.comments.map { it.id } == listOf("1", "2", "3") }; assertTrue(!c.state.value.more)
    }

    @Test fun aChannelIsRecognisedOnceItsPageWasOpened() = runTest {
        val me = kotlinx.coroutines.flow.MutableStateFlow<Account?>(Account("Alex", on = true))
        val s = Subscriptions(java.nio.file.Files.createTempDirectory("tube").toFile(), youtube { call, _ -> when (call) {
            "subscriptions" -> """{"ok":{"items":[{"video":"s1","channel":"$one","title":"T","about":"Ivy Lane • 1K views • 1 day ago"}]}}"""
            else -> """{"ok":{"items":[{"key":"k1","title":"Ivy Lane","fresh":true},{"key":"k2","title":"Paper Harbour"}]}}"""
        } }, backgroundScope, me)
        s.changed(); waitFor { s.all.value.map { it.id } == listOf(one, "k2") }; assertEquals(true, s.all.value[0].fresh); assertTrue(!s.all.value[1].known)
        waitFor { !s.state.value.loading }; s.learn(Channel(two, "Paper Harbour")); waitFor { s.all.value.map { it.id } == listOf(one, two) }
        // And it stays known when the list is asked for again.
        s.refresh(true); waitFor { s.state.value.loading }; waitFor { !s.state.value.loading }; assertEquals(listOf(one, two), s.all.value.map { it.id })
    }

    @Test fun historyIsToldNowAndThen() = runTest {
        var on = true; val w = Watching(youtube { _, _ -> """{"ok":true}""" }, backgroundScope) { on }
        w.reached("a", 15_000); w.reached("a", 30_000); w.reached("b", 12_000); waitFor { synchronized(asked) { asked.size == 2 } }
        assertEquals(listOf("watched a", "watched b"), synchronized(asked) { asked.toList() })
        w.reached("b", 12_500); on = false; w.reached("b", 90_000); repeat(700) { testScheduler.advanceTimeBy(100); testScheduler.runCurrent() }
        assertEquals(2, synchronized(asked) { asked.size })
    }

    @Test fun carriesOnFromAnotherDevice() {
        assertEquals(30_000L, Item("a", title = "", durationMs = 100_000, watched = 30).leftAt()); assertEquals(0L, Item("a", title = "", durationMs = 100_000, watched = 97).leftAt()); assertEquals(0L, Item("a", title = "").leftAt())
        assertEquals("VLWL", Item(playlist = "WL", title = "").page); assertEquals("VLPL1", Item(channel = "VLPL1", title = "").page); assertEquals(null, Item(channel = one, title = "").page)
    }
}
