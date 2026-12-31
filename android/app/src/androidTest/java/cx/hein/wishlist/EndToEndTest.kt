package cx.hein.wishlist

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.core.net.toUri
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cx.hein.wishlist.core.ApiClient
import cx.hein.wishlist.core.AppConfig
import cx.hein.wishlist.core.ItemInput
import cx.hein.wishlist.core.PreparedImage
import cx.hein.wishlist.core.Wishlist
import cx.hein.wishlist.core.WishlistInput
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Drives the app against the real backend: BuildConfig.SERVER_URL with open sign-up, and the same host on the
 * next port with ALLOW_REGISTRATION=false (see .github/workflows/android.yml). Takes screenshots on the way.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class EndToEndTest {
  @get:Rule val compose = createEmptyComposeRule()

  private val instrumentation = InstrumentationRegistry.getInstrumentation()
  private val app = instrumentation.targetContext.applicationContext as WishlistApplication
  private val open = AppConfig.current
  private val closed = AppConfig(open.serverUrl.replace(":3000", ":3001"))
  private var scenario: ActivityScenario<*>? = null

  @Before fun reset() {
    app.getSharedPreferences("wishlist", 0).edit().clear().commit()
    use(open)
  }

  @After fun close() {
    scenario?.close()
    shell("cmd uimode night no")
  }

  private fun use(config: AppConfig) = instrumentation.runOnMainSync { app.model = AppModel(app, config) }

  private fun launch(intent: Intent = Intent(app, MainActivity::class.java)) {
    scenario = ActivityScenario.launch<MainActivity>(intent)
  }

  private fun shell(command: String) =
    ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes() }

  private fun screenshot(name: String) {
    compose.waitForIdle()
    Thread.sleep(700)
    val dir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let(::File)
      ?: app.getExternalFilesDir(null)!!
    dir.mkdirs()
    File(dir, "$name.png").outputStream().use {
      instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it)
    }
  }

  private fun waitForTag(tag: String) = compose.waitUntil(20_000) {
    compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
  }
  private fun waitForText(text: String) = compose.waitUntilAtLeastOneExists(hasText(text, substring = true), 20_000)
  private fun tap(tag: String) {
    waitForTag(tag)
    compose.onNodeWithTag(tag).performClick()
  }

  // Test data, created through the app's own API client.

  private class Account(val api: ApiClient, val email: String, val name: String)

  private fun account(name: String) = runBlocking {
    val email = "${name.lowercase()}-${UUID.randomUUID()}@example.com"
    val api = ApiClient(open)
    api.token = api.register(email, PASSWORD, name).token
    Account(api, email, name)
  }

  private fun picture(color: Int): PreparedImage {
    val bitmap = Bitmap.createBitmap(600, 400, Bitmap.Config.ARGB_8888)
    Canvas(bitmap).apply {
      drawColor(Color.WHITE)
      drawCircle(300f, 200f, 150f, Paint().also { it.color = color })
    }
    val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    return PreparedImage(bytes, "image/png", "png")
  }

  private fun birthday(owner: Account): Wishlist = runBlocking {
    val list = owner.api.createWishlist(WishlistInput("Birthday", "Surprise me!", "2027-05-04", true))
    val image = owner.api.uploadImage(picture(Color.rgb(230, 90, 60))).url
    owner.api.createItem(list.id, ItemInput(
      "Headphones", "Black, please", image, 129.99, "EUR", 5, 1, listOf("https://www.example.com/headphones")))
    owner.api.createItem(list.id, ItemInput("Wine glasses", null, null, 8.5, "EUR", 2, 6, emptyList()))
    list
  }

  private fun login(account: Account) {
    waitForTag("login.email")
    compose.onNodeWithTag("login.email").performTextInput(account.email)
    compose.onNodeWithTag("login.password").performTextInput(PASSWORD)
    compose.onNodeWithTag("login.password").performImeAction()
  }

  private fun openList(list: Wishlist) = launch(
    Intent(Intent.ACTION_VIEW, "whateverwishlist://s/${list.shareToken}".toUri(), app, MainActivity::class.java))

  @Test fun signUpIsHiddenWhenTheServerIsClosed() {
    use(closed)
    launch()
    waitForTag("login.submit")
    runBlocking { app.model.refreshRegistration() }
    assertFalse(app.model.registrationOpen)
    compose.onNodeWithTag("login.tab.register").assertDoesNotExist()
    compose.onNodeWithTag("login.name").assertDoesNotExist()
    screenshot("01-login-registration-closed")
  }

  @Test fun signUpDisappearsWhenTheServerCloses() {
    runBlocking { app.model.refreshRegistration() }
    assertTrue(app.model.registrationOpen)
    // A new start remembers the open sign-up, then learns that it was closed.
    use(closed)
    assertTrue(app.model.registrationOpen)
    launch()
    compose.waitUntil(20_000) { !app.model.registrationOpen }
    compose.onNodeWithTag("login.tab.register").assertDoesNotExist()
  }

  @Test fun createAccountListAndWish() {
    launch()
    tap("login.tab.register")
    waitForTag("login.name")
    screenshot("02-register")
    compose.onNodeWithTag("login.name").performTextInput("Mia")
    compose.onNodeWithTag("login.email").performTextInput("mia-${UUID.randomUUID()}@example.com")
    compose.onNodeWithTag("login.password").performTextInput(PASSWORD)
    compose.onNodeWithTag("login.submit").performScrollTo().performClick()

    tap("wishlists.createFirst")
    waitForTag("createWishlist.title")
    compose.onNodeWithTag("createWishlist.title").performTextInput("Christmas")
    screenshot("03-create-list")
    compose.onNodeWithTag("sheet.confirm").performClick()

    tap("owner.fab")
    waitForTag("editor.title")
    compose.onNodeWithTag("editor.title").performScrollTo().performTextInput("A good book")
    compose.onNodeWithTag("editor.price").performScrollTo().performTextInput("12,50")
    compose.onNodeWithTag("editor.newLink").performScrollTo().performTextInput("books.example.com/1")
    screenshot("04-editor")
    compose.onNodeWithTag("editor.save").performClick()
    waitForTag("owner.list")
    compose.waitUntil(20_000) { app.model.ownedCache.values.any { list -> list.items.any { it.title == "A good book" && it.price == 12.5 && it.links == listOf("https://books.example.com/1") } } }
  }

  @Test fun ownerManagesList() {
    val owner = account("Olivia")
    val list = birthday(owner)
    runBlocking { owner.api.createWishlist(WishlistInput("Christmas", null, "2027-12-24")) }
    launch()
    login(owner)
    waitForText("Birthday")
    screenshot("05-start")
    compose.onNodeWithText("Birthday").performClick()
    waitForTag("owner.shareUrl")
    waitForText("Headphones")
    screenshot("06-owner")

    // Preview as guest, back to editing.
    tap("owner.preview")
    tap("guest.exitPreview")

    // Move one wish to the other list.
    waitForTag("owner.list")
    compose.onNodeWithTag("owner.list").performScrollToNode(hasTestTag("item.menu.Wine glasses"))
    tap("item.menu.Wine glasses")
    tap("item.move")
    waitForText("Christmas")
    screenshot("07-move")
    compose.onNodeWithText("Christmas").performClick()
    compose.waitUntil(20_000) { runBlocking { owner.api.getWishlist(list.id).items.size == 1 } }

    // A new share link replaces the old one.
    tap("owner.more")
    tap("owner.regenerate")
    tap("sheet.confirm")
    compose.waitUntil(20_000) { runBlocking { owner.api.getWishlist(list.id).shareToken != list.shareToken } }
    val token = runBlocking { owner.api.getWishlist(list.id).shareToken }
    compose.waitUntilAtLeastOneExists(hasTestTag("owner.shareUrl") and hasText(token, substring = true), 20_000)
  }

  @Test fun guestBuysAndUndoes() {
    val list = birthday(account("Olivia"))
    openList(list)
    waitForText("Olivia")
    screenshot("08-guest")
    compose.onNodeWithTag("guest.list").performScrollToNode(hasTestTag("buy.Wine glasses"))
    compose.onNodeWithTag("buy.Wine glasses").performClick()
    waitForTag("buyer.name")
    compose.onNodeWithTag("buyer.name").performTextReplacement("Ben")
    compose.onNodeWithTag("quantity.more").performClick()
    screenshot("09-buy")
    compose.onNodeWithTag("sheet.confirm").performClick()
    waitForText("2 of 6")
    compose.onNodeWithTag("guest.list").performScrollToNode(hasTestTag("history.Wine glasses"))
    compose.onNodeWithTag("history.Wine glasses").performClick()
    compose.onNodeWithTag("guest.list").performScrollToNode(hasTestTag("undo.Ben"))
    screenshot("10-history")
    compose.onNodeWithTag("undo.Ben").performClick()
    waitForTag("buyer.name")
    compose.onNodeWithTag("sheet.confirm").performClick()
    compose.waitUntil(20_000) { compose.onAllNodesWithTag("undo.Ben").fetchSemanticsNodes().isEmpty() }
  }

  @Test fun memberFollowsPersonFromSharedList() {
    val owner = account("Olivia")
    val member = account("Ben")
    val list = birthday(owner)
    openList(list)
    tap("guest.login")
    login(member)
    tap("guest.follow")
    compose.waitUntil(20_000) { app.model.sharedCache[list.shareToken]?.isFollowing == true }
    compose.onNodeWithTag("guest.owner").performClick()
    tap("profile.follow")
    compose.waitUntil(20_000) { app.model.profileCache.values.any { it.isFollowing } }
    screenshot("11-profile")
  }

  @Test fun shareMenuAddsWish() {
    val owner = account("Olivia")
    val list = birthday(owner)
    runBlocking { app.model.login(owner.email, PASSWORD) }
    scenario = ActivityScenario.launch<ShareActivity>(
      Intent(app, ShareActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, "Example shop https://example.com/"))
    waitForTag("share.add")
    // Works with and without internet access: the shared text is the fallback.
    compose.waitUntil(60_000) { runCatching { compose.onNodeWithTag("share.add").assertIsEnabled() }.isSuccess }
    screenshot("12-share")
    compose.onNodeWithTag("share.add").performClick()
    compose.waitUntil(20_000) { runBlocking { owner.api.getWishlist(list.id).items.size == 3 } }
  }

  @Test fun darkMode() {
    shell("cmd uimode night yes")
    val owner = account("Olivia")
    val list = birthday(owner)
    openList(list)
    waitForText("Headphones")
    screenshot("13-guest-dark")
  }

  private companion object {
    const val PASSWORD = "secret-password"
  }
}
