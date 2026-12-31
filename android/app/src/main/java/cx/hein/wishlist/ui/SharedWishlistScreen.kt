package cx.hein.wishlist.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import cx.hein.wishlist.core.DateStyle
import cx.hein.wishlist.core.Item
import cx.hein.wishlist.core.ItemFilter
import cx.hein.wishlist.core.ItemSort
import cx.hein.wishlist.core.Purchase
import cx.hein.wishlist.core.SharedWishlist
import cx.hein.wishlist.core.ShopLinks
import cx.hein.wishlist.core.TKey
import cx.hein.wishlist.core.sortedFor
import kotlinx.coroutines.launch

/**
 * Everything behind a share link. Owners get their editor (without purchase data); everyone else the guest
 * view where wishes can be marked as bought.
 */
@Composable
fun SharedWishlistScreen(token: String) {
  val model = LocalModel.current
  var data by remember(token) { mutableStateOf(model.sharedCache[token]) }
  var notFound by remember(token) { mutableStateOf(false) }
  /** Owner only: show the guest layout. Purchases stay hidden because the API omits them for owners. */
  var previewing by rememberSaveable(token) { mutableStateOf(false) }
  var sort by rememberSaveable { mutableStateOf(ItemSort.Newest) }

  // Known own lists open in the editor right away instead of waiting for the share-link lookup.
  val current = data
  val ownerId = when {
    current != null -> current.wishlist.id.takeIf { current.isOwner }
    notFound || !model.isLoggedIn -> null
    else -> model.ownedIds[token]
  }

  suspend fun load() {
    val loaded = model.attempt {
      data = model.api.getShared(token).also { model.remember(it, token) }
    }
    notFound = !loaded
    if (!loaded) {
      data = null
      model.forget(token)
    }
  }

  LaunchedEffect(token, model.isLoggedIn) {
    // The editor loads its own data.
    if (ownerId == null || previewing) load()
  }

  if (ownerId != null && !previewing) {
    OwnerWishlistScreen(ownerId, token, sort, { sort = it }) {
      model.scope.launch {
        // Refresh first, to show wishes added meanwhile.
        load()
        if (data?.isOwner == true) previewing = true
      }
    }
  } else {
    BackHandler(previewing) { previewing = false }
    GuestWishlist(
      token, data, notFound, sort, { sort = it }, reload = ::load, onExitPreview = { previewing = false },
      onChange = { changed ->
        data = changed
        model.remember(changed, token)
      },
    )
  }
}

