package cx.hein.wishlist

import android.app.Application

class WishlistApplication : Application() {
  /** Shared by the app and the share menu. UI tests replace it to use another server. */
  lateinit var model: AppModel

  override fun onCreate() {
    super.onCreate()
    model = AppModel(this)
  }
}
