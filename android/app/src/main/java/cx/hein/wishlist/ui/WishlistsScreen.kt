package cx.hein.wishlist.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cx.hein.wishlist.core.AppKey
import cx.hein.wishlist.core.FollowedUser
import cx.hein.wishlist.core.FollowedWishlist
import cx.hein.wishlist.core.TKey
import cx.hein.wishlist.core.Wishlist
import cx.hein.wishlist.core.WishlistInput
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

@Composable
fun WishlistsScreen() {
  val model = LocalModel.current
  val navigator = LocalNavigator.current
  val l10n = LocalL10n.current
  val scope = rememberCoroutineScope()

  var data by remember { mutableStateOf(model.startPage) }
  var loading by remember { mutableStateOf(true) }
  var refreshing by remember { mutableStateOf(false) }
  var creating by remember { mutableStateOf(false) }
  var openingLink by remember { mutableStateOf(false) }
  var confirmingLogout by remember { mutableStateOf(false) }

  suspend fun load() {
    model.attempt {
      coroutineScope {
        val own = async { model.api.listWishlists() }
        val followed = async { model.api.listFollowedWishlists() }
        val people = async { model.api.listFollowedUsers() }
        data = StartPage(own.await(), followed.await(), people.await()).also(model::remember)
      }
    }
    loading = false
  }

  fun unfollow(list: FollowedWishlist) = model.scope.launch {
    model.attempt {
      model.api.setFollowing(list.shareToken, false)
      // Reload: a public list stays when the user also follows its owner.
      load()
      model.show(l10n.t(TKey.WishlistsUnfollowed, "title" to list.title))
    }
  }

  LaunchedEffect(Unit) { load() }

  val greeting = t(TKey.WishlistsGreeting, "name" to model.user?.displayName.orEmpty())
  val page = data
  Scaffold(
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text(t(TKey.AppTitle), maxLines = 1)
            Text(
              greeting, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        },
        actions = { AccountMenu(onOpenLink = { openingLink = true }, onLogout = { confirmingLogout = true }) },
      )
    },
    floatingActionButton = {
      if (page != null && !page.isEmpty) {
        ExtendedFloatingActionButton(
          text = { Text(t(TKey.WishlistsNew)) },
          icon = { Icon(Icons.Default.Add, null) },
          onClick = { creating = true },
          modifier = Modifier.testTag("wishlists.add"),
        )
      }
    },
  ) { padding ->
    PullToRefreshBox(
      isRefreshing = refreshing,
      onRefresh = {
        scope.launch {
          refreshing = true
          load()
          refreshing = false
        }
      },
      modifier = Modifier.fillMaxSize().padding(padding),
    ) {
      LazyColumn(
        Modifier.fillMaxSize().testTag("wishlists"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        when {
          page == null && loading -> item { Loading() }
          page == null || page.isEmpty -> item {
            Placeholder(Icons.Default.CardGiftcard, greeting, t(TKey.WishlistsEmptyText)) {
              Button({ creating = true }, Modifier.testTag("wishlists.createFirst")) { Text(t(TKey.WishlistsCreateFirst)) }
              TextButton({ openingLink = true }) { Text(t(AppKey.OpenLinkTitle)) }
            }
          }
          else -> {
            ownLists(page.own, onCreate = { creating = true })
            followedLists(page.followed) { unfollow(it) }
            people(page.people)
          }
        }
      }
    }
  }

  if (creating) {
    CreateWishlistSheet({ creating = false }) { list ->
      model.remember(listOf(list))
      navigator.list(list.shareToken)
    }
  }
  if (openingLink) OpenLinkSheet { openingLink = false }
  if (confirmingLogout) {
    ConfirmDialog("${t(TKey.CommonLogout)}?", null, t(TKey.CommonLogout), { confirmingLogout = false }) { model.logout() }
  }
}

/** What the start page shows; kept by the model so that going back to it shows the lists at once. */
data class StartPage(val own: List<Wishlist>, val followed: List<FollowedWishlist>, val people: List<FollowedUser>) {
  val isEmpty get() = own.isEmpty() && followed.isEmpty() && people.isEmpty()
}

private fun LazyListScope.ownLists(lists: List<Wishlist>, onCreate: () -> Unit) {
  item(key = "own") { SectionHeader(t(TKey.WishlistsTitle), lists.size) }
  if (lists.isEmpty()) {
    item(key = "own.empty") {
      TextButton(onCreate) { Text(t(TKey.WishlistsCreateFirst)) }
    }
  }
  items(lists, key = { "own.${it.id}" }) { list ->
    val model = LocalModel.current
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    WishlistRow(list.title, listDetails(list.itemCount, list.eventDate), { navigator.list(list.shareToken) }, isPublic = list.isPublic) { close ->
      MenuItem(t(TKey.DetailShare), Icons.Default.Share) {
        close()
        model.shareLink(context, list.shareToken, list.title)
      }
      MenuItem(t(TKey.DetailCopyLink), Icons.Default.ContentCopy) {
        close()
        model.copyShareLink(context, list.shareToken)
      }
    }
  }
}

