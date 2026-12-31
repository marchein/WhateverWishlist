package cx.hein.wishlist.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import cx.hein.wishlist.AppModel
import cx.hein.wishlist.WishlistApplication
import cx.hein.wishlist.core.AppKey
import cx.hein.wishlist.core.DeepLink
import cx.hein.wishlist.core.L10n
import cx.hein.wishlist.core.TKey

val LocalModel = staticCompositionLocalOf<AppModel> { error("No AppModel") }
val LocalL10n = staticCompositionLocalOf<L10n> { error("No L10n") }

@Composable
fun t(key: TKey, vararg params: Pair<String, Any?>): String = LocalL10n.current.t(key, *params)

@Composable
fun t(key: AppKey): String = LocalL10n.current.t(key)

/** Theme, model and texts for one activity. */
@Composable
fun AppEnvironment(content: @Composable () -> Unit) {
  val model = (LocalContext.current.applicationContext as WishlistApplication).model
  val locales = LocalConfiguration.current.locales
  val l10n = remember(locales) { L10n(List(locales.size()) { locales[it] }) }
  model.l10n = l10n
  LaunchedEffect(model) { model.refreshUser() }
  CompositionLocalProvider(LocalModel provides model, LocalL10n provides l10n) { WishlistTheme(content) }
}

/** Opens links: the app's own ones inside the app, shops in a browser tab on top of it. */
fun AppModel.openLink(context: Context, link: String) {
  val destination = if (link.startsWith("${config.webUrl}/")) DeepLink.destination(link) else null
  if (destination != null) {
    pendingDestination = destination
    return
  }
  try {
    CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, link.toUri())
  } catch (_: ActivityNotFoundException) {
    show(l10n.t(TKey.ErrorsUNKNOWN), isError = true)
  }
}

fun AppModel.copyShareLink(context: Context, token: String) {
  try {
    context.getSystemService(ClipboardManager::class.java)
      .setPrimaryClip(ClipData.newPlainText(l10n.t(TKey.DetailPublicLink), config.shareUrl(token)))
    show(l10n.t(TKey.DetailLinkCopied))
  } catch (_: RuntimeException) {
    show(l10n.t(TKey.DetailCopyFailed), isError = true)
  }
}

/** [title] is set when sharing an own list, which adds a short text to the link. */
fun AppModel.shareLink(context: Context, token: String, title: String? = null) {
  val url = config.shareUrl(token)
  val text = if (title == null) url else "${l10n.t(TKey.DetailShareText, "title" to title)}\n$url"
  val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
  context.startActivity(Intent.createChooser(send, l10n.t(TKey.DetailShareDialogTitle)))
}

fun clipboardText(context: Context): String? =
  context.getSystemService(ClipboardManager::class.java).primaryClip
    ?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()?.ifEmpty { null }
