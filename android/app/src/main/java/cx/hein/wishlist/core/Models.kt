package cx.hein.wishlist.core

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

// Mirrors the backend DTOs (backend/src/models.ts). Fields with a default are missing on older servers.

@Serializable
data class User(val id: String, val email: String, val displayName: String)

@Serializable
data class AuthResponse(val token: String, val user: User)

@Serializable
data class HealthResponse(
  val ok: Boolean,
  val version: String? = null,
  /** Whether new accounts can be created. Servers before 1.7.0 don't report it and always allow it. */
  val registration: Boolean = true,
)

@Serializable
data class Wishlist(
  val id: String,
  val title: String,
  val description: String? = null,
  val eventDate: String? = null,
  val shareToken: String,
  /** Public: also shown to people who follow the owner. */
  val isPublic: Boolean? = null,
  val itemCount: Int? = null,
)

/** Someone else's list on the start page: saved through its link, or a public list of a followed person. */
@Serializable
data class FollowedWishlist(
  val id: String,
  val title: String,
  val eventDate: String? = null,
  val shareToken: String,
  val itemCount: Int? = null,
  val ownerId: String? = null,
  val ownerName: String,
  /** "list" or "user"; the latter disappears by unfollowing the person, not the list. */
  val followedVia: String? = null,
)

@Serializable
data class FollowedUser(val id: String, val displayName: String, val wishlistCount: Int = 0)

@Serializable
data class UserProfile(
  val id: String,
  val displayName: String,
  val isSelf: Boolean,
  val isFollowing: Boolean,
  /** Public lists, plus private ones the viewer follows. */
  val wishlists: List<Wishlist>,
)

@Serializable
data class Purchase(
  val id: String,
  val quantity: Int,
  val buyerName: String,
  val createdAt: String,
  val revertedAt: String? = null,
  val revertedByName: String? = null,
  val isMine: Boolean = false,
) {
  /** Someone undid a purchase they didn't make themselves – worth a second look. */
  val isSuspicious get() = revertedByName != null && !revertedByName.equals(buyerName, ignoreCase = true)
}

/** A wish. Purchase fields are only present in the shared view and never for the list's owner. */
@Serializable
data class Item(
  val id: String,
  val title: String,
  val notes: String? = null,
  /** What the owner entered; edit this. */
  val imageUrl: String? = null,
  /** Cached copy of imageUrl when available; render this. */
  val displayImageUrl: String? = null,
  val price: Double? = null,
  val currency: String? = null,
  val priority: Int = 3,
  val quantity: Int = 1,
  val links: List<String> = emptyList(),
  val createdAt: String,
  val purchasedQuantity: Int = 0,
  val purchases: List<Purchase> = emptyList(),
) {
  val remaining get() = (quantity - purchasedQuantity).coerceAtLeast(0)
  val isFullyBought get() = purchasedQuantity >= quantity
}

@Serializable
data class WishlistWithItems(
  val id: String,
  val title: String,
  val description: String? = null,
  val eventDate: String? = null,
  val shareToken: String,
  val isPublic: Boolean? = null,
  val followerCount: Int = 0,
  val items: List<Item>,
)

@Serializable
data class Follower(val userId: String, val displayName: String, val followedAt: String)

@Serializable
data class SharedWishlist(
  val wishlist: Header,
  val isOwner: Boolean,
  val isFollowing: Boolean = false,
  val items: List<Item>,
) {
  @Serializable
  data class Header(
    val id: String,
    val title: String,
    val description: String? = null,
    val eventDate: String? = null,
    val ownerId: String? = null,
    val ownerName: String,
  )
}

@Serializable
data class FollowState(val isFollowing: Boolean)

@Serializable
data class UploadResponse(val url: String)

@Serializable
data class MoveResult(val moved: Int)

// MARK: Scraping

@Serializable
data class ScrapeMessage(
  val code: String,
  val params: Map<String, JsonPrimitive>? = null,
  /** English fallback for codes the app doesn't know yet. */
  val message: String,
)

@Serializable
data class ScrapeResult(
  val input: String,
  val url: String? = null,
  val finalUrl: String? = null,
  /** "ok", "partial" or "failed". */
  val status: String,
  val title: String? = null,
  val image: String? = null,
  val price: Double? = null,
  val currency: String? = null,
  val sources: Sources = Sources(),
  val messages: List<ScrapeMessage> = emptyList(),
) {
  @Serializable
  data class Sources(val title: String? = null, val image: String? = null, val price: String? = null) {
    /** Titles taken from the URL slug or the pasted text are only a best guess. */
    val titleIsGuess get() = title == "link-address" || title == "pasted-text"
  }
}

// MARK: Request bodies

/** The backend uses PATCH semantics on keys, so null values are sent as explicit `null`. */
@Serializable
data class WishlistInput(
  val title: String,
  val description: String?,
  val eventDate: String?,
  /** Only sent when set. */
  @EncodeDefault(EncodeDefault.Mode.NEVER) val isPublic: Boolean? = null,
)

@Serializable
data class ItemInput(
  val title: String,
  val notes: String?,
  val imageUrl: String?,
  val price: Double?,
  val currency: String?,
  val priority: Int,
  val quantity: Int,
  val links: List<String>,
)

@Serializable
data class MoveInput(val itemIds: List<String>, val targetWishlistId: String)

@Serializable
data class PurchaseInput(val name: String, val quantity: Int)
