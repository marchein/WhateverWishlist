package cx.hein.wishlist.core

import cx.hein.wishlist.BuildConfig

/** Server settings baked in at build time (android/gradle.properties). Origins have no trailing slash. */
data class AppConfig(val serverUrl: String, val webUrl: String = serverUrl) {
  val apiUrl get() = "$serverUrl/api"

  /** Uploaded and cached images are stored as server-relative paths ("/uploads/…", "/_cache/…"). */
  fun assetUrl(value: String?): String? {
    val url = value?.trim().orEmpty()
    return when {
      url.startsWith("/uploads/") || url.startsWith("/_cache/") -> serverUrl + url
      url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true) -> url
      else -> null
    }
  }

  fun shareUrl(token: String) = "$webUrl/s/$token"

  companion object {
    val current = AppConfig(BuildConfig.SERVER_URL, BuildConfig.WEB_URL)
  }
}