private fun LazyListScope.followedLists(lists: List<FollowedWishlist>, onUnfollow: (FollowedWishlist) -> Unit) {
  item(key = "followed") { SectionHeader(t(TKey.WishlistsFollowed), lists.size) }
  if (lists.isEmpty()) {
    item(key = "followed.empty") {
      Text(
        t(TKey.WishlistsFollowedEmpty), Modifier.padding(horizontal = 4.dp),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
  items(lists, key = { "followed.${it.id}" }) { list ->
    val navigator = LocalNavigator.current
    val owner = t(TKey.WishlistsOwnerName, "name" to list.ownerName)
    // Lists shown because of their owner go away by unfollowing that person instead.
    val menu: @Composable (() -> Unit) -> Unit = { close ->
      MenuItem(t(TKey.WishlistsUnfollow), Icons.Default.BookmarkRemove, destructive = true) {
        close()
        onUnfollow(list)
      }
    }
    WishlistRow(
      list.title, "$owner · ${listDetails(list.itemCount, list.eventDate)}", { navigator.list(list.shareToken) },
      person = list.ownerName, menu = menu.takeIf { list.followedVia != "user" },
    )
  }
}

private fun LazyListScope.people(people: List<FollowedUser>) {
  if (people.isEmpty()) return
  item(key = "people") { SectionHeader(t(TKey.WishlistsPeople), people.size) }
  items(people, key = { "person.${it.id}" }) { person ->
    val navigator = LocalNavigator.current
    WishlistRow(
      person.displayName, t(TKey.WishlistsListCount, "count" to person.wishlistCount),
      { navigator.profile(person.id) }, person = person.displayName,
    )
  }
}

/** "3 wishes · 24 Dec 2026" */
@Composable
fun listDetails(itemCount: Int?, eventDate: String?): String = listOf(
  t(TKey.WishlistsWishCount, "count" to (itemCount ?: 0)), LocalL10n.current.formatDate(eventDate),
).filter(String::isNotEmpty).joinToString(" · ")

/** A wishlist (or person) in a list. [menu] gets a function that closes it. */
@Composable
fun WishlistRow(
  title: String, details: String, onClick: () -> Unit, person: String? = null, isPublic: Boolean? = null,
  menu: (@Composable (close: () -> Unit) -> Unit)? = null,
) = AppCard(onClick = onClick) {
  Row(
    Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = if (menu == null) 16.dp else 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    if (person != null) InitialTile(person)
    else Tile { Icon(Icons.Default.CardGiftcard, null, tint = MaterialTheme.colorScheme.primary) }
    Column(Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
      Text(details, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      if (isPublic != null) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          Icon(
            if (isPublic) Icons.Default.Public else Icons.Default.Lock, null, Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            t(if (isPublic) TKey.VisibilityPublic else TKey.VisibilityPrivate),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
    if (menu != null) {
      var open by remember { mutableStateOf(false) }
      Box {
        IconButton({ open = true }) { Icon(Icons.Default.MoreVert, "${t(TKey.DetailMore)}: $title") }
        DropdownMenu(open, { open = false }) { menu { open = false } }
      }
    }
  }
}

@Composable
private fun AccountMenu(onOpenLink: () -> Unit, onLogout: () -> Unit) {
  val model = LocalModel.current
  val navigator = LocalNavigator.current
  var open by remember { mutableStateOf(false) }
  Box {
    IconButton({ open = true }, Modifier.testTag("wishlists.account")) {
      Icon(Icons.Default.AccountCircle, t(AppKey.Account))
    }
    DropdownMenu(open, { open = false }) {
      model.user?.let { user ->
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
          Text(user.displayName, style = MaterialTheme.typography.titleSmall)
          Text(user.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        HorizontalDivider()
      }
      MenuItem(t(AppKey.OpenLinkTitle), Icons.Default.Link) {
        open = false
        onOpenLink()
      }
      MenuItem(t(TKey.StatusTitle), Icons.Outlined.Info) {
        open = false
        navigator.status()
      }
      HorizontalDivider()
      MenuItem(
        t(TKey.CommonLogout), Icons.AutoMirrored.Default.Logout, Modifier.testTag("wishlists.logout"), destructive = true,
      ) {
        open = false
        onLogout()
      }
    }
  }
}

@Composable
private fun CreateWishlistSheet(onDismiss: () -> Unit, onCreated: (Wishlist) -> Unit) {
  val model = LocalModel.current
  var title by rememberSaveable { mutableStateOf("") }
  var date by rememberSaveable { mutableStateOf<String?>(null) }
  var isPublic by rememberSaveable { mutableStateOf(false) }
  var busy by remember { mutableStateOf(false) }

  fun submit() {
    if (busy) return
    if (title.isBlank()) return model.show(model.l10n.t(TKey.WishlistsTitleRequired), isError = true)
    busy = true
    model.scope.launch {
      model.attempt {
        val list = model.api.createWishlist(WishlistInput(title.trim(), null, date, isPublic))
        onDismiss()
        onCreated(list)
      }
      busy = false
    }
  }

  AppSheet(t(TKey.WishlistsNew), onDismiss, t(TKey.WishlistsCreate), busy, title.isNotBlank(), ::submit) {
    AppTextField(
      title, { title = it }, t(TKey.DetailEditTitle), Modifier.testTag("createWishlist.title"), maxLength = 120,
      placeholder = t(TKey.WishlistsTitlePlaceholder), supporting = t(TKey.WishlistsCreateHint),
      keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), onDone = ::submit,
    )
    EventDateRow(date) { date = it }
    ToggleRow(
      t(TKey.VisibilityLabel), isPublic, { isPublic = it },
      hint = t(if (isPublic) TKey.VisibilityPublicHint else TKey.VisibilityPrivateHint),
      icon = if (isPublic) Icons.Default.Public else Icons.Default.Lock,
    )
  }
}
