package cx.hein.wishlist.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PersonOff
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cx.hein.wishlist.core.TKey
import cx.hein.wishlist.core.UserProfile
import kotlinx.coroutines.launch

/** Someone's public wishlists, plus their private ones the viewer already follows. */
@Composable
fun ProfileScreen(userId: String) {
  val model = LocalModel.current
  val navigator = LocalNavigator.current
  val scope = rememberCoroutineScope()
  var profile by remember { mutableStateOf(model.profileCache[userId]) }
  var failed by remember { mutableStateOf(false) }
  var refreshing by remember { mutableStateOf(false) }
  var busy by remember { mutableStateOf(false) }

  suspend fun load() {
    failed = !model.attempt {
      profile = model.api.getProfile(userId).also { model.profileCache[userId] = it }
    }
  }

  fun toggleFollow(current: UserProfile) {
    if (busy) return
    busy = true
    model.scope.launch {
      model.attempt {
        val following = model.api.setFollowingUser(userId, !current.isFollowing).isFollowing
        profile = current.copy(isFollowing = following).also { model.profileCache[userId] = it }
        val message = if (following) TKey.ProfileFollowed else TKey.ProfileUnfollowed
        model.show(model.l10n.t(message, "name" to current.displayName))
      }
      busy = false
    }
  }

  LaunchedEffect(userId) { load() }

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(profile?.displayName.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = { BackButton(navigator::back) },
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
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        val shown = profile
        if (shown == null) {
          item { if (failed) Placeholder(Icons.Default.PersonOff, t(TKey.ProfileNotFound)) else Loading() }
          return@LazyColumn
        }
        item { Header(shown, busy) { toggleFollow(shown) } }
        item { SectionHeader(t(TKey.ProfileLists), shown.wishlists.size) }
        if (shown.wishlists.isEmpty()) {
          item {
            Text(
              t(if (shown.isSelf) TKey.ProfileSelfEmpty else TKey.ProfileEmpty, "name" to shown.displayName),
              Modifier.padding(horizontal = 4.dp),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        items(shown.wishlists, key = { it.id }) { list ->
          WishlistRow(
            list.title, listDetails(list.itemCount, list.eventDate), { navigator.list(list.shareToken) },
            isPublic = if (list.isPublic == true) null else false,
          )
        }
      }
    }
  }
}

@Composable
private fun Header(profile: UserProfile, busy: Boolean, onToggleFollow: () -> Unit) = Column(
  Modifier.fillMaxWidth(),
  horizontalAlignment = Alignment.CenterHorizontally,
  verticalArrangement = Arrangement.spacedBy(10.dp),
) {
  InitialTile(profile.displayName, 84.dp)
  Text(profile.displayName, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
  val hint = when {
    profile.isSelf -> TKey.ProfileSelfHint
    profile.isFollowing -> TKey.ProfileFollowingHint
    else -> TKey.ProfileFollowHint
  }
  Text(
    t(hint, "name" to profile.displayName),
    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
  )
  if (!profile.isSelf) {
    FollowButton(
      profile.isFollowing, if (profile.isFollowing) Icons.Default.Check else Icons.Default.PersonAdd, busy, onToggleFollow,
      Modifier.testTag("profile.follow"),
    )
  }
}

@Composable
fun FollowButton(
  following: Boolean, icon: ImageVector, busy: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier,
) {
  val label: @Composable () -> Unit = {
    Icon(icon, null, Modifier.padding(end = 8.dp).size(18.dp))
    Text(t(if (following) TKey.SharedFollowing else TKey.SharedFollow))
  }
  if (following) FilledTonalButton(onClick, modifier, enabled = !busy) { label() }
  else Button(onClick, modifier, enabled = !busy) { label() }
}
