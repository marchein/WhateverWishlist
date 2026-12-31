package cx.hein.wishlist.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cx.hein.wishlist.core.ImagePreparer
import cx.hein.wishlist.core.Item
import cx.hein.wishlist.core.ItemInput
import cx.hein.wishlist.core.PriceParser
import cx.hein.wishlist.core.ScrapeResult
import cx.hein.wishlist.core.ShopLinks
import cx.hein.wishlist.core.TKey
import cx.hein.wishlist.core.Wishlist
import java.util.Locale
import kotlin.math.roundToLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Creates a wish or edits the one with [itemId]. [prefill] is what the share menu already found out. */
@Composable
fun ItemEditorScreen(
  listId: String, itemId: String?, onClose: () -> Unit, prefill: ScrapeResult? = null, onSaved: () -> Unit = {},
) {
  val model = LocalModel.current
  val find = { model.ownedCache[listId]?.items?.find { it.id == itemId } }
  var item by remember { mutableStateOf(find()) }

  // Only after the system had stopped the app in the background: the list has to be loaded again.
  if (itemId != null && item == null) {
    LaunchedEffect(itemId) {
      model.attempt { model.remember(model.api.getWishlist(listId)) }
      item = find()
      if (item == null) onClose()
    }
    Loading(Modifier.padding(top = 96.dp))
    return
  }
  Editor(listId, item, prefill, onClose, onSaved)
}

private val linksSaver = listSaver<List<String>, String>({ it }, { it })

