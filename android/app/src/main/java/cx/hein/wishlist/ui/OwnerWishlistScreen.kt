package cx.hein.wishlist.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import cx.hein.wishlist.core.AppKey
import cx.hein.wishlist.core.Follower
import cx.hein.wishlist.core.Item
import cx.hein.wishlist.core.ItemSort
import cx.hein.wishlist.core.ShopLinks
import cx.hein.wishlist.core.TKey
import cx.hein.wishlist.core.Wishlist
import cx.hein.wishlist.core.WishlistInput
import cx.hein.wishlist.core.WishlistWithItems
import cx.hein.wishlist.core.sortedFor
import kotlinx.coroutines.launch

/** The owner's view of one wishlist. Intentionally shows nothing about purchases. */
@Composable
fun OwnerWishlistScreen(
  id: String, token: String, sort: ItemSort, onSort: (ItemSort) -> Unit, onPreview: () -> Unit,
) {
  val model = LocalModel.current
  val navigator = LocalNavigator.current
  val l10n = LocalL10n.current
  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  var list by remember { mutableStateOf(model.ownedCache[id]) }
  var refreshing by remember { mutableStateOf(false) }
  var visibilityBusy by remember { mutableStateOf(false) }
  var editingDetails by remember { mutableStateOf(false) }
  var showingFollowers by remember { mutableStateOf(false) }
  var regenerating by remember { mutableStateOf(false) }
  var confirmingDelete by remember { mutableStateOf(false) }
  var deletingItem by remember { mutableStateOf<Item?>(null) }
  /** Null outside of selection mode: several wishes can be ticked and moved together. */
  var selected by remember { mutableStateOf<Set<String>?>(null) }
  var movingItems by remember { mutableStateOf<List<String>?>(null) }
  var moveBusy by remember { mutableStateOf(false) }

  fun update(changed: WishlistWithItems) {
    list = changed
    model.remember(changed)
  }

  suspend fun load() {
    val loaded = model.attempt {
      val fresh = model.api.getWishlist(id)
      update(fresh)
      // Wishes removed meanwhile (e.g. on another device) can't be moved any more.
      val existing = fresh.items.map { it.id }.toSet()
      selected = selected?.intersect(existing)?.takeIf { existing.isNotEmpty() }
    }
    // Keep showing what is there when only the refresh failed.
    if (!loaded && list == null) navigator.home()
  }

  fun setPublic(value: Boolean) {
    val current = list ?: return
    if (visibilityBusy) return
    visibilityBusy = true
    list = current.copy(isPublic = value)
    model.scope.launch {
      val done = model.attempt {
        model.api.setVisibility(id, value)
        val message = if (value) TKey.VisibilityNowPublic else TKey.VisibilityNowPrivate
        model.show(model.l10n.t(message, "title" to current.title))
      }
      list?.let { update(it.copy(isPublic = if (done) value else !value)) }
      visibilityBusy = false
    }
  }

  fun move(itemIds: List<String>, target: Wishlist) {
    if (moveBusy) return
    moveBusy = true
    model.scope.launch {
      model.attempt {
        val moved = model.api.moveItems(id, itemIds, target.id)
        selected = null
        model.show(model.l10n.t(TKey.MoveDone, "count" to moved, "title" to target.title))
      }
      moveBusy = false
      // Also after an error: a wish that no longer exists should disappear from the list.
      load()
    }
  }

  fun delete(item: Item) = model.scope.launch {
    model.attempt {
      model.api.deleteItem(id, item.id)
      list?.let { current -> update(current.copy(items = current.items - item)) }
    }
  }

  LaunchedEffect(id) { load() }
  BackHandler(selected != null) { selected = null }

  val current = list
  val items = remember(current?.items, sort, l10n) {
    current?.items.orEmpty().sortedFor(sort, l10n.locale, boughtLast = false)
  }
  val ticked = selected

  Scaffold(
    topBar = {
      if (ticked != null) {
        SelectionBar(ticked.size, all = ticked.size == items.size, onClose = { selected = null }) {
          selected = if (ticked.size == items.size) emptySet() else items.map { it.id }.toSet()
        }
      } else {
        TopAppBar(
          title = {
            Text(current?.title ?: model.title(token).orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis)
          },
          navigationIcon = { BackButton(navigator::back) },
          actions = {
            IconButton(onPreview, Modifier.testTag("owner.preview"), enabled = current != null) {
              Icon(Icons.Default.Visibility, t(TKey.DetailMenuPreview))
            }
            OwnerMenu(
              enabled = current != null, followers = current?.followerCount ?: 0, onEdit = { editingDetails = true },
              onFollowers = { showingFollowers = true }, onRegenerate = { regenerating = true },
              onDelete = { confirmingDelete = true },
            )
          },
        )
      }
    },
    floatingActionButton = {
      if (current == null || ticked?.isEmpty() == true || moveBusy) return@Scaffold
      ExtendedFloatingActionButton(
        text = { Text(if (ticked != null) t(TKey.MoveHeader, "count" to ticked.size) else t(TKey.DetailAddWish)) },
        icon = { Icon(if (ticked != null) Icons.AutoMirrored.Default.DriveFileMove else Icons.Default.Add, null) },
        onClick = { if (ticked != null) movingItems = ticked.toList() else navigator.editor(id) },
        modifier = Modifier.testTag("owner.fab"),
      )
    },
  ) { padding ->
    PullToRefreshBox(
      refreshing,
      {
        scope.launch {
          refreshing = true
          load()
          refreshing = false
        }
      },
      Modifier.fillMaxSize().padding(padding),
    ) {
      LazyColumn(
        Modifier.fillMaxSize().testTag("owner.list"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        if (current == null) {
          item { Loading() }
          return@LazyColumn
        }
        item(key = "header") { Header(current) }
        item(key = "share") {
          ShareCard(
            current, token, visibilityBusy, ::setPublic, onFollowers = { showingFollowers = true },
            onCopy = { model.copyShareLink(context, token) },
            onShare = { model.shareLink(context, token, current.title) },
          )
        }
        item(key = "wishes") {
          SectionHeader(t(TKey.DetailWishes), items.size) {
            if (items.isNotEmpty() && ticked == null) {
              TextButton({ selected = emptySet() }, Modifier.testTag("owner.select")) { Text(t(TKey.SelectStart)) }
            }
            if (items.isNotEmpty()) SortMenu(sort, onSort)
          }
        }
        if (items.isEmpty()) {
          item(key = "empty") {
            Placeholder(Icons.Default.AutoAwesome, t(TKey.DetailAddFirst), t(TKey.DetailEmptyText))
          }
        }
        items(items, key = { it.id }) { item ->
          OwnerItemRow(
            item, ticked?.contains(item.id), Modifier.animateItem(),
            onClick = {
              if (ticked == null) navigator.editor(id, item.id)
              else selected = if (item.id in ticked) ticked - item.id else ticked + item.id
            },
            onLongClick = { if (ticked == null) selected = setOf(item.id) },
            onMove = { movingItems = listOf(item.id) },
            onDelete = { deletingItem = item },
          )
        }
      }
    }
  }

  movingItems?.let { itemIds ->
    MoveTargetSheet(id, itemIds.size, { movingItems = null }) { move(itemIds, it) }
  }
  if (editingDetails && current != null) {
    EditWishlistSheet(current, { editingDetails = false }) { saved ->
      update(current.copy(title = saved.title, description = saved.description, eventDate = saved.eventDate))
    }
  }
  if (showingFollowers) {
    FollowersSheet(id, { showingFollowers = false }) { count -> list?.let { update(it.copy(followerCount = count)) } }
  }
  if (regenerating && current != null) {
    RegenerateLinkSheet(current, { regenerating = false }) { updated ->
      model.forget(token)
      update(current.copy(shareToken = updated.shareToken))
      navigator.replaceList(updated.shareToken)
      model.show(l10n.t(TKey.DetailRegenerateDone))
    }
  }
  if (confirmingDelete) {
    ConfirmDialog(
      t(TKey.DetailDeleteHeader), t(TKey.DetailDeleteMessage), t(TKey.CommonDelete), { confirmingDelete = false },
    ) {
      model.scope.launch {
        model.attempt {
          model.api.deleteWishlist(id)
          model.forget(token)
          navigator.home()
        }
      }
    }
  }
  deletingItem?.let { item ->
    ConfirmDialog(
      t(TKey.EditorDeleteHeader), t(TKey.EditorDeleteMessage), t(TKey.CommonDelete), { deletingItem = null },
    ) { delete(item) }
  }
}

@Composable
private fun SelectionBar(count: Int, all: Boolean, onClose: () -> Unit, onToggleAll: () -> Unit) = TopAppBar(
  title = { Text(t(TKey.SelectCount, "count" to count)) },
  navigationIcon = { IconButton(onClose) { Icon(Icons.Default.Close, t(TKey.CommonCancel)) } },
  actions = {
    TextButton(onToggleAll, Modifier.testTag("select.all")) { Text(t(if (all) TKey.SelectNone else TKey.SelectAll)) }
  },
)

@Composable
private fun OwnerMenu(
  enabled: Boolean, followers: Int, onEdit: () -> Unit, onFollowers: () -> Unit, onRegenerate: () -> Unit,
  onDelete: () -> Unit,
) {
  var open by remember { mutableStateOf(false) }
  fun choose(action: () -> Unit): () -> Unit = {
    open = false
    action()
  }
  Box {
    IconButton({ open = true }, Modifier.testTag("owner.more"), enabled = enabled) {
      Icon(Icons.Default.MoreVert, t(TKey.DetailMore))
    }
    DropdownMenu(open, { open = false }) {
      MenuItem(t(TKey.DetailMenuEdit), Icons.Default.Edit, onClick = choose(onEdit))
      MenuItem(t(TKey.DetailMenuFollowers, "count" to followers), Icons.Default.Group, onClick = choose(onFollowers))
      MenuItem(
        t(TKey.DetailMenuRegenerate), Icons.Default.Refresh, Modifier.testTag("owner.regenerate"),
        onClick = choose(onRegenerate),
      )
      HorizontalDivider()
      MenuItem(t(TKey.DetailMenuDelete), Icons.Default.Delete, destructive = true, onClick = choose(onDelete))
    }
  }
}

@Composable
private fun Header(list: WishlistWithItems) = Column(
  Modifier.padding(horizontal = 4.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
) {
  Text(list.title, style = MaterialTheme.typography.headlineMedium)
  if (list.eventDate != null) EventDate(list.eventDate)
  if (!list.description.isNullOrEmpty()) {
    Text(list.description, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
  Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(Icons.Default.VisibilityOff, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(
      t(TKey.DetailOwnerHint), style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
private fun ShareCard(
  list: WishlistWithItems, token: String, visibilityBusy: Boolean, onPublic: (Boolean) -> Unit,
  onFollowers: () -> Unit, onCopy: () -> Unit, onShare: () -> Unit,
) = AppCard {
  Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Text(t(TKey.DetailPublicLink), style = MaterialTheme.typography.titleSmall)
    SelectionContainer {
      Text(
        LocalModel.current.config.shareUrl(token), Modifier.testTag("owner.shareUrl"),
        style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace,
      )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      OutlinedButton(onCopy, Modifier.weight(1f)) {
        Icon(Icons.Default.ContentCopy, null, Modifier.padding(end = 6.dp).size(18.dp))
        Text(t(TKey.DetailCopyLink), maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      Button(onShare, Modifier.weight(1f)) {
        Icon(Icons.Default.Share, null, Modifier.padding(end = 6.dp).size(18.dp))
        Text(t(TKey.DetailShare), maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
    Text(
      t(TKey.DetailShareHint), style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    HorizontalDivider()
    val isPublic = list.isPublic == true
    ToggleRow(
      t(TKey.VisibilityLabel), isPublic, onPublic, Modifier.testTag("owner.public"),
      hint = t(if (isPublic) TKey.VisibilityPublicHint else TKey.VisibilityPrivateHint),
      icon = if (isPublic) Icons.Default.Public else Icons.Default.Lock, enabled = !visibilityBusy,
    )
    if (list.followerCount > 0) {
      TextButton(onFollowers, Modifier.testTag("owner.followers")) {
        Icon(Icons.Default.Group, null, Modifier.padding(end = 8.dp).size(18.dp))
        Text(t(TKey.DetailFollowersCount, "count" to list.followerCount))
      }
    }
  }
}

/** [selected] is null outside of selection mode. */
@Composable
private fun OwnerItemRow(
  item: Item, selected: Boolean?, modifier: Modifier, onClick: () -> Unit, onLongClick: () -> Unit,
  onMove: () -> Unit, onDelete: () -> Unit,
) {
  val model = LocalModel.current
  val l10n = LocalL10n.current
  AppCard(modifier) {
    Row(
      Modifier.fillMaxWidth().combinedClickable(onLongClick = onLongClick, onClick = onClick)
        .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      val url = model.config.assetUrl(item.displayImageUrl)
      val thumbnail = @Composable {
        if (url != null) WishImage(url, Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)))
        else Tile(size = 64.dp) { Icon(Icons.Default.CardGiftcard, null, tint = MaterialTheme.colorScheme.primary) }
      }
      if (selected == null && url != null && item.links.isNotEmpty()) LinkedPicture(item, thumbnail) else thumbnail()
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        PriorityStars(item.priority)
        if (!item.notes.isNullOrEmpty()) {
          Text(
            item.notes, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        val details = listOfNotNull(
          item.price?.let { l10n.formatPrice(it, item.currency) },
          "${item.quantity}×".takeIf { item.quantity > 1 },
          item.links.size.takeIf { it > 0 }?.let { t(TKey.DetailLinkCount, "count" to it) },
        ).joinToString(" · ")
        if (details.isNotEmpty()) {
          Text(details, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
      if (selected != null) Checkbox(selected, { onClick() }) else ItemMenu(item, onClick, onMove, onDelete)
    }
  }
}

@Composable
private fun ItemMenu(item: Item, onEdit: () -> Unit, onMove: () -> Unit, onDelete: () -> Unit) {
  val model = LocalModel.current
  val context = LocalContext.current
  var open by remember { mutableStateOf(false) }
  fun choose(action: () -> Unit): () -> Unit = {
    open = false
    action()
  }
  Box {
    IconButton({ open = true }, Modifier.testTag("item.menu.${item.title}")) {
      Icon(Icons.Default.MoreVert, "${t(TKey.DetailMore)}: ${item.title}")
    }
    DropdownMenu(open, { open = false }) {
      MenuItem(t(AppKey.EditWish), Icons.Default.Edit, onClick = choose(onEdit))
      MenuItem(
        t(TKey.MoveToOtherList), Icons.AutoMirrored.Default.DriveFileMove, Modifier.testTag("item.move"),
        onClick = choose(onMove),
      )
      item.links.zip(ShopLinks.labels(item.links)).forEach { (link, label) ->
        MenuItem(label, Icons.AutoMirrored.Default.OpenInNew, onClick = choose { model.openLink(context, link) })
      }
      HorizontalDivider()
      MenuItem(t(TKey.EditorDeleteWish), Icons.Default.Delete, destructive = true, onClick = choose(onDelete))
    }
  }
}

@Composable
private fun EditWishlistSheet(list: WishlistWithItems, onDismiss: () -> Unit, onSaved: (Wishlist) -> Unit) {
  val model = LocalModel.current
  var title by rememberSaveable { mutableStateOf(list.title) }
  var description by rememberSaveable { mutableStateOf(list.description.orEmpty()) }
  var date by rememberSaveable { mutableStateOf(list.eventDate) }
  var busy by remember { mutableStateOf(false) }

  fun save() {
    if (busy || title.isBlank()) return
    busy = true
    model.scope.launch {
      model.attempt {
        onSaved(model.api.updateWishlist(list.id, WishlistInput(title.trim(), description.trim().ifEmpty { null }, date)))
        onDismiss()
      }
      busy = false
    }
  }

  AppSheet(t(TKey.DetailEditHeader), onDismiss, t(TKey.CommonSave), busy, title.isNotBlank(), ::save) {
    val keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
    AppTextField(
      title, { title = it }, t(TKey.DetailEditTitle), Modifier.testTag("editWishlist.title"), maxLength = 120,
      keyboard = keyboard,
    )
    AppTextField(
      description, { description = it }, t(TKey.DetailEditDescription), maxLength = 1000, singleLine = false,
      minLines = 3, keyboard = keyboard,
    )
    EventDateRow(date) { date = it }
  }
}

@Composable
private fun FollowersSheet(listId: String, onDismiss: () -> Unit, onCount: (Int) -> Unit) {
  val model = LocalModel.current
  val l10n = LocalL10n.current
  var followers by remember { mutableStateOf<List<Follower>?>(null) }
  var removing by remember { mutableStateOf<Follower?>(null) }

  LaunchedEffect(listId) {
    val loaded = model.attempt {
      followers = model.api.listFollowers(listId).also { onCount(it.size) }
    }
    if (!loaded) onDismiss()
  }

  AppSheet(t(TKey.DetailFollowersTitle), onDismiss) {
    val shown = followers
    if (shown == null) {
      Loading()
    } else {
      if (shown.isEmpty()) Text(t(TKey.DetailFollowersEmpty), color = MaterialTheme.colorScheme.onSurfaceVariant)
      shown.forEach { follower ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          InitialTile(follower.displayName, 40.dp)
          Column(Modifier.weight(1f)) {
            Text(follower.displayName, style = MaterialTheme.typography.titleMedium)
            Text(
              t(TKey.DetailFollowersSince, "date" to l10n.formatDate(follower.followedAt)),
              style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          IconButton({ removing = follower }) {
            Icon(
              Icons.Default.PersonRemove, "${t(TKey.DetailFollowersRemove)}: ${follower.displayName}",
              tint = MaterialTheme.colorScheme.error,
            )
          }
        }
      }
    }
    Text(
      t(TKey.DetailFollowersHint), Modifier.padding(bottom = 16.dp), style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }

  removing?.let { follower ->
    ConfirmDialog(
      t(TKey.DetailFollowersRemoveHeader, "name" to follower.displayName), t(TKey.DetailFollowersRemoveMessage),
      t(TKey.DetailFollowersRemove), { removing = null },
    ) {
      model.scope.launch {
        model.attempt {
          model.api.removeFollower(listId, follower.userId)
          followers = followers.orEmpty().filter { it.userId != follower.userId }.also { onCount(it.size) }
        }
      }
    }
  }
}

@Composable
private fun RegenerateLinkSheet(list: WishlistWithItems, onDismiss: () -> Unit, onDone: (Wishlist) -> Unit) {
  val model = LocalModel.current
  /** Followers are kept unless the owner switches the toggle off. */
  var keepFollowers by rememberSaveable { mutableStateOf(true) }
  var busy by remember { mutableStateOf(false) }

  fun confirm() {
    if (busy) return
    busy = true
    model.scope.launch {
      model.attempt {
        val updated = model.api.regenerateShareToken(list.id, keepFollowers)
        onDismiss()
        onDone(updated)
      }
      busy = false
    }
  }

  AppSheet(t(TKey.DetailRegenerateHeader), onDismiss, t(TKey.DetailRegenerateConfirm), busy, onConfirm = ::confirm) {
    Text(t(TKey.DetailRegenerateMessage))
    ToggleRow(
      t(TKey.DetailRegenerateKeepFollowers), keepFollowers, { keepFollowers = it }, icon = Icons.Default.Group,
      hint = if (list.followerCount > 0) t(TKey.DetailFollowersCount, "count" to list.followerCount) else null,
    )
    Text(
      t(if (keepFollowers) TKey.DetailRegenerateKeepHint else TKey.DetailRegenerateRemoveHint),
      style = MaterialTheme.typography.bodyMedium,
      color = if (keepFollowers) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.tertiary,
    )
    if (list.isPublic == true && !keepFollowers) {
      Text(
        t(TKey.DetailRegeneratePublicHint), style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

/** Lets the owner choose the list wishes are moved to; a new list can be created on the spot. */
@Composable
fun MoveTargetSheet(sourceId: String, count: Int, onDismiss: () -> Unit, onChoose: (Wishlist) -> Unit) {
  val model = LocalModel.current
  var lists by remember { mutableStateOf<List<Wishlist>?>(null) }
  var newTitle by rememberSaveable { mutableStateOf("") }
  var busy by remember { mutableStateOf(false) }

  LaunchedEffect(sourceId) {
    if (!model.attempt { lists = model.api.listWishlists().filter { it.id != sourceId } }) onDismiss()
  }

  fun choose(list: Wishlist) {
    onDismiss()
    onChoose(list)
  }

  fun create() {
    if (busy || newTitle.isBlank()) return
    busy = true
    model.scope.launch {
      model.attempt { choose(model.api.createWishlist(WishlistInput(newTitle.trim(), null, null))) }
      busy = false
    }
  }

  AppSheet(t(TKey.MoveHeader, "count" to count), onDismiss) {
    val shown = lists
    if (shown == null) {
      Loading()
      return@AppSheet
    }
    Text(
      t(if (shown.isEmpty()) TKey.MoveEmpty else TKey.MoveHint), style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    shown.forEach { WishlistRow(it.title, listDetails(it.itemCount, it.eventDate), { if (!busy) choose(it) }) }
    Text(t(TKey.WishlistsNew), style = MaterialTheme.typography.titleSmall)
    Row(
      Modifier.padding(bottom = 16.dp), verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      AppTextField(
        newTitle, { newTitle = it }, null, Modifier.weight(1f).testTag("move.newTitle"), maxLength = 120,
        placeholder = t(TKey.MoveNewPlaceholder),
        keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), onDone = ::create,
      )
      BusyButton(t(TKey.WishlistsCreate), busy, enabled = newTitle.isNotBlank(), onClick = ::create)
    }
  }
}
