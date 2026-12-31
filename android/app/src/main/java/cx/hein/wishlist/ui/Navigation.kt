package cx.hein.wishlist.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import cx.hein.wishlist.core.Destination
import kotlinx.serialization.Serializable

@Serializable data object HomeRoute
@Serializable data class ListRoute(val token: String)
@Serializable data class ProfileRoute(val userId: String)
@Serializable data object StatusRoute
/** Without [itemId] a new wish is created. */
@Serializable data class EditorRoute(val listId: String, val itemId: String? = null)

class Navigator(private val controller: NavHostController) {
  fun back() { controller.popBackStack() }
  fun home() { controller.popBackStack(HomeRoute, inclusive = false) }
  fun list(token: String) = controller.navigate(ListRoute(token)) { launchSingleTop = true }
  fun profile(userId: String) = controller.navigate(ProfileRoute(userId)) { launchSingleTop = true }
  fun status() = controller.navigate(StatusRoute) { launchSingleTop = true }
  fun editor(listId: String, itemId: String? = null) =
    controller.navigate(EditorRoute(listId, itemId)) { launchSingleTop = true }

  /** After a new share link was created the old one is gone. */
  fun replaceList(token: String) = controller.navigate(ListRoute(token)) {
    popUpTo<ListRoute> { inclusive = true }
  }

  fun open(destination: Destination) = when (destination) {
    is Destination.SharedList -> list(destination.token)
    Destination.Overview -> home()
    Destination.Status -> status()
  }
}

val LocalNavigator = staticCompositionLocalOf<Navigator> { error("No Navigator") }

@Composable
fun AppNavigation() {
  val model = LocalModel.current
  val controller = rememberNavController()
  val navigator = remember(controller) { Navigator(controller) }

  CompositionLocalProvider(LocalNavigator provides navigator) {
    Box(Modifier.fillMaxSize()) {
      NavHost(controller, startDestination = HomeRoute) {
        composable<HomeRoute> { if (model.isLoggedIn) WishlistsScreen() else LoginScreen() }
        composable<ListRoute> { SharedWishlistScreen(it.toRoute<ListRoute>().token) }
        composable<ProfileRoute> { ProfileScreen(it.toRoute<ProfileRoute>().userId) }
        composable<StatusRoute> { StatusScreen() }
        composable<EditorRoute> {
          val route = it.toRoute<EditorRoute>()
          ItemEditorScreen(route.listId, route.itemId, onClose = navigator::back)
        }
      }
      ToastHost(Modifier.align(Alignment.BottomCenter).safeDrawingPadding())
    }
  }

  // Logging out (or an expired session) starts over; a fresh login keeps a list opened as guest.
  LaunchedEffect(model.isLoggedIn) { if (!model.isLoggedIn && model.pendingDestination == null) navigator.home() }
  LaunchedEffect(model.pendingDestination) {
    model.pendingDestination?.let {
      model.pendingDestination = null
      navigator.open(it)
    }
  }
}