@Composable
private fun GuestWishlist(
  token: String, data: SharedWishlist?, notFound: Boolean, sort: ItemSort, onSort: (ItemSort) -> Unit,
  reload: suspend () -> Unit, onExitPreview: () -> Unit, onChange: (SharedWishlist) -> Unit,
) {
  val model = LocalModel.current
  val navigator = LocalNavigator.current
  val l10n = LocalL10n.current
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var filter by rememberSaveable { mutableStateOf(ItemFilter.All) }
  var refreshing by remember { mutableStateOf(false) }
  var busyItem by remember { mutableStateOf<String?>(null) }
  var followBusy by remember { mutableStateOf(false) }
  var buying by remember { mutableStateOf<Item?>(null) }
  var undoing by remember { mutableStateOf<Pair<Item, Purchase>?>(null) }
  var loggingIn by remember { mutableStateOf(false) }

  val isOwner = data?.isOwner == true
  val visible = remember(data?.items, filter, sort, l10n, isOwner) {
    data?.items.orEmpty().filter { isOwner || filter.includes(it) }.sortedFor(sort, l10n.locale, boughtLast = !isOwner)
  }

  /** Sends a purchase or its undo and shows the updated wish; on errors the list is reloaded. */
  fun change(item: Item, success: TKey?, request: suspend () -> Item) {
    if (data == null || busyItem != null) return
    busyItem = item.id
    model.scope.launch {
      val done = model.attempt {
        val updated = request()
        onChange(data.copy(items = data.items.map { if (it.id == updated.id) updated else it }))
        if (success != null) model.show(model.l10n.t(success))
      }
      if (!done) reload()
      busyItem = null
    }
  }

  fun toggleFollow() {
    if (data == null || followBusy) return
    followBusy = true
    model.scope.launch {
      model.attempt {
        val following = model.api.setFollowing(token, !data.isFollowing).isFollowing
        onChange(data.copy(isFollowing = following))
        if (following) model.show(model.l10n.t(TKey.SharedFollowed))
      }
      followBusy = false
    }
  }

  Scaffold(
    topBar = {
      TopAppBar(
        title = {
          Text(data?.wishlist?.title ?: model.title(token).orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        navigationIcon = { BackButton(if (isOwner) onExitPreview else navigator::back) },
        actions = {
          if (data != null) {
            IconButton({ model.shareLink(context, token) }) { Icon(Icons.Default.Share, t(TKey.DetailShare)) }
          }
          if (model.isLoggedIn) {
            IconButton(navigator::home) { Icon(Icons.Default.Home, t(TKey.WishlistsTitle)) }
          } else {
            IconButton({ loggingIn = true }, Modifier.testTag("guest.login")) {
              Icon(Icons.Default.AccountCircle, t(TKey.CommonLogin))
            }
          }
        },
      )
    },
  ) { padding ->
    PullToRefreshBox(
      refreshing,
      {
        scope.launch {
          refreshing = true
          reload()
          refreshing = false
        }
      },
      Modifier.fillMaxSize().padding(padding),
      contentAlignment = Alignment.TopCenter,
    ) {
      LazyColumn(
        Modifier.fillMaxSize().widthIn(max = 720.dp).testTag("guest.list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        if (data == null) {
          item {
            if (notFound) Placeholder(Icons.Default.LinkOff, t(TKey.SharedNotFoundTitle), t(TKey.SharedNotFoundText))
            else Loading()
          }
          return@LazyColumn
        }
        if (isOwner) item(key = "preview") { PreviewBanner(onExitPreview) }
        item(key = "hero") {
          Hero(data, followBusy, ::toggleFollow) { ownerId ->
            if (model.isLoggedIn) navigator.profile(ownerId) else loggingIn = true
          }
        }
        item(key = "controls") {
          Column(horizontalAlignment = Alignment.End) {
            if (!isOwner) {
              SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                ItemFilter.entries.forEachIndexed { index, option ->
                  SegmentedButton(
                    selected = option == filter, onClick = { filter = option },
                    shape = SegmentedButtonDefaults.itemShape(index, ItemFilter.entries.size),
                    icon = {},
                    modifier = Modifier.testTag("filter.$option"),
                  ) { Text(t(option.label), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
              }
            }
            SortMenu(sort, onSort)
          }
        }
        items(visible, key = { it.id }) { item ->
          SharedItemCard(
            item, isOwner, busyItem == item.id, Modifier.animateItem(),
            onBuy = { buying = item }, onUndo = { undoing = item to it },
          )
        }
        if (visible.isEmpty()) {
          item(key = "empty") {
            Placeholder(
              if (filter == ItemFilter.Open) Icons.Default.Celebration else Icons.Default.CardGiftcard,
              t(if (isOwner) TKey.SharedEmptyAll else filter.emptyText),
            )
          }
        }
      }
    }
  }

  buying?.let { item ->
    MarkBoughtSheet(item, { buying = null }) { name, quantity ->
      model.buyerName = name
      change(item, TKey.SharedBuyThanks) { model.api.markPurchased(token, item.id, name, quantity) }
    }
  }
  undoing?.let { (item, purchase) ->
    UndoSheet(purchase, { undoing = null }) { name ->
      model.buyerName = name
      change(item, null) { model.api.revertPurchase(token, purchase.id, name) }
    }
  }
  if (loggingIn) LoginSheet { loggingIn = false }
}

@Composable
private fun PreviewBanner(onExit: () -> Unit) = Surface(
  color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(20.dp),
) {
  Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
      Icon(Icons.Default.Visibility, null)
      Text(t(TKey.SharedPreviewHint), style = MaterialTheme.typography.bodyMedium)
    }
    Button(onExit, Modifier.fillMaxWidth().testTag("guest.exitPreview")) { Text(t(TKey.SharedPreviewExit)) }
  }
}

@Composable
private fun Hero(
  data: SharedWishlist, followBusy: Boolean, onToggleFollow: () -> Unit, onOpenOwner: (String) -> Unit,
) = Column(
  Modifier.fillMaxWidth(),
  horizontalAlignment = Alignment.CenterHorizontally,
  verticalArrangement = Arrangement.spacedBy(8.dp),
) {
  val list = data.wishlist
  Text(
    t(TKey.SharedHeading, "name" to list.ownerName),
    style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center,
  )
  if (list.eventDate != null) EventDate(list.eventDate)
  if (!list.description.isNullOrEmpty()) {
    Text(list.description, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
  }
  if (!data.isOwner) {
    if (list.ownerId != null) {
      TextButton({ onOpenOwner(list.ownerId) }, Modifier.testTag("guest.owner")) {
        Icon(Icons.Default.AccountCircle, null, Modifier.padding(end = 8.dp).size(18.dp))
        Text(t(TKey.ProfileOpen, "name" to list.ownerName))
      }
    }
    if (LocalModel.current.isLoggedIn) {
      FollowButton(
        data.isFollowing, if (data.isFollowing) Icons.Default.Bookmark else Icons.Default.BookmarkBorder, followBusy,
        onToggleFollow, Modifier.testTag("guest.follow"),
      )
    }
  }
}

@Composable
fun EventDate(date: String) = Row(
  verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
  Icon(Icons.Default.CalendarMonth, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
  Text(
    LocalL10n.current.formatDate(date, DateStyle.LongDate),
    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
  )
}

/** One wish as guests see it, with purchase status and history. */
@Composable
private fun SharedItemCard(
  item: Item, isOwner: Boolean, busy: Boolean, modifier: Modifier, onBuy: () -> Unit, onUndo: (Purchase) -> Unit,
) {
  val model = LocalModel.current
  val l10n = LocalL10n.current
  val context = LocalContext.current
  AppCard(modifier.alpha(if (!isOwner && item.isFullyBought) 0.6f else 1f)) {
    model.config.assetUrl(item.displayImageUrl)?.let { url ->
      val picture = @Composable { WishImage(url, Modifier.fillMaxWidth().height(220.dp), 12.dp) }
      if (item.links.isEmpty()) picture() else LinkedPicture(item, picture)
    }
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Text(item.title, style = MaterialTheme.typography.titleMedium)
      PriorityStars(item.priority, showLabel = true)
      if (item.price != null || item.quantity > 1) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
          if (item.price != null) {
            Text(l10n.formatPrice(item.price, item.currency), fontWeight = FontWeight.Bold)
          }
          if (item.quantity > 1) {
            Text(t(TKey.SharedWanted, "count" to item.quantity), color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }
      }
      if (!item.notes.isNullOrEmpty()) {
        Text(
          item.notes, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (item.links.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          item.links.zip(ShopLinks.labels(item.links)).forEach { (link, label) ->
            AssistChip(
              { model.openLink(context, link) },
              label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
              leadingIcon = { Icon(Icons.AutoMirrored.Default.OpenInNew, null, Modifier.size(16.dp)) },
            )
          }
        }
      }
      HorizontalDivider()
      Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        // The owner never receives purchase data; the preview only hints at the guests' button.
        if (isOwner) Text("") else StatusBadge(item)
        BusyButton(
          t(TKey.SharedIBoughtThis), busy, Modifier.testTag("buy.${item.title}"), !isOwner && item.remaining > 0,
          Icons.Default.ShoppingCart, onBuy,
        )
      }
      if (!isOwner && item.purchases.isNotEmpty()) History(item, busy, onUndo)
    }
  }
}

@Composable
private fun StatusBadge(item: Item) {
  val colors = MaterialTheme.colorScheme
  val (text, color) = when {
    item.remaining == 0 -> t(TKey.SharedStatusBought) to successColor
    item.purchasedQuantity > 0 ->
      t(TKey.SharedStatusPartial, "bought" to item.purchasedQuantity, "total" to item.quantity) to colors.tertiary
    else -> t(TKey.SharedStatusOpen) to colors.onSurfaceVariant
  }
  Text(
    text,
    Modifier.background(color.copy(alpha = 0.12f), CircleShape).padding(horizontal = 10.dp, vertical = 5.dp)
      .testTag("status.${item.title}"),
    color = color, style = MaterialTheme.typography.labelMedium,
  )
}

@Composable
private fun History(item: Item, busy: Boolean, onUndo: (Purchase) -> Unit) {
  var open by rememberSaveable { mutableStateOf(false) }
  Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { open = !open }.testTag("history.${item.title}"),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      t(TKey.SharedHistory, "count" to item.purchases.size), Modifier.weight(1f),
      style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
  }
  if (open) item.purchases.forEach { HistoryEntry(it, busy) { onUndo(it) } }
}

@Composable
private fun HistoryEntry(purchase: Purchase, busy: Boolean, onUndo: () -> Unit) {
  val l10n = LocalL10n.current
  val muted = MaterialTheme.colorScheme.onSurfaceVariant
  val undone = purchase.revertedAt != null
  Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(Icons.Default.ShoppingCart, null, Modifier.size(18.dp), tint = muted)
    Column(Modifier.weight(1f)) {
      Text(
        buildAnnotatedString {
          withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(purchase.buyerName) }
          if (purchase.isMine) {
            withStyle(SpanStyle(MaterialTheme.colorScheme.primary)) { append(" ${t(TKey.SharedYou)}") }
          }
          append(" ${t(TKey.SharedMarkedBought, "count" to purchase.quantity)}")
        },
        style = MaterialTheme.typography.bodyMedium,
        textDecoration = if (undone) TextDecoration.LineThrough else null,
        color = if (undone) muted else Color.Unspecified,
      )
      Text(l10n.formatDate(purchase.createdAt, DateStyle.DateTime), style = MaterialTheme.typography.bodySmall, color = muted)
    }
    if (!undone) {
      TextButton(onUndo, Modifier.testTag("undo.${purchase.buyerName}"), enabled = !busy) { Text(t(TKey.SharedUndo)) }
    }
  }
  if (undone) {
    val suspicious = purchase.isSuspicious
    Row(
      Modifier.fillMaxWidth().background(
        if (suspicious) MaterialTheme.colorScheme.tertiaryContainer else Color.Transparent, RoundedCornerShape(10.dp),
      ).padding(8.dp),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        if (suspicious) Icons.Default.Warning else Icons.AutoMirrored.Default.Undo, null, Modifier.size(18.dp),
        tint = if (suspicious) MaterialTheme.colorScheme.tertiary else muted,
      )
      Column {
        Text(
          buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(purchase.revertedByName.orEmpty()) }
            append(" ${t(TKey.SharedUndid)}")
          },
          style = MaterialTheme.typography.bodyMedium,
        )
        Text(l10n.formatDate(purchase.revertedAt, DateStyle.DateTime), style = MaterialTheme.typography.bodySmall, color = muted)
      }
    }
  }
}

