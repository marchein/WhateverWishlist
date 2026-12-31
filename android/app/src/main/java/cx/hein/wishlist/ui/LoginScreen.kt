package cx.hein.wishlist.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import cx.hein.wishlist.R
import cx.hein.wishlist.core.AppKey
import cx.hein.wishlist.core.DeepLink
import cx.hein.wishlist.core.TKey
import kotlinx.coroutines.launch

@Composable
fun LoginScreen() {
  val navigator = LocalNavigator.current
  var openingLink by remember { mutableStateOf(false) }
  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(t(TKey.AppTitle)) },
        actions = { IconButton(navigator::status) { Icon(Icons.Outlined.Info, t(TKey.StatusTitle)) } },
      )
    },
  ) { padding ->
    Column(
      Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
      LoginForm(Modifier.widthIn(max = 480.dp))
      TextButton({ openingLink = true }, Modifier.testTag("login.openLink")) {
        Icon(Icons.Default.Link, null, Modifier.padding(end = 8.dp).size(18.dp))
        Text(t(AppKey.OpenLinkTitle))
      }
    }
  }
  if (openingLink) OpenLinkSheet { openingLink = false }
}

/** Login for someone looking at a shared list; closes itself afterwards. */
@Composable
fun LoginSheet(onDismiss: () -> Unit) = AppSheet(t(TKey.CommonLogin), onDismiss) {
  LoginForm(onSuccess = onDismiss)
}

@Composable
private fun LoginForm(modifier: Modifier = Modifier, onSuccess: () -> Unit = {}) {
  val model = LocalModel.current
  val scope = rememberCoroutineScope()
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  var wantsAccount by rememberSaveable { mutableStateOf(false) }
  var name by rememberSaveable { mutableStateOf("") }
  var email by rememberSaveable { mutableStateOf("") }
  // Not saved: the system would write it to disk in plain text.
  var password by remember { mutableStateOf("") }
  var showPassword by remember { mutableStateOf(false) }
  var attempted by remember { mutableStateOf(false) }
  var busy by remember { mutableStateOf(false) }

  // Sign-up only exists when the server accepts new accounts.
  val registering = wantsAccount && model.registrationOpen
  androidx.compose.runtime.LaunchedEffect(model) {
    lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { model.refreshRegistration() }
  }

  val nameValid = !registering || name.isNotBlank()
  val emailValid = Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+").matches(email.trim())
  val passwordValid = password.length >= 8

  fun submit() {
    if (busy) return
    attempted = true
    if (!nameValid || !emailValid || !passwordValid) {
      model.show(model.l10n.t(if (registering) TKey.LoginInvalidRegister else TKey.LoginInvalidLogin), isError = true)
      return
    }
    busy = true
    scope.launch {
      val done = model.attempt {
        if (registering) model.register(email, password, name) else model.login(email, password)
      }
      busy = false
      if (done) onSuccess()
    }
  }

  Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
    BrandIcon()
    Text(t(TKey.LoginHeadline), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
    Text(
      t(TKey.LoginIntro),
      Modifier.padding(bottom = 12.dp),
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
    )
    if (model.registrationOpen) {
      SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        listOf(TKey.LoginTabLogin, TKey.LoginTabRegister).forEachIndexed { index, label ->
          SegmentedButton(
            selected = registering == (index == 1),
            onClick = {
              wantsAccount = index == 1
              attempted = false
            },
            shape = SegmentedButtonDefaults.itemShape(index, 2),
            modifier = Modifier.testTag(if (index == 1) "login.tab.register" else "login.tab.login"),
          ) { Text(t(label), maxLines = 1) }
        }
      }
    }
    AnimatedVisibility(registering) {
      AppTextField(
        name, { name = it }, t(TKey.CommonYourName),
        Modifier.semantics { contentType = ContentType.PersonFullName }.testTag("login.name"),
        maxLength = 60,
        supporting = t(TKey.LoginNameHelper),
        isError = attempted && !nameValid,
        keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
      )
    }
    AppTextField(
      email, { email = it }, t(TKey.LoginEmail),
      Modifier.semantics { contentType = ContentType.Username + ContentType.EmailAddress }.testTag("login.email"),
      supporting = if (attempted && !emailValid) t(TKey.LoginEmailError) else null,
      isError = attempted && !emailValid,
      keyboard = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
    )
    OutlinedTextField(
      value = password,
      onValueChange = { password = it },
      modifier = Modifier.fillMaxWidth()
        .semantics { contentType = if (registering) ContentType.NewPassword else ContentType.Password }
        .testTag("login.password"),
      label = { Text(t(TKey.LoginPassword)) },
      supportingText = if (attempted && !passwordValid) ({ Text(t(TKey.LoginPasswordError)) }) else null,
      isError = attempted && !passwordValid,
      singleLine = true,
      shape = RoundedCornerShape(14.dp),
      visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
      keyboardActions = androidx.compose.foundation.text.KeyboardActions(onGo = { submit() }),
      trailingIcon = {
        IconButton({ showPassword = !showPassword }) {
          Icon(
            if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
            t(if (showPassword) TKey.LoginHidePassword else TKey.LoginShowPassword),
          )
        }
      },
    )
    BusyButton(
      t(if (registering) TKey.LoginTabRegister else TKey.LoginTabLogin), busy,
      Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("login.submit"), onClick = ::submit,
    )
  }
}

@Composable
private fun BrandIcon() = Image(
  painterResource(R.drawable.ic_gift), null,
  Modifier.size(84.dp).clip(RoundedCornerShape(20.dp))
    .background(Brush.linearGradient(listOf(Color(0xFF7560EB), Color(0xFF4935B5)))),
)

/** Links someone sent can also be pasted here instead of being opened from the message. */
@Composable
fun OpenLinkSheet(onDismiss: () -> Unit) {
  val navigator = LocalNavigator.current
  val context = LocalContext.current
  var text by rememberSaveable { mutableStateOf("") }
  var invalid by remember { mutableStateOf(false) }

  fun open() {
    val token = DeepLink.shareToken(text)
    if (token == null) {
      invalid = text.isNotBlank()
      return
    }
    onDismiss()
    navigator.list(token)
  }

  AppSheet(t(AppKey.OpenLinkTitle), onDismiss, t(AppKey.OpenLinkOpen), confirmEnabled = text.isNotBlank(), onConfirm = ::open) {
    AppTextField(
      text,
      {
        text = it
        invalid = false
      },
      label = null,
      modifier = Modifier.testTag("openLink.field"),
      placeholder = "https://…/s/…",
      supporting = t(if (invalid) AppKey.OpenLinkInvalid else AppKey.OpenLinkHint),
      isError = invalid,
      singleLine = false,
      keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri),
      onDone = ::open,
    )
    OutlinedButton({
      clipboardText(context)?.let {
        text = it
        open()
      }
    }) {
      Icon(Icons.Default.ContentPaste, null, Modifier.padding(end = 8.dp).size(18.dp))
      Text(t(AppKey.Paste))
    }
  }
}
