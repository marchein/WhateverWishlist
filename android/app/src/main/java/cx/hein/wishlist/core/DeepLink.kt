package cx.hein.wishlist.core

import java.net.URI

/** Screens the app can open from a link (the web app's routes). */
sealed interface Destination {
  data class SharedList(val token: String) : Destination
  data object Overview : Destination
  data object Status : Destination
}

/**
 * Understands https://host/s/<token>, /wishlists and /status, the same paths below whateverwishlist://,
 * whole messages containing such a link, and bare tokens.
 */
object DeepLink {
  const val SCHEME = "whateverwishlist"
  private val token = Regex("[A-Za-z0-9_-]{8,128}")

  fun destination(link: String): Destination? {
    val uri = runCatching { URI(link.trim()) }.getOrNull() ?: return null
    val path = uri.path.orEmpty().split('/').filter(String::isNotEmpty)
    val parts = when (uri.scheme?.lowercase()) {
      SCHEME -> listOfNotNull(uri.authority?.ifEmpty { null }) + path
      "http", "https" -> path
      else -> return null
    }
    val index = parts.lastIndexOf("s")
    parts.getOrNull(index + 1)?.takeIf { index >= 0 && token.matches(it) }?.let { return Destination.SharedList(it) }
    return when (parts.firstOrNull()?.lowercase()) {
      "wishlists" -> Destination.Overview
      "status" -> Destination.Status
      else -> null
    }
  }

  fun shareToken(text: String): String? {
    val trimmed = text.trim()
    for (word in trimmed.split(Regex("\\s+"))) {
      val start = Regex("(https?|$SCHEME)://", RegexOption.IGNORE_CASE).find(word)?.range?.first
      val link = if (start != null) word.substring(start) else "https://$word"
      val list = destination(link.trimEnd('.', ',', ';', ':', '!', '?', ')', '>', '"', '\'')) as? Destination.SharedList
      if (list != null) return list.token
    }
    return trimmed.takeIf(token::matches)
  }

  /** The first web link in a text shared from another app. */
  fun firstUrl(text: String): String? =
    Regex("https?://\\S+", RegexOption.IGNORE_CASE).find(text)?.value?.trimEnd('.', ',', ')', '>', '"', '\'')
}

object ShopLinks {
  /** "https://www.shop.com/x" → "shop.com" */
  fun host(link: String): String =
    runCatching { URI(link).host }.getOrNull()?.removePrefix("www.")
      ?: link.substringAfter("://").substringBefore('/').removePrefix("www.").ifEmpty { link }

  /** Names each link by its shop; links to the same shop also show what differs, e.g. "shop.com/red". */
  fun labels(links: List<String>): List<String> {
    val hosts = links.map(::host)
    return links.zip(hosts) { link, host ->
      if (hosts.count { it == host } < 2) return@zip host
      val full = link.substringAfter("://").removePrefix("www.").substringBefore('#').removeSuffix("/")
      // The end of an address tells products apart; shops often start them all the same way.
      if (full.length > 45) "$host/…${full.takeLast(20)}" else full
    }
  }
}
