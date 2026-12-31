package cx.hein.wishlist.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.NoAccounts
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cx.hein.wishlist.core.AppKey
import cx.hein.wishlist.core.DeepLink
import cx.hein.wishlist.core.ItemInput
import cx.hein.wishlist.core.ScrapeResult
import cx.hein.wishlist.core.ShopLinks
import cx.hein.wishlist.core.TKey
import cx.hein.wishlist.core.Wishlist
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A preview of what was found, the list to add to, and either one tap to add it or the regular editor. */
@Composable
fun ShareScreen(input: String, onClose: () -> Unit) {
  val model = LocalModel.current
  var result by remember { mutableStateOf<ScrapeResult?>(null) }
  var reading by remember { mutableStateOf(true) }
  var lists by remember { mutableStateOf<List<Wishlist>?>(null) }
  var selectedId by rememberSaveable { mutableStateOf(model.lastAddList) }
  var editing by rememberSaveable { mutableStateOf(false) }
  var saving by remember { mutableStateOf(false) }
  var added by remember { mutableStateOf<Wishlist?>(null) }

  val link = result?.url ?: DeepLink.firstUrl(input)
  val selected = lists?.find { it.id == selectedId } ?: lists?.firstOrNull()
  // Without a title on the page: the shared text, or at least the shop's name.
  val title = result?.title?.trim()?.ifEmpty { null }
    ?: input.replace(Regex("https?://\\S+"), "").trim().ifEmpty { null }
    ?: link?.let(ShopLinks::host).orEmpty()

  if (model.isLoggedIn && input.isNotEmpty()) {
    LaunchedEffect(input) {
      launch {
        model.attempt { result = model.api.scrape(input.take(4000)) }
        reading = false
      }
      if (!model.attempt { lists = model.api.listWishlists() }) lists = emptyList()
    }
  }
  if (added != null) {
    LaunchedEffect(Unit) {
      delay(1200)
      onClose()
    }
  }

  fun finish(list: Wishlist) {
    model.lastAddList = list.id
    added = list
  }

  fun add(list: Wishlist) {
    if (saving) return
    saving = true
    model.scope.launch {
      model.attempt {
        model.api.createItem(
          list.id,
          ItemInput(
            title = title.take(300), notes = null, imageUrl = result?.image, price = result?.price,
            currency = result?.price?.let { result?.currency ?: "EUR" }, priority = 3, quantity = 1,
            links = listOfNotNull(link),
          ),
        )
        finish(list)
      }
      saving = false
    }
  }

  Box(Modifier.fillMaxSize()) {
    if (editing && selected != null) {
      val prefill = result ?: ScrapeResult(input = input, url = link, status = "failed", title = title.ifEmpty { null })
      ItemEditorScreen(selected.id, null, { editing = false }, prefill) { finish(selected) }
    } else {
      Scaffold(
        topBar = {
          TopAppBar(
            title = { Text(t(TKey.AddTitle)) },
            navigationIcon = { IconButton(onClose) { Icon(Icons.Default.Close, t(TKey.CommonCancel)) } },
          )
        },
      ) { padding ->
        Column(
          Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
          val done = added
          when {
            done != null -> Placeholder(Icons.Default.CheckCircle, t(TKey.AddAdded, "title" to done.title))
            !model.isLoggedIn -> Placeholder(Icons.Default.NoAccounts, t(AppKey.ShareSignedOut))
            input.isEmpty() -> Placeholder(Icons.Default.Link, t(AppKey.ShareNothing))
            else -> {
              Preview(title, link, result, reading)
              ListChoice(lists, selected) { selectedId = it.id }
              if (selected != null) {
                BusyButton(
                  t(TKey.AddAdd), saving, Modifier.fillMaxWidth().testTag("share.add"),
                  !reading && title.isNotEmpty(), Icons.Default.Add,
                ) { add(selected) }
                OutlinedButton({ editing = true }, Modifier.fillMaxWidth(), enabled = !reading && !saving) {
                  Text(t(TKey.AddEdit))
                }
              }
            }
          }
        }
      }
    }
    ToastHost(Modifier.align(Alignment.BottomCenter).safeDrawingPadding())
  }
}

@Composable
private fun Preview(title: String, link: String?, result: ScrapeResult?, reading: Boolean) = AppCard {
  val model = LocalModel.current
  Row(
    Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    val image = model.config.assetUrl(result?.image)
    when {
      reading -> Box(Modifier.size(72.dp), Alignment.Center) { CircularProgressIndicator() }
      image != null -> WishImage(image, Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)))
      else -> Tile(size = 72.dp) { Icon(Icons.Default.CardGiftcard, null, tint = MaterialTheme.colorScheme.primary) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
      val muted = MaterialTheme.colorScheme.onSurfaceVariant
      if (reading) {
        Text(t(TKey.AddReading), color = muted)
      } else {
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (result?.price != null) Text(LocalL10n.current.formatPrice(result.price, result.currency))
        if (link != null) Text(ShopLinks.host(link), style = MaterialTheme.typography.bodySmall, color = muted)
        if (result == null || result.status == "failed") {
          Text(t(TKey.AddNoDetails), style = MaterialTheme.typography.bodySmall, color = muted)
        }
      }
    }
  }
}

@Composable
private fun ListChoice(lists: List<Wishlist>?, selected: Wishlist?, onSelect: (Wishlist) -> Unit) = when {
  lists == null -> Loading()
  lists.isEmpty() -> Text(t(TKey.AddNoLists), color = MaterialTheme.colorScheme.onSurfaceVariant)
  else -> Column {
    Text(t(TKey.AddList), style = MaterialTheme.typography.titleSmall)
    lists.forEach { list ->
      Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
          .selectable(list.id == selected?.id, role = Role.RadioButton) { onSelect(list) },
        verticalAlignment = Alignment.CenterVertically,
      ) {
        RadioButton(list.id == selected?.id, null, Modifier.padding(12.dp))
        Text(list.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
  }
}
