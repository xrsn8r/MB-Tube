package app.materialbox.tube.data

import kotlinx.serialization.Serializable

/** A channel's own page: who it is, and the tabs with everything it made. */
@Serializable
data class Profile(
    val title: String? = null, val image: String? = null, val banner: String? = null, val handle: String? = null, val subscribers: String? = null, val videos: String? = null,
    val verified: Boolean = false, val description: String? = null, /** Such as "Its site and 2 more links". */ val link: String? = null, /** For [ProfileAbout]. */ val more: String? = null,
    /** To look for something of this channel. */ val search: String? = null,
    val tabs: List<Tab> = emptyList(), val first: ProfilePage? = null,
) {
    @Serializable data class Tab(val title: String, val key: String)
}

@Serializable
data class ProfilePage(val shelves: List<Shelf> = emptyList(), val items: List<Item> = emptyList(), /** Newest first, most watched first and so on. */ val orders: List<Order> = emptyList(), val next: String? = null) {
    @Serializable data class Shelf(val title: String? = null, val items: List<Item> = emptyList(), val playlist: String? = null)
    @Serializable data class Order(val title: String, val key: String, val on: Boolean = false)

    val empty get() = shelves.isEmpty() && items.isEmpty()
    /** With the next page at its end. */
    operator fun plus(more: ProfilePage) = copy(shelves = shelves + more.shelves, items = (items + more.items).distinctBy { it.id }, next = more.next)
}

/** Something a channel wrote. */
@Serializable
data class Post(
    val id: String, val text: String? = null, val date: String? = null, val likes: String? = null, val comments: String? = null,
    val images: List<String> = emptyList(), val with: Item? = null, val poll: List<String>? = null, val votes: String? = null,
)

@Serializable
data class ProfileAbout(val description: String? = null, val joined: String? = null, val views: String? = null, val country: String? = null, val links: List<Link> = emptyList()) {
    @Serializable data class Link(val title: String, val about: String, val url: String)
}

val Item.id: String get() = video ?: playlist ?: post?.id ?: channel ?: title
