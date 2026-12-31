package cx.hein.wishlist.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import cx.hein.wishlist.BuildConfig
import cx.hein.wishlist.core.AppKey
import cx.hein.wishlist.core.HealthResponse
import cx.hein.wishlist.core.TKey

@Composable
fun StatusScreen() {
  val model = LocalModel.current
  val navigator = LocalNavigator.current
  val context = LocalContext.current
  var check by remember { mutableIntStateOf(0) }
  var loading by remember { mutableStateOf(true) }
  var health by remember { mutableStateOf<HealthResponse?>(null) }

  LaunchedEffect(check) {
    loading = true
    health = null
    model.attempt { health = model.api.health() }
    loading = false
  }

  fun openSettings(action: String) {
    try {
      context.startActivity(Intent(action, "package:${context.packageName}".toUri()))
    } catch (_: ActivityNotFoundException) {
      context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()))
    }
  }

  Scaffold(
    topBar = {
      TopAppBar(title = { Text(t(TKey.StatusTitle)) }, navigationIcon = { BackButton(navigator::back) })
    },
  ) { padding ->
    Column(
      Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      AppCard {
        Entry(t(AppKey.StatusApp)) { Text("${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})") }
        Entry(t(TKey.StatusAddress)) { SelectionContainer { Text(model.config.apiUrl) } }
        Entry(t(TKey.StatusBackend)) {
          val current = health
          when {
            loading -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            current == null -> Text(t(TKey.StatusUnreachable), color = MaterialTheme.colorScheme.error)
            else -> Text(current.version ?: t(TKey.StatusNotReported), color = successColor)
          }
        }
      }
      AppCard {
        Action(Icons.Default.Refresh, t(TKey.StatusRefresh)) { if (!loading) check++ }
        Action(Icons.Default.OpenInBrowser, t(AppKey.StatusWebApp)) { model.openLink(context, model.config.webUrl) }
      }
      AppCard {
        Entry(t(TKey.CommonLanguage)) { Text(LocalL10n.current.language.nativeName) }
        if (Build.VERSION.SDK_INT >= 33) {
          Action(Icons.Default.Language, t(AppKey.LanguageSettings)) {
            openSettings(Settings.ACTION_APP_LOCALE_SETTINGS)
          }
        }
      }
      if (Build.VERSION.SDK_INT >= 31) {
        AppCard {
          Action(Icons.Default.AddLink, t(AppKey.LinkSettings), t(AppKey.LinkSettingsHint)) {
            openSettings(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS)
          }
        }
      }
    }
  }
}

@Composable
private fun Entry(label: String, value: @Composable () -> Unit) = ListItem(
  overlineContent = { Text(label) },
  headlineContent = value,
  colors = ListItemDefaults.colors(containerColor = Color.Transparent),
)

@Composable
private fun Action(icon: ImageVector, text: String, hint: String? = null, onClick: () -> Unit) = AppCard(onClick = onClick) {
  ListItem(
    leadingContent = { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) },
    headlineContent = { Text(text) },
    supportingContent = hint?.let { { Text(it) } },
    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
  )
}
