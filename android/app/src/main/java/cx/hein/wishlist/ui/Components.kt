package cx.hein.wishlist.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import cx.hein.wishlist.core.DateStyle
import cx.hein.wishlist.core.Item
import cx.hein.wishlist.core.ItemSort
import cx.hein.wishlist.core.AppKey
import cx.hein.wishlist.core.ShopLinks
import cx.hein.wishlist.core.TKey
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Shows the model's current message above everything else in its window. */
@Composable
fun ToastHost(modifier: Modifier = Modifier) {
  val toast = LocalModel.current.toast
  // Keeps the text while the message fades out.
  var last by remember { mutableStateOf(toast) }
  if (toast != null) last = toast
  AnimatedVisibility(
    visible = toast != null,
    modifier = modifier,
    enter = fadeIn() + slideInVertically { it / 2 },
    exit = fadeOut() + slideOutVertically { it / 2 },
  ) {
    val shown = last ?: return@AnimatedVisibility
    Surface(
      color = MaterialTheme.colorScheme.inverseSurface,
      contentColor = MaterialTheme.colorScheme.inverseOnSurface,
      shape = RoundedCornerShape(16.dp),
      shadowElevation = 6.dp,
      modifier = Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag("toast"),
    ) {
      Row(
        Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Icon(if (shown.isError) Icons.Default.Error else Icons.Default.CheckCircle, null)
        Text(shown.message, style = MaterialTheme.typography.bodyMedium)
      }
    }
  }
}

@Composable
fun BackButton(onClick: () -> Unit) = IconButton(onClick) {
  Icon(Icons.AutoMirrored.Default.ArrowBack, t(TKey.CommonBack))
}

@Composable
fun Loading(modifier: Modifier = Modifier) =
  Box(modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }

/** Centered icon with a text, for empty lists and errors. */
@Composable
fun Placeholder(icon: ImageVector, title: String, text: String? = null, actions: @Composable ColumnScope.() -> Unit = {}) =
  Column(
    Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Icon(icon, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
    Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
    if (text != null) {
      Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
    actions()
  }

@Composable
fun SectionHeader(title: String, count: Int = 0, trailing: @Composable RowScope.() -> Unit = {}) = Row(
  Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 4.dp),
  verticalAlignment = Alignment.CenterVertically,
  horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
  Text(
    title,
    Modifier.weight(1f, fill = false).semantics { heading() },
    style = MaterialTheme.typography.titleMedium,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
  )
  if (count > 0) {
    Text(
      "$count",
      Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)
        .padding(horizontal = 8.dp, vertical = 2.dp),
      style = MaterialTheme.typography.labelMedium,
    )
  }
  trailing()
}

@Composable
fun AppCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
  val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)
  val shape = RoundedCornerShape(20.dp)
  if (onClick != null) Card(onClick, modifier.fillMaxWidth(), shape = shape, colors = colors, content = content)
  else Card(modifier.fillMaxWidth(), shape = shape, colors = colors, content = content)
}

/** Rounded square used as leading visual in lists. */
@Composable
fun Tile(person: Boolean = false, size: Dp = 48.dp, content: @Composable () -> Unit) = Surface(
  Modifier.size(size).clearAndSetSemantics {},
  shape = RoundedCornerShape(size * 0.28f),
  color = if (person) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primaryContainer,
) { Box(contentAlignment = Alignment.Center) { content() } }

