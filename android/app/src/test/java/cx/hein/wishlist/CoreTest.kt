package cx.hein.wishlist

import cx.hein.wishlist.core.ApiClient
import cx.hein.wishlist.core.ApiException
import cx.hein.wishlist.core.AppConfig
import cx.hein.wishlist.core.DeepLink
import cx.hein.wishlist.core.Destination
import cx.hein.wishlist.core.HealthResponse
import cx.hein.wishlist.core.ImagePreparer
import cx.hein.wishlist.core.Item
import cx.hein.wishlist.core.ItemInput
import cx.hein.wishlist.core.ItemSort
import cx.hein.wishlist.core.L10n
import cx.hein.wishlist.core.Language
import cx.hein.wishlist.core.PriceParser
import cx.hein.wishlist.core.Purchase
import cx.hein.wishlist.core.ShopLinks
import cx.hein.wishlist.core.TKey
import cx.hein.wishlist.core.WishlistInput
import cx.hein.wishlist.core.sortedFor
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
  private val german = L10n(listOf(Locale.FRANCE, Locale.GERMANY, Locale.US))
  private val english = L10n(listOf(Locale.US))

  @Test fun `first supported language wins, otherwise English`() {
    assertEquals(Language.De, german.language)
    assertEquals(Language.En, L10n(listOf(Locale.FRANCE)).language)
    assertEquals(Locale("de", "AT"), L10n(listOf(Locale("de", "AT"))).locale)
  }

  @Test fun `texts pick plural forms and fill in parameters`() {
    assertEquals("1 wish", english.t(TKey.WishlistsWishCount, "count" to 1))
    assertEquals("3 wishes", english.t(TKey.WishlistsWishCount, "count" to 3))
    assertEquals("Hi Mia!", english.t(TKey.WishlistsGreeting, "name" to "Mia"))
  }

  @Test fun `API errors are translated by their code`() {
    assertEquals(
      "Only 2 still needed.",
      english.errorMessage(ApiException.Server(409, "NOT_ENOUGH_REMAINING", mapOf("remaining" to "2"))))
    assertEquals(german.t(TKey.ErrorsREGISTRATIONDISABLED), german.errorMessage(ApiException.Server(403, "REGISTRATION_DISABLED")))
    assertEquals(english.t(TKey.ErrorsUNKNOWN), english.errorMessage(ApiException.Server(500, "SOMETHING_NEW")))
    assertEquals(english.t(TKey.ErrorsOFFLINE), english.errorMessage(ApiException.Offline()))
  }

  @Test fun `event dates are calendar days`() {
    assertEquals("24.12.2026", german.formatDate("2026-12-24"))
    assertEquals("", german.formatDate(null))
    assertEquals("", german.formatDate("nonsense"))
  }

  @Test fun `sign-up is only closed when the server says so`() {
    fun registration(json: String) = ApiClient.format.decodeFromString<HealthResponse>(json).registration
    assertFalse(registration("""{"ok":true,"version":"1.7.0","registration":false}"""))
    assertTrue(registration("""{"ok":true,"version":"1.7.0","registration":true}"""))
    // Servers before 1.7.0 can't close it.
    assertTrue(registration("""{"ok":true,"version":"1.6.0"}"""))
  }

  @Test fun `emptied fields are sent as null, unset visibility not at all`() {
    assertEquals(
      """{"title":"A","description":null,"eventDate":null}""", ApiClient.format.encodeToString(WishlistInput("A", null, null)))
    assertTrue(""""isPublic":true""" in ApiClient.format.encodeToString(WishlistInput("A", null, null, true)))
    assertTrue(""""price":null""" in ApiClient.format.encodeToString(ItemInput("A", null, null, null, null, 3, 1, emptyList())))
  }

  @Test fun `links lead to their screen`() {
    val list = Destination.SharedList("abcDEF12_-")
    assertEquals(list, DeepLink.destination("https://wishlist.example.com/s/abcDEF12_-"))
    assertEquals(list, DeepLink.destination("whateverwishlist://s/abcDEF12_-"))
    assertEquals(Destination.Overview, DeepLink.destination("https://wishlist.example.com/wishlists"))
    assertEquals(Destination.Status, DeepLink.destination("whateverwishlist://status"))
    assertNull(DeepLink.destination("https://wishlist.example.com/s/short"))
    assertNull(DeepLink.destination("mailto:someone@example.com"))
  }

  @Test fun `share tokens are found in whole messages`() {
    assertEquals("abcDEF12_-", DeepLink.shareToken("Meine Liste: https://wishlist.example.com/s/abcDEF12_-. Danke!"))
    assertEquals("abcDEF12_-", DeepLink.shareToken("wishlist.example.com/s/abcDEF12_-?x=1"))
    assertEquals("abcDEF12_-", DeepLink.shareToken(" abcDEF12_- "))
    assertNull(DeepLink.shareToken("https://shop.example.com/product/12345678"))
    assertNull(DeepLink.shareToken(""))
  }

  @Test fun `shop links are named by what tells them apart`() {
    assertEquals(listOf("a.com", "b.com"), ShopLinks.labels(listOf("https://www.a.com/x", "https://b.com/y")))
    assertEquals(listOf("a.com/x", "a.com/y"), ShopLinks.labels(listOf("https://a.com/x", "https://a.com/y/")))
    assertEquals("https://a.com/x", DeepLink.firstUrl("Look: https://a.com/x."))
  }

  @Test fun `prices are read in German and English notation`() {
    for ((text, value) in listOf(
      "12,99" to 12.99, "12.99" to 12.99, "1.234,56 €" to 1234.56, "$1,234.56" to 1234.56, "5" to 5.0, "" to null,
      "abc" to null, "1.2.3" to null)) assertEquals(text, value, PriceParser.parse(text))
    assertEquals("12,50", PriceParser.format(12.5, Locale.GERMANY))
    assertEquals("1200", PriceParser.format(1200.0, Locale.US))
  }

  private fun item(id: String, day: Int, price: Double? = null, priority: Int = 3, bought: Int = 0) = Item(
    id = id, title = id, price = price, priority = priority, purchasedQuantity = bought, createdAt = "2026-01-0${day}T00:00:00.000Z")

  @Test fun `sorting matches the web app`() {
    val items = listOf(item("b", 1, 5.0, bought = 1), item("a", 2, null, 5), item("ä", 3, 1.0), item("c", 4, 9.0, 5))
    fun ids(sort: ItemSort, boughtLast: Boolean = false) = items.sortedFor(sort, Locale.GERMANY, boughtLast).joinToString("") { it.id }
    assertEquals("cäab", ids(ItemSort.Newest))
    assertEquals("baäc", ids(ItemSort.Oldest))
    assertEquals("cabä".toSet(), ids(ItemSort.Priority).toSet())
    assertEquals("ca", ids(ItemSort.Priority).take(2))
    assertEquals("äbca", ids(ItemSort.PriceAsc))
    assertEquals("cbäa", ids(ItemSort.PriceDesc))
    assertEquals("aäbc", ids(ItemSort.Title))
    assertEquals("aäcb", ids(ItemSort.Title, boughtLast = true))
  }

  @Test fun `an undo by someone else is suspicious`() {
    val purchase = Purchase("1", 1, "Mia", "2026-01-01T00:00:00.000Z")
    assertFalse(purchase.isSuspicious)
    assertFalse(purchase.copy(revertedByName = "mia").isSuspicious)
    assertTrue(purchase.copy(revertedByName = "Ben").isSuspicious)
  }

  @Test fun `server pictures get the server address, other schemes are dropped`() {
    val config = AppConfig("https://wishlist.example.com")
    assertEquals("https://wishlist.example.com/uploads/a.png", config.assetUrl("/uploads/a.png"))
    assertEquals("https://shop.example.com/a.png", config.assetUrl("https://shop.example.com/a.png"))
    assertNull(config.assetUrl("javascript:alert(1)"))
    assertNull(config.assetUrl(null))
  }

  @Test fun `picture types are detected by content`() {
    fun type(vararg bytes: Int) = ImagePreparer.detect(ByteArray(bytes.size) { bytes[it].toByte() })?.second
    assertEquals("jpg", type(0xFF, 0xD8, 0xFF, 0xE0))
    assertEquals("png", type(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0))
    assertEquals("webp", ImagePreparer.detect("RIFF1234WEBPVP8".toByteArray())?.second)
    assertNull(type(1, 2, 3))
  }
}
