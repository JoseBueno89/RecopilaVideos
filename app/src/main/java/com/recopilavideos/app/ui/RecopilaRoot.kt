package com.recopilavideos.app.ui

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.recopilavideos.app.ui.update.UpdateDialog
import com.recopilavideos.app.update.ReleaseInfo
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.recopilavideos.app.AppContainer
import com.recopilavideos.app.IncomingEvent
import com.recopilavideos.app.data.VideoDraft
import com.recopilavideos.app.data.model.Platform
import com.recopilavideos.app.ui.categories.CategoriesScreen
import com.recopilavideos.app.ui.categories.CategoriesViewModel
import com.recopilavideos.app.ui.home.HomeScreen
import com.recopilavideos.app.ui.home.HomeViewModel
import com.recopilavideos.app.ui.library.LibraryScreen
import com.recopilavideos.app.ui.library.LibraryViewModel
import com.recopilavideos.app.ui.settings.BackupScreen
import com.recopilavideos.app.ui.settings.BackupViewModel
import com.recopilavideos.app.ui.settings.SettingsScreen
import com.recopilavideos.app.ui.settings.SettingsViewModel
import com.recopilavideos.app.ui.settings.StorageScreen
import com.recopilavideos.app.ui.settings.StorageViewModel
import com.recopilavideos.app.ui.setup.SetupMode
import com.recopilavideos.app.ui.setup.SetupScreen
import com.recopilavideos.app.ui.setup.SetupViewModel
import com.recopilavideos.app.ui.theme.RecopilaTheme
import com.recopilavideos.app.ui.uploads.UploadsScreen
import com.recopilavideos.app.ui.uploads.UploadsViewModel
import com.recopilavideos.app.ui.video.AddEditVideoScreen
import com.recopilavideos.app.ui.video.AddEditViewModel
import com.recopilavideos.app.ui.video.VideoDetailScreen
import com.recopilavideos.app.ui.video.VideoDetailViewModel
import com.recopilavideos.app.work.Notifications
import kotlinx.coroutines.launch