@Composable
fun InitialTile(name: String, size: Dp = 48.dp) = Tile(person = true, size = size) {
  Text(name.take(1).uppercase(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

@Composable
fun PriorityStars(value: Int, showLabel: Boolean = false, onChange: ((Int) -> Unit)? = null) {
  val l10n = LocalL10n.current
  val label = l10n.priorityLabel(value)
  Row(
    if (onChange == null) Modifier.clearAndSetSemantics { contentDescription = label } else Modifier,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    for (level in 1..5) {
      val icon = if (level <= value) Icons.Default.Star else Icons.Outlined.StarBorder
      if (onChange == null) {
        Icon(icon, null, Modifier.size(16.dp), tint = starColor)
      } else {
        IconButton(
          { onChange(level) },
          Modifier.size(44.dp).semantics { selected = level == value }.testTag("priority.$level"),
        ) { Icon(icon, l10n.priorityLabel(level), Modifier.size(30.dp), tint = starColor) }
      }
    }
    if (showLabel) {
      Text(
        label,
        Modifier.padding(start = 8.dp),
        style = if (onChange == null) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

/** Shop pictures mostly have a white background, so they are shown on white in dark mode too. */
@Composable
fun WishImage(url: String, modifier: Modifier = Modifier, padding: Dp = 4.dp, onError: () -> Unit = {}) = AsyncImage(
  model = url,
  contentDescription = null,
  modifier = modifier.background(Color.White).padding(padding),
  contentScale = ContentScale.Fit,
  onError = { onError() },
)

/** A wish's picture that opens its shop page; with several links a dialog lists them. */
@Composable
fun LinkedPicture(item: Item, content: @Composable () -> Unit) {
  val model = LocalModel.current
  val context = LocalContext.current
  var choosing by remember { mutableStateOf(false) }
  val label = t(TKey.LinksOpen, "title" to item.title)
  Box(
    Modifier.clickable(onClickLabel = label, role = Role.Button) {
      if (item.links.size > 1) choosing = true else item.links.firstOrNull()?.let { model.openLink(context, it) }
    }.semantics { contentDescription = label },
  ) { content() }
  if (choosing) {
    AlertDialog(
      onDismissRequest = { choosing = false },
      title = { Text(t(TKey.LinksChoose)) },
      text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
          item.links.zip(ShopLinks.labels(item.links)).forEach { (link, name) ->
            TextButton({
              choosing = false
              model.openLink(context, link)
            }) { Text(name) }
          }
        }
      },
      confirmButton = { TextButton({ choosing = false }) { Text(t(TKey.CommonCancel)) } },
    )
  }
}

@Composable
fun SortMenu(sort: ItemSort, onChange: (ItemSort) -> Unit) {
  var open by remember { mutableStateOf(false) }
  val description = "${t(TKey.SharedSortLabel)}: ${t(sort.label)}"
  Box {
    TextButton({ open = true }, Modifier.semantics { contentDescription = description }.testTag("sort")) {
      Icon(Icons.AutoMirrored.Default.Sort, null, Modifier.size(18.dp))
      Text(t(sort.label), Modifier.padding(start = 6.dp), maxLines = 1)
    }
    DropdownMenu(open, { open = false }) {
      ItemSort.entries.forEach { option ->
        MenuItem(t(option.label), if (option == sort) Icons.Default.Check else null) {
          open = false
          onChange(option)
        }
      }
    }
  }
}

@Composable
fun MenuItem(
  text: String, icon: ImageVector?, modifier: Modifier = Modifier, destructive: Boolean = false, onClick: () -> Unit,
) {
  val color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
  DropdownMenuItem(
    text = { Text(text, color = color) },
    onClick = onClick,
    modifier = modifier,
    leadingIcon = { if (icon != null) Icon(icon, null, tint = color) else Box(Modifier.size(24.dp)) },
  )
}

@Composable
fun ConfirmDialog(
  title: String, text: String?, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit,
) = AlertDialog(
  onDismissRequest = onDismiss,
  title = { Text(title) },
  text = text?.let { { Text(it) } },
  dismissButton = { TextButton(onDismiss) { Text(t(TKey.CommonCancel)) } },
  confirmButton = {
    TextButton(
      {
        onDismiss()
        onConfirm()
      },
      Modifier.testTag("dialog.confirm"),
      colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
    ) { Text(confirm) }
  },
)

/** A button that shows a spinner instead of its label while [busy]. */
@Composable
fun BusyButton(
  text: String, busy: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null,
  onClick: () -> Unit,
) = Button(onClick, modifier, enabled = enabled && !busy) {
  if (busy) {
    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
  } else {
    if (icon != null) Icon(icon, null, Modifier.padding(end = 8.dp).size(18.dp))
    Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

/** Bottom sheet with a title and, when [confirm] is set, one action below the content. */
@Composable
fun AppSheet(
  title: String,
  onDismiss: () -> Unit,
  confirm: String? = null,
  busy: Boolean = false,
  confirmEnabled: Boolean = true,
  onConfirm: () -> Unit = {},
  content: @Composable ColumnScope.() -> Unit,
) = ModalBottomSheet(
  onDismissRequest = onDismiss,
  sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
  containerColor = MaterialTheme.colorScheme.surface,
) {
  Column(Modifier.imePadding().navigationBarsPadding()) {
    Column(
      Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
      content()
    }
    // The sheet is a window of its own and would cover the app's messages.
    ToastHost()
    if (confirm != null) {
      BusyButton(
        confirm, busy, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp).testTag("sheet.confirm"),
        confirmEnabled, onClick = onConfirm,
      )
    }
  }
}

@Composable
fun ToggleRow(
  title: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, hint: String? = null,
  icon: ImageVector? = null, enabled: Boolean = true,
) = Row(
  Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
    .clickable(enabled = enabled, role = Role.Switch) { onChange(!checked) }.then(modifier),
  verticalAlignment = Alignment.CenterVertically,
  horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
  if (icon != null) Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
  Column(Modifier.weight(1f)) {
    Text(title, style = MaterialTheme.typography.bodyLarge)
    if (hint != null) {
      Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
  Switch(checked, null, enabled = enabled)
}

/** An optional event date as "YYYY-MM-DD". */
@Composable
fun EventDateRow(date: String?, onChange: (String?) -> Unit) {
  val l10n = LocalL10n.current
  var picking by remember { mutableStateOf(false) }
  ToggleRow(
    t(TKey.WishlistsDateOptional),
    checked = date != null,
    onChange = { if (it) picking = true else onChange(null) },
    hint = date?.let { l10n.formatDate(it, DateStyle.LongDate) },
    icon = Icons.Default.CalendarMonth,
  )
  if (picking) {
    val initial = date?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now()
    // The picker works with UTC midnights.
    val state = rememberDatePickerState(initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    DatePickerDialog(
      onDismissRequest = { picking = false },
      dismissButton = { TextButton({ picking = false }) { Text(t(TKey.CommonCancel)) } },
      confirmButton = {
        TextButton({
          state.selectedDateMillis?.let {
            onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString())
          }
          picking = false
        }) { Text(t(TKey.CommonSave)) }
      },
    ) { DatePicker(state) }
  }
}

@Composable
fun QuantityStepper(value: Int, range: IntRange, onChange: (Int) -> Unit) = Row(
  verticalAlignment = Alignment.CenterVertically,
  horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
  FilledTonalIconButton({ onChange(value - 1) }, enabled = value > range.first) {
    Icon(Icons.Default.Remove, t(AppKey.Less))
  }
  Text("$value", style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("quantity"))
  FilledTonalIconButton({ onChange(value + 1) }, Modifier.testTag("quantity.more"), enabled = value < range.last) {
    Icon(Icons.Default.Add, t(AppKey.More))
  }
}

@Composable
fun AppTextField(
  value: String,
  onChange: (String) -> Unit,
  label: String?,
  modifier: Modifier = Modifier,
  maxLength: Int = Int.MAX_VALUE,
  placeholder: String? = null,
  supporting: String? = null,
  isError: Boolean = false,
  singleLine: Boolean = true,
  minLines: Int = 1,
  keyboard: KeyboardOptions = KeyboardOptions.Default,
  onDone: (() -> Unit)? = null,
  trailing: @Composable (() -> Unit)? = null,
) = OutlinedTextField(
  value = value,
  onValueChange = { onChange(it.take(maxLength)) },
  modifier = modifier.fillMaxWidth(),
  label = label?.let { { Text(it) } },
  placeholder = placeholder?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
  supportingText = supporting?.let { { Text(it) } },
  isError = isError,
  singleLine = singleLine,
  minLines = minLines,
  trailingIcon = trailing,
  shape = RoundedCornerShape(14.dp),
  keyboardOptions = if (onDone != null) keyboard.copy(imeAction = ImeAction.Done) else keyboard,
  keyboardActions = KeyboardActions(onDone = onDone?.let { { it() } }),
)