@Composable
private fun Editor(listId: String, item: Item?, prefill: ScrapeResult?, onClose: () -> Unit, onSaved: () -> Unit) {
  val model = LocalModel.current
  val l10n = LocalL10n.current
  val context = LocalContext.current
  val focus = LocalFocusManager.current

  var title by rememberSaveable { mutableStateOf(item?.title.orEmpty()) }
  var imageUrl by rememberSaveable { mutableStateOf(item?.imageUrl.orEmpty()) }
  var priceText by rememberSaveable { mutableStateOf(PriceParser.format(item?.price, l10n.locale)) }
  var currency by rememberSaveable { mutableStateOf(item?.currency ?: "EUR") }
  var priority by rememberSaveable { mutableIntStateOf(item?.priority ?: 3) }
  var quantity by rememberSaveable { mutableIntStateOf(item?.quantity ?: 1) }
  var notes by rememberSaveable { mutableStateOf(item?.notes.orEmpty()) }
  var links by rememberSaveable(stateSaver = linksSaver) { mutableStateOf(item?.links.orEmpty()) }
  var newLink by rememberSaveable { mutableStateOf("") }
  var pasted by rememberSaveable { mutableStateOf("") }
  var result by remember { mutableStateOf<ScrapeResult?>(null) }
  var scraping by remember { mutableStateOf(false) }
  var uploading by remember { mutableStateOf(false) }
  var saving by remember { mutableStateOf(false) }
  var attempted by rememberSaveable { mutableStateOf(false) }
  var confirmingDelete by remember { mutableStateOf(false) }
  var choosingTarget by remember { mutableStateOf(false) }

  val price = PriceParser.parse(priceText)
  val priceValid = priceText.isBlank() || (price != null && price in 0.0..1e9)
  val currencyValid = currency.isBlank() || Regex("[A-Z]{3}").matches(currency)

  fun usePrice(found: ScrapeResult) {
    priceText = PriceParser.format(found.price, l10n.locale)
    found.currency?.let { currency = it }
  }

  /** Never overwrites what the user already entered; the result offers "Use" buttons for that. */
  fun fillEmptyFields(found: ScrapeResult) {
    if (title.isBlank()) title = found.title.orEmpty().take(300)
    if (imageUrl.isBlank()) imageUrl = found.image.orEmpty()
    if (priceText.isBlank() && found.price != null) usePrice(found)
    if (found.url != null && found.url !in links) links = links + found.url
    result = found
  }

  var prefilled by rememberSaveable { mutableStateOf(false) }
  LaunchedEffect(prefill) {
    if (prefill != null && !prefilled) {
      prefilled = true
      fillEmptyFields(prefill)
    }
  }

  fun fetchDetails() {
    if (scraping || pasted.isBlank()) return
    scraping = true
    focus.clearFocus()
    model.scope.launch {
      model.attempt {
        fillEmptyFields(model.api.scrape(pasted.trim()))
        pasted = ""
      }
      scraping = false
    }
  }

  fun upload(uri: Uri) {
    uploading = true
    model.scope.launch {
      model.attempt {
        val image = withContext(Dispatchers.IO) {
          val data = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
          ImagePreparer.prepare(data)
        }
        imageUrl = model.api.uploadImage(image).url
      }
      uploading = false
    }
  }

  fun addLink() {
    val value = newLink.trim()
    if (value.isEmpty() || links.size >= 20) return
    val link = if (Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(value)) value else "https://$value"
    val host = runCatching { java.net.URI(link).host }.getOrNull()
    if (host == null || !(host.contains('.') || host == "localhost")) {
      return model.show(l10n.t(TKey.EditorInvalidLink), isError = true)
    }
    if (link !in links) links = links + link
    newLink = ""
  }

  fun validate(): Boolean {
    attempted = true
    // A link that was typed but not added yet would be lost; an invalid one stays in its field.
    if (newLink.isNotBlank() && links.size < 20) {
      addLink()
      if (newLink.isNotBlank()) return false
    }
    if (title.isNotBlank() && priceValid && currencyValid) return true
    model.show(l10n.t(if (title.isBlank()) TKey.EditorTitleRequired else TKey.EditorCheckFields), isError = true)
    return false
  }

  fun input() = ItemInput(
    title = title.trim(),
    notes = notes.trim().ifEmpty { null },
    imageUrl = imageUrl.trim().ifEmpty { null },
    price = price?.let { (it * 100).roundToLong() / 100.0 },
    currency = currency.ifBlank { null },
    priority = priority,
    quantity = quantity,
    links = links,
  )

  /** Runs one of the final actions and leaves the editor when it worked. */
  fun finish(action: suspend () -> Unit) {
    if (saving) return
    saving = true
    model.scope.launch {
      val done = model.attempt(action)
      saving = false
      if (done) {
        onSaved()
        onClose()
      }
    }
  }

  fun save() {
    if (!validate()) return
    finish {
      if (item != null) model.api.updateItem(listId, item.id, input()) else model.api.createItem(listId, input())
    }
  }

  /** Moves the wish to another list, keeping changes made in the form. */
  fun move(target: Wishlist) = finish {
    if (item != null) {
      model.api.updateItem(listId, item.id, input())
      val moved = model.api.moveItems(listId, listOf(item.id), target.id)
      model.show(model.l10n.t(TKey.MoveDone, "count" to moved, "title" to target.title))
    }
  }

  // Leaving now would only hide whether saving worked.
  BackHandler(saving) {}

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(t(if (item == null) TKey.EditorNewTitle else TKey.EditorEditTitle)) },
        navigationIcon = {
          IconButton(onClose, enabled = !saving) { Icon(Icons.Default.Close, t(TKey.CommonCancel)) }
        },
        actions = {
          BusyButton(
            t(TKey.CommonSave), saving, Modifier.padding(end = 8.dp).testTag("editor.save"), !uploading, onClick = ::save,
          )
        },
      )
    },
  ) { padding ->
    Column(
      Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).testTag("editor")
        .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      AppCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          AppTextField(
            pasted, { pasted = it }, t(TKey.EditorPasteLabel), Modifier.testTag("editor.paste"), maxLength = 4000,
            placeholder = t(TKey.EditorPastePlaceholder), supporting = t(TKey.EditorPasteHelper),
            keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri), onDone = ::fetchDetails,
            trailing = {
              IconButton({
                clipboardText(context)?.let {
                  pasted = it.take(4000)
                  fetchDetails()
                }
              }, enabled = !scraping) { Icon(Icons.Default.ContentPaste, t(TKey.EditorPasteLabel)) }
            },
          )
          BusyButton(
            t(TKey.EditorPasteFetch), scraping, Modifier.fillMaxWidth().testTag("editor.fetch"), pasted.isNotBlank(),
            Icons.Default.AutoAwesome, ::fetchDetails,
          )
        }
      }

      result?.let { found ->
        ScrapeCard(
          found,
          useTitle = { title = found.title.orEmpty().take(300) }.takeIf { found.title != null && title != found.title.take(300) },
          useImage = { imageUrl = found.image.orEmpty() }.takeIf { found.image != null && imageUrl != found.image },
          usePrice = { usePrice(found) }.takeIf { found.price != null && price != found.price },
        )
      }

      AppTextField(
        title, { title = it }, t(TKey.EditorTitle), Modifier.testTag("editor.title"), maxLength = 300,
        supporting = if (attempted && title.isBlank()) t(TKey.EditorTitleError) else "${title.length}/300",
        isError = attempted && title.isBlank(), singleLine = false,
        keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
      )

      PictureSection(imageUrl, { imageUrl = it }, item, uploading, ::upload)

      Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AppTextField(
          priceText, { priceText = it }, t(TKey.EditorPrice), Modifier.weight(2f).testTag("editor.price"),
          maxLength = 20, isError = !priceValid, keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        AppTextField(
          currency, { currency = it.uppercase(Locale.ROOT) }, t(TKey.EditorCurrency), Modifier.weight(1f),
          maxLength = 3, isError = !currencyValid,
          keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
        )
      }
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(t(TKey.EditorQuantity), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        QuantityStepper(quantity, 1..999) { quantity = it }
      }

      Column {
        Text(t(TKey.EditorPriority), style = MaterialTheme.typography.titleSmall)
        PriorityStars(priority) { priority = it }
        Text(l10n.priorityLabel(priority), color = MaterialTheme.colorScheme.onSurfaceVariant)
      }

      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(t(TKey.EditorLinks), style = MaterialTheme.typography.titleSmall)
        links.forEach { link ->
          Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
              Text(ShopLinks.host(link), style = MaterialTheme.typography.bodyLarge)
              Text(
                link, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            IconButton({ links = links - link }) {
              Icon(Icons.Default.Close, "${t(TKey.EditorRemoveLink)}: ${ShopLinks.host(link)}")
            }
          }
        }
        AppTextField(
          newLink, { newLink = it }, t(TKey.EditorAddLinkPlaceholder), Modifier.testTag("editor.newLink"),
          maxLength = 2048, keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri), onDone = ::addLink,
          trailing = {
            IconButton(::addLink, enabled = newLink.isNotBlank() && links.size < 20) {
              Icon(Icons.Default.Add, t(TKey.EditorAddLink))
            }
          },
        )
      }

      AppTextField(
        notes, { notes = it }, t(TKey.EditorNotes), Modifier.testTag("editor.notes"), maxLength = 2000,
        placeholder = t(TKey.EditorNotesPlaceholder), supporting = "${notes.length}/2000", singleLine = false,
        minLines = 3, keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
      )

      if (item != null) {
        OutlinedButton(
          { if (validate()) choosingTarget = true }, Modifier.fillMaxWidth(), enabled = !saving && !uploading,
        ) {
          Icon(Icons.AutoMirrored.Default.DriveFileMove, null, Modifier.padding(end = 8.dp).size(18.dp))
          Text(t(TKey.MoveToOtherList))
        }
        OutlinedButton(
          { confirmingDelete = true }, Modifier.fillMaxWidth().testTag("editor.delete"), enabled = !saving,
          colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) {
          Icon(Icons.Default.Delete, null, Modifier.padding(end = 8.dp).size(18.dp))
          Text(t(TKey.EditorDeleteWish))
        }
      }
    }
  }

  if (choosingTarget) MoveTargetSheet(listId, 1, { choosingTarget = false }, ::move)
  if (confirmingDelete && item != null) {
    ConfirmDialog(
      t(TKey.EditorDeleteHeader), t(TKey.EditorDeleteMessage), t(TKey.CommonDelete), { confirmingDelete = false },
    ) { finish { model.api.deleteItem(listId, item.id) } }
  }
}