private data class TopLevel(val route: String, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

private val TOP_LEVEL = listOf(
    TopLevel("home", "Inicio", Icons.Outlined.Home, Icons.Filled.Home),
    TopLevel("library", "Vídeos", Icons.Outlined.VideoLibrary, Icons.Filled.VideoLibrary),
    TopLevel("favorites", "Favoritos", Icons.Outlined.FavoriteBorder, Icons.Filled.Favorite),
    TopLevel("categories", "Categorías", Icons.Outlined.Category, Icons.Filled.Category),
    TopLevel("settings", "Ajustes", Icons.Outlined.Settings, Icons.Filled.Settings),
)

/**
 * Etiqueta de la barra inferior: una sola línea y tamaño acotado aunque el sistema use letra
 * grande, para que las cinco secciones quepan en móviles estrechos.
 */
@Composable
private fun NavLabel(text: String, selected: Boolean) {
    val fontScale = LocalDensity.current.fontScale
    // Tamaño visual constante (11 sp efectivos) aunque el sistema tenga la letra ampliada.
    val size = if (fontScale > 1f) 11f / fontScale else 11f
    Text(
        text,
        fontSize = size.sp,
        letterSpacing = 0.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
    )
}

@Composable
fun RecopilaRoot(container: AppContainer) {
    val settings by container.settings.state.collectAsStateWithLifecycle()
    RecopilaTheme(themeMode = settings.themeMode) {
        AppNavigation(container)
    }
}

@Composable
private fun AppNavigation(container: AppContainer) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val topRoute = currentRoute?.substringBefore('?')
    val showNav = TOP_LEVEL.any { it.route == topRoute }
    val context = LocalContext.current

    // Asistente de configuración la primera vez que se abre la aplicación.
    var setupChecked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!setupChecked) {
            setupChecked = true
            val conn = container.connection.current
            if (!conn.setupCompleted && !container.settings.current.setupPostponed) {
                nav.navigate("setup/${SetupMode.FIRST_RUN.name}")
            }
        }
    }

    // Permiso de notificaciones (Android 13+) para el progreso y avisos de subida.
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    var askedNotif by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(topRoute) {
        if (!askedNotif && topRoute == "home" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            askedNotif = true
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // Comprobación de nuevas versiones publicadas en GitHub al abrir la app.
    var updateToShow by remember { mutableStateOf<ReleaseInfo?>(null) }
    val scope = rememberCoroutineScope()
    var checkedUpdates by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!checkedUpdates) {
            checkedUpdates = true
            container.updates.check()?.let { if (container.updates.shouldPrompt(it)) updateToShow = it }
        }
    }
    val checkUpdatesNow: () -> Unit = {
        scope.launch { container.updates.check()?.let { updateToShow = it } }
    }
    updateToShow?.let { release ->
        UpdateDialog(container.updates, release, onClose = { updateToShow = null })
    }

    // Contenido compartido desde otras apps o notificaciones.
    val incoming by container.inbox.pending.collectAsStateWithLifecycle()
    LaunchedEffect(incoming) {
        val event = incoming ?: return@LaunchedEffect
        container.inbox.consume()
        when (event) {
            is IncomingEvent.SharedText -> nav.navigate("add?url=${Uri.encode(event.text)}")
            is IncomingEvent.SharedVideos -> {
                if (event.uris.size == 1) {
                    nav.navigate("add?uri=${Uri.encode(event.uris.first().toString())}")
                } else {
                    container.appScope.launch {
                        event.uris.forEach { uri ->
                            val id = container.repository.saveVideo(VideoDraft(platform = Platform.LOCAL, title = ""))
                            container.repository.startImportFromUri(id, uri)
                        }
                    }
                    nav.navigate("uploads")
                }
            }
            is IncomingEvent.Open -> when (event.target) {
                Notifications.OPEN_SETTINGS -> nav.navigateTop("settings")
                Notifications.OPEN_UPLOADS -> nav.navigate("uploads")
                Notifications.OPEN_VIDEO -> event.videoId?.let { nav.navigate("video/$it") }
                Notifications.OPEN_UPDATE -> checkUpdatesNow()
            }
        }
    }

    val navItemColors = NavigationSuiteDefaults.itemColors(
        navigationBarItemColors = NavigationBarItemDefaults.colors(
            selectedIconColor = MaterialTheme.colorScheme.primary,
            selectedTextColor = MaterialTheme.colorScheme.primary,
            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    )
    NavigationSuiteScaffold(
        layoutType = if (showNav) NavigationSuiteScaffoldDefaults.calculateFromAdaptiveInfo(currentWindowAdaptiveInfo())
        else NavigationSuiteType.None,
        navigationSuiteColors = NavigationSuiteDefaults.colors(
            navigationBarContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            navigationRailContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        ),
        navigationSuiteItems = {
            TOP_LEVEL.forEach { t ->
                val selected = topRoute == t.route
                item(
                    selected = selected,
                    onClick = { nav.navigateTop(t.route) },
                    icon = { Icon(if (selected) t.selectedIcon else t.icon, contentDescription = null) },
                    label = { NavLabel(t.label, selected) },
                    alwaysShowLabel = true,
                    colors = navItemColors,
                )
            }
        }
    ) {
        NavHost(navController = nav, startDestination = "home") {
            composable("home") {
                HomeScreen(
                    vm = viewModel { HomeViewModel(container) },
                    onAddVideo = { nav.navigate("add") },
                    onSearch = { nav.navigateTop("library") },
                    onOpenVideo = { nav.navigate("video/$it") },
                    onOpenUploads = { nav.navigate("uploads") },
                    onConnect = { nav.navigate("setup/${SetupMode.FIRST_RUN.name}") },
                    onOpenSettings = { nav.navigateTop("settings") },
                )
            }
            composable(
                "library?hashtag={hashtag}&categoryId={categoryId}",
                arguments = listOf(
                    navArgument("hashtag") { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("categoryId") { type = NavType.LongType; defaultValue = -1L },
                )
            ) { entry ->
                val tag = entry.arguments?.getString("hashtag")
                val cat = entry.arguments?.getLong("categoryId")?.takeIf { it >= 0 }
                LibraryScreen(
                    vm = viewModel { LibraryViewModel(container, false, tag, cat) },
                    title = "Biblioteca",
                    favoritesMode = false,
                    onOpenVideo = { nav.navigate("video/$it") },
                    onAddVideo = { nav.navigate("add") },
                )
            }
            composable("favorites") {
                LibraryScreen(
                    vm = viewModel { LibraryViewModel(container, true, null, null) },
                    title = "Favoritos",
                    favoritesMode = true,
                    onOpenVideo = { nav.navigate("video/$it") },
                    onAddVideo = { nav.navigate("add") },
                )
            }
            composable("categories") {
                CategoriesScreen(
                    vm = viewModel { CategoriesViewModel(container) },
                    onOpenCategory = { nav.navigate("library?categoryId=$it") },
                    onOpenHashtag = { nav.navigate("library?hashtag=${Uri.encode(it)}") },
                )
            }
            composable("settings") {
                SettingsScreen(
                    vm = viewModel { SettingsViewModel(container) },
                    onConnect = { nav.navigate("setup/${SetupMode.FIRST_RUN.name}") },
                    onReauthorize = { nav.navigate("setup/${SetupMode.REAUTHORIZE.name}") },
                    onChangeChannel = { nav.navigate("setup/${SetupMode.CHANGE_CHANNEL.name}") },
                    onOpenUploads = { nav.navigate("uploads") },
                    onOpenBackups = { nav.navigate("backups") },
                    onOpenStorage = { nav.navigate("storage") },
                    onCheckUpdates = checkUpdatesNow,
                )
            }
            composable("setup/{mode}") { entry ->
                val mode = runCatching { SetupMode.valueOf(entry.arguments?.getString("mode")!!) }.getOrDefault(SetupMode.FIRST_RUN)
                SetupScreen(
                    vm = viewModel { SetupViewModel(container, mode) },
                    onFinished = { nav.popBackStack() },
                    onClose = { nav.popBackStack() },
                )
            }
            composable(
                "add?url={url}&uri={uri}",
                arguments = listOf(
                    navArgument("url") { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("uri") { type = NavType.StringType; nullable = true; defaultValue = null },
                )
            ) { entry ->
                val url = entry.arguments?.getString("url")
                val uri = entry.arguments?.getString("uri")?.let { Uri.parse(it) }
                AddEditVideoScreen(
                    vm = viewModel { AddEditViewModel(container, null, url, uri) },
                    onBack = { nav.popBackStack() },
                    onSaved = { id -> nav.navigate("video/$id") { popUpTo("add?url={url}&uri={uri}") { inclusive = true } } },
                    onOpenExisting = { id -> nav.navigate("video/$id") { popUpTo("add?url={url}&uri={uri}") { inclusive = true } } },
                )
            }
            composable("edit/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                val id = entry.arguments!!.getLong("id")
                AddEditVideoScreen(
                    vm = viewModel { AddEditViewModel(container, id, null, null) },
                    onBack = { nav.popBackStack() },
                    onSaved = { nav.popBackStack() },
                    onOpenExisting = { other -> nav.navigate("video/$other") },
                )
            }
            composable("video/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                val id = entry.arguments!!.getLong("id")
                VideoDetailScreen(
                    vm = viewModel { VideoDetailViewModel(container, id) },
                    onBack = { if (!nav.popBackStack()) nav.navigateTop("home") },
                    onEdit = { nav.navigate("edit/$it") },
                    onHashtag = { nav.navigate("library?hashtag=${Uri.encode(it)}") },
                    onCategory = { nav.navigate("library?categoryId=$it") },
                    onOpenSettings = { nav.navigateTop("settings") },
                )
            }
            composable("uploads") {
                UploadsScreen(
                    vm = viewModel { UploadsViewModel(container) },
                    onBack = { nav.popBackStack() },
                    onOpenVideo = { nav.navigate("video/$it") },
                    onOpenSettings = { nav.navigateTop("settings") },
                )
            }
            composable("backups") { BackupScreen(viewModel { BackupViewModel(container) }, onBack = { nav.popBackStack() }) }
            composable("storage") { StorageScreen(viewModel { StorageViewModel(container) }, onBack = { nav.popBackStack() }) }
        }
    }
}

private fun NavHostController.navigateTop(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
