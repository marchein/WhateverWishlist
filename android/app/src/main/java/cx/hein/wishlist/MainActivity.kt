package cx.hein.wishlist

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import cx.hein.wishlist.core.DeepLink
import cx.hein.wishlist.ui.AppEnvironment
import cx.hein.wishlist.ui.AppNavigation

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    installSplashScreen()
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    // After a rotation the navigation restores itself; the link was already opened.
    if (savedInstanceState == null) open(intent)
    setContent { AppEnvironment { AppNavigation() } }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    open(intent)
  }

  private fun open(intent: Intent) {
    if (intent.action != Intent.ACTION_VIEW) return
    val destination = intent.dataString?.let(DeepLink::destination) ?: return
    (application as WishlistApplication).model.pendingDestination = destination
  }
}