@Composable
private fun PictureSection(
  imageUrl: String, onChange: (String) -> Unit, item: Item?, uploading: Boolean, onPick: (Uri) -> Unit,
) {
  val model = LocalModel.current
  val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { if (it != null) onPick(it) }
  // An unchanged saved address previews the cached copy; a new one is shown as typed.
  val resolved = model.config.assetUrl(if (item != null && item.imageUrl == imageUrl) item.displayImageUrl else imageUrl)
  var preview by remember { mutableStateOf(resolved) }
  var failed by remember(preview) { mutableStateOf(false) }
  LaunchedEffect(resolved) {
    // While typing, wait for a pause instead of starting a download per key.
    if (resolved != null && preview != null) delay(400)
    preview = resolved
  }

  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(t(TKey.EditorPicture), style = MaterialTheme.typography.titleSmall)
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
      Box(
        Modifier.size(104.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
      ) {
        val url = preview
        when {
          uploading -> CircularProgressIndicator(Modifier.size(28.dp))
          url != null && !failed -> WishImage(url, Modifier.fillMaxSize()) { failed = true }
          else -> Icon(Icons.Default.Image, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
      Column {
        OutlinedButton(
          { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, enabled = !uploading,
        ) {
          Icon(Icons.Default.Upload, null, Modifier.padding(end = 8.dp).size(18.dp))
          Text(t(TKey.EditorUpload))
        }
        if (imageUrl.isNotEmpty()) {
          TextButton(
            { onChange("") }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
          ) { Text(t(TKey.EditorRemove)) }
        }
      }
    }
    AppTextField(
      imageUrl, onChange, null, maxLength = 2048, placeholder = "https://…",
      supporting = if (failed) t(TKey.EditorImageFailed) else null,
      keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri),
    )
  }
}

/** What the server found on a page. The `use…` actions are null when there is nothing (new) to take over. */
@Composable
private fun ScrapeCard(
  found: ScrapeResult, useTitle: (() -> Unit)?, useImage: (() -> Unit)?, usePrice: (() -> Unit)?,
) {
  val model = LocalModel.current
  val l10n = LocalL10n.current
  val context = LocalContext.current
  val muted = MaterialTheme.colorScheme.onSurfaceVariant
  val (status, color, icon) = when (found.status) {
    "ok" -> Triple(TKey.ScrapeStatusOk, successColor, Icons.Default.CheckCircle)
    "partial" -> Triple(TKey.ScrapeStatusPartial, MaterialTheme.colorScheme.tertiary, Icons.Default.Warning)
    else -> Triple(TKey.ScrapeStatusFailed, MaterialTheme.colorScheme.error, Icons.Default.Error)
  }
  AppCard(Modifier.testTag("editor.result")) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = color)
        Text(t(status), color = color, style = MaterialTheme.typography.titleSmall)
      }
      Labeled(t(TKey.ScrapeYouPasted), found.input)
      if (found.finalUrl != null && found.finalUrl != found.url) Labeled(t(TKey.ScrapeLeadsTo), found.finalUrl)
      HorizontalDivider()
      Finding(t(TKey.ScrapeFieldTitle), found.title != null, found.sources.title, found.sources.titleIsGuess, useTitle) {
        Text(found.title.orEmpty(), style = MaterialTheme.typography.bodyMedium)
      }
      Finding(t(TKey.ScrapeFieldImage), found.image != null, found.sources.image, false, useImage) {
        model.config.assetUrl(found.image)?.let { WishImage(it, Modifier.size(64.dp).clip(RoundedCornerShape(8.dp))) }
      }
      Finding(t(TKey.ScrapeFieldPrice), found.price != null, found.sources.price, false, usePrice) {
        Text(l10n.formatPrice(found.price, found.currency), style = MaterialTheme.typography.bodyMedium)
      }
      found.messages.forEach {
        Text(l10n.scrapeMessage(it), style = MaterialTheme.typography.bodySmall, color = muted)
      }
      if (found.status != "ok" && found.url != null) {
        Text(t(TKey.ScrapeFillRest), style = MaterialTheme.typography.bodySmall, color = muted)
        TextButton({ model.openLink(context, found.url) }) { Text(t(TKey.ScrapeOpenPage)) }
      }
    }
  }
}

@Composable
private fun Labeled(label: String, text: String) = Column {
  Text(label, style = MaterialTheme.typography.labelMedium)
  Text(
    text, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
}

@Composable
private fun Finding(
  label: String, found: Boolean, source: String?, guess: Boolean, use: (() -> Unit)?, value: @Composable () -> Unit,
) = Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
  val muted = MaterialTheme.colorScheme.onSurfaceVariant
  val (icon, tint) = when {
    !found -> Icons.Default.Cancel to muted
    guess -> Icons.Default.Warning to MaterialTheme.colorScheme.tertiary
    else -> Icons.Default.CheckCircle to successColor
  }
  Icon(icon, null, Modifier.size(20.dp), tint = tint)
  Column(Modifier.weight(1f)) {
    Text(label, style = MaterialTheme.typography.labelLarge)
    if (found) value() else Text(t(TKey.ScrapeNotFound), style = MaterialTheme.typography.bodyMedium, color = muted)
    source?.let { TKey.find("scrape.source.$it") }?.let {
      Text(t(it), style = MaterialTheme.typography.bodySmall, color = muted)
    }
  }
  if (use != null) TextButton(use) { Text(t(TKey.ScrapeUse)) }
}
