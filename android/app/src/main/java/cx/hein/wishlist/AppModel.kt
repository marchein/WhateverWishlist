package cx.hein.wishlist

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import cx.hein.wishlist.core.ApiClient
import cx.hein.wishlist.core.ApiException
import cx.hein.wishlist.core.AppConfig
import cx.hein.wishlist.core.AuthResponse
import cx.hein.wishlist.core.Destination
import cx.hein.wishlist.core.L10n
import cx.hein.wishlist.core.SharedWishlist
import cx.hein.wishlist.core.TokenStore
import cx.hein.wishlist.core.User
import cx.hein.wishlist.core.UserProfile
import cx.hein.wishlist.core.Wishlist
import cx.hein.wishlist.core.WishlistWithItems
import cx.hein.wishlist.ui.StartPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class Toast(val message: String, val isError: Boolean)

/** App-wide state: the signed-in session, the API client, recently loaded lists and transient messages. */
class AppModel(context: Context, val config: AppConfig = AppConfig.current) {
  private val prefs = context.getSharedPreferences("wishlist", Context.MODE_PRIVATE)
  private val tokenStore = TokenStore(prefs)
  val api = ApiClient(config)
  /** Outlives single screens, so saving isn't cancelled when a sheet closes. */
  val scope = MainScope()

  /** Updated by the activities whenever the system language changes. */
  var l10n = L10n(emptyList())

  var token by mutableStateOf(tokenStore.read())
    private set
  var user by mutableStateOf(
    prefs.getString(USER, null)?.let { runCatching { ApiClient.format.decodeFromString<User>(it) }.getOrNull() })
    private set
  val isLoggedIn get() = token != null

  /**
   * Whether the server accepts new accounts, as far as known: remembered from the last answer. Sign-up is only
   * offered once the server said yes, so it never flashes up and disappears again.
   */
  var registrationOpen by mutableStateOf(prefs.getBoolean(REGISTRATION, false))
    private set

  var toast by mutableStateOf<Toast?>(null)
    private set
  private var toastJob: Job? = null

  /** A screen requested by a link, until the navigation has opened it. */
  var pendingDestination by mutableStateOf<Destination?>(null)

  init {
    api.token = token
    api.onUnauthorized = {
      logout()
      show(ApiException.Server(401, "AUTH_REQUIRED"))
    }
  }

  // Session

  suspend fun login(email: String, password: String) = setSession(api.login(email.trim(), password))

  suspend fun register(email: String, password: String, displayName: String) = try {
    setSession(api.register(email.trim(), password, displayName.trim()))
  } catch (error: ApiException.Server) {
    // Closed since the last check.
    if (error.code == "REGISTRATION_DISABLED") rememberRegistration(false)
    throw error
  }

  suspend fun refreshRegistration() {
    // Offline: keep the last known state.
    attemptQuietly { rememberRegistration(api.health().registration) }
  }

  private fun rememberRegistration(open: Boolean) {
    registrationOpen = open
    prefs.edit { putBoolean(REGISTRATION, open) }
  }

  /** Refreshes the cached account (e.g. a changed display name); a revoked session logs out. */
  suspend fun refreshUser() {
    if (!isLoggedIn) return
    attemptQuietly {
      val fresh = api.me()
      if (isLoggedIn) rememberUser(fresh)
    }
  }

  private fun setSession(response: AuthResponse) {
    clearCaches()
    tokenStore.write(response.token)
    rememberUser(response.user)
    api.token = response.token
    token = response.token
  }

  private fun rememberUser(user: User) {
    this.user = user
    prefs.edit { putString(USER, ApiClient.format.encodeToString(user)) }
  }

  fun logout() {
    clearCaches()
    tokenStore.write(null)
    prefs.edit { remove(USER) }
    api.token = null
    token = null
    user = null
  }

  /** Name used when marking items as bought – what was typed last time, or the account name. */
  var buyerName: String
    get() = prefs.getString(BUYER, null) ?: user?.displayName.orEmpty()
    set(value) = prefs.edit { putString(BUYER, value) }

  /** The list something was last added to from the share menu. */
  var lastAddList: String?
    get() = prefs.getString(LAST_LIST, null)
    set(value) = prefs.edit { putString(LAST_LIST, value) }

  // Last loaded lists, shown immediately when a list is opened again while fresh data loads.

  val sharedCache = mutableMapOf<String, SharedWishlist>()
  val ownedCache = mutableMapOf<String, WishlistWithItems>()
  /** Own lists by share token: they open straight in the editor instead of waiting for the share-link lookup. */
  val ownedIds = mutableMapOf<String, String>()
  val profileCache = mutableMapOf<String, UserProfile>()
  private val titles = mutableMapOf<String, String>()

  fun title(token: String): String? = titles[token]

  fun remember(shared: SharedWishlist, token: String) {
    sharedCache[token] = shared
    titles[token] = shared.wishlist.title
    if (shared.isOwner) ownedIds[token] = shared.wishlist.id
  }

  fun remember(list: WishlistWithItems) {
    ownedCache[list.id] = list
    ownedIds[list.shareToken] = list.id
    titles[list.shareToken] = list.title
  }

  /** The start page as last loaded. */
  var startPage: StartPage? = null
    private set

  fun remember(page: StartPage) {
    startPage = page
    remember(page.own)
    page.followed.forEach { titles[it.shareToken] = it.title }
  }

  fun remember(ownLists: List<Wishlist>) = ownLists.forEach {
    ownedIds[it.shareToken] = it.id
    titles[it.shareToken] = it.title
  }

  fun forget(token: String) {
    sharedCache -= token
    ownedIds -= token
  }

  /** Another account must never see data loaded for the previous one. */
  private fun clearCaches() {
    sharedCache.clear()
    ownedCache.clear()
    ownedIds.clear()
    profileCache.clear()
    titles.clear()
    startPage = null
  }

  // Messages

  fun show(message: String, isError: Boolean = false) {
    val next = Toast(message, isError)
    toast = next
    toastJob?.cancel()
    toastJob = scope.launch {
      delay(if (isError) 4000 else 2500)
      if (toast === next) toast = null
    }
  }

  fun show(error: Throwable) = show(l10n.errorMessage(error), isError = true)

  /** Runs [block] and shows its error, if any. Returns whether it succeeded. */
  suspend fun attempt(block: suspend () -> Unit): Boolean = try {
    block()
    true
  } catch (error: CancellationException) {
    throw error
  } catch (error: Exception) {
    show(error)
    false
  }

  private suspend fun attemptQuietly(block: suspend () -> Unit) {
    try {
      block()
    } catch (error: CancellationException) {
      throw error
    } catch (_: Exception) {
    }
  }

  private companion object {
    const val USER = "wishlist.user"
    const val BUYER = "wishlist.guestName"
    const val LAST_LIST = "wishlist.lastAddList"
    const val REGISTRATION = "wishlist.registrationOpen"
  }
}
