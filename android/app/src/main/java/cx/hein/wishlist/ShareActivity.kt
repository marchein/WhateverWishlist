package cx.hein.wishlist

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.net.toUri
import cx.hein.wishlist.core.DeepLink
import cx.hein.wishlist.ui.AppEnvironment
import cx.hein.wishlist.ui.ShareScreen

/** "Add to wishlist" in the share menu of browsers and shop apps. */
class ShareActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    // Some apps put the product name in the subject and only the link in the text.
    val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
    val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim().orEmpty()

    // A shared wishlist is opened, not added as a wish.
    val webUrl = (application as WishlistApplication).model.config.webUrl
    val link = DeepLink.firstUrl(text)
    if (link != null && link.startsWith("$webUrl/s/") && DeepLink.destination(link) != null) {
      startActivity(Intent(Intent.ACTION_VIEW, link.toUri(), this, MainActivity::class.java))
      finish()
      return
    }

    val input = if (subject.isEmpty() || subject in text) text else "$subject $text".trim()
    setContent { AppEnvironment { ShareScreen(input, onClose = ::finish) } }
  }
}
