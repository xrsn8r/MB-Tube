package app.materialbox.tube

import app.materialbox.tube.data.Link
import app.materialbox.tube.data.linkIn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LinksTest {
    private val v = "a1B2-c3_D4e"

    @Test fun readsAddresses() {
        assertEquals(Link.Watch(v), linkIn("https://www.youtube.com/watch?v=$v"))
        assertEquals(Link.Watch(v, 90_000), linkIn("Look: https://youtu.be/$v?si=xyz&t=90 nice, right?"))
        assertEquals(Link.Watch(v, 3_723_000, "PL1"), linkIn("http://m.youtube.com/watch?list=PL1&v=$v&t=1h2m3s"))
        assertEquals("A mix can't be opened", Link.Watch(v), linkIn("https://www.youtube.com/watch?v=$v&list=RD$v"))
        assertEquals(Link.Watch(v), linkIn("youtube.com/live/$v?feature=share")); assertEquals(Link.Short(v), linkIn("https://youtube.com/shorts/$v?si=1"))
        assertEquals(Link.Playlist("PL1"), linkIn("https://www.youtube.com/playlist?list=PL1"))
        assertEquals(Link.Maker("https://www.youtube.com/@ivylane"), linkIn("https://www.youtube.com/@ivylane/videos"))
        assertEquals("UC1", (linkIn("https://www.youtube.com/channel/UC1") as Link.Maker).id)
    }

    @Test fun leavesOthersAlone() {
        assertNull(linkIn("https://example.com/watch?v=$v")); assertNull(linkIn("https://notyoutube.com/watch?v=$v")); assertNull(linkIn("https://www.youtube.com/")); assertNull(linkIn("https://www.youtube.com/watch?v=short")); assertNull(linkIn("hello"))
    }
}