@Composable
private fun MarkBoughtSheet(item: Item, onDismiss: () -> Unit, onConfirm: (String, Int) -> Unit) {
  val model = LocalModel.current
  var name by rememberSaveable { mutableStateOf(model.buyerName) }
  var quantity by rememberSaveable { mutableIntStateOf(1) }

  fun confirm() {
    if (name.isBlank()) return model.show(model.l10n.t(TKey.SharedBuyNameRequired), isError = true)
    onDismiss()
    onConfirm(name.trim(), quantity)
  }

  AppSheet(t(TKey.SharedBuyHeader), onDismiss, t(TKey.SharedBuyConfirm), onConfirm = ::confirm) {
    Text(item.title, style = MaterialTheme.typography.titleMedium)
    Text(t(TKey.SharedBuyMessage), color = MaterialTheme.colorScheme.onSurfaceVariant)
    NameField(name, { name = it }, ::confirm)
    if (item.remaining > 1) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(t(TKey.SharedBuyQuantity, "count" to item.remaining), Modifier.weight(1f))
        QuantityStepper(quantity, 1..item.remaining) { quantity = it }
      }
    }
  }
}

@Composable
private fun UndoSheet(purchase: Purchase, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
  val model = LocalModel.current
  var name by rememberSaveable { mutableStateOf(model.buyerName) }

  fun confirm() {
    if (name.isBlank()) return model.show(model.l10n.t(TKey.SharedUndoNameRequired), isError = true)
    onDismiss()
    onConfirm(name.trim())
  }

  AppSheet(t(TKey.SharedUndoHeader), onDismiss, t(TKey.SharedUndo), onConfirm = ::confirm) {
    Text(t(TKey.SharedUndoMessage, "name" to purchase.buyerName, "count" to purchase.quantity))
    NameField(name, { name = it }, ::confirm)
  }
}

@Composable
private fun NameField(name: String, onChange: (String) -> Unit, onDone: () -> Unit) = AppTextField(
  name, onChange, t(TKey.CommonYourName), Modifier.testTag("buyer.name"), maxLength = 60,
  keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Words), onDone = onDone,
)
