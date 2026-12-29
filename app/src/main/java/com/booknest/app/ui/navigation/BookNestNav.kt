package com.booknest.app.ui.navigation

import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RateReview
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.booknest.app.R
import com.booknest.app.domain.model.ReaderAnchor
import com.booknest.app.ui.components.BookNestMark
import com.booknest.app.ui.components.CozyBanner
import com.booknest.app.ui.screens.AboutScreen
import com.booknest.app.data.local.hasReadableFile
import com.booknest.app.ui.screens.AppearanceScreen
import com.booknest.app.ui.screens.BackupScreen
import com.booknest.app.ui.screens.BookDetailScreen
import com.booknest.app.ui.screens.CollectionDetailScreen
import com.booknest.app.ui.screens.DiaryScreen
import com.booknest.app.ui.screens.DiaryGoalsScreen
import com.booknest.app.ui.screens.DiaryHistoryScreen
import com.booknest.app.ui.screens.DiaryNotesQuotesScreen
import com.booknest.app.ui.screens.GroupDetailScreen
import com.booknest.app.ui.screens.LibraryScreen
import com.booknest.app.ui.screens.LibraryStorageScreen
import com.booknest.app.ui.screens.NotesScreen
import com.booknest.app.ui.screens.OnlineMetadataScreen
import com.booknest.app.ui.screens.OnboardingScreen
import com.booknest.app.ui.screens.ReaderScreen
import com.booknest.app.ui.screens.ReadingSettingsScreen
import com.booknest.app.ui.screens.SettingsScreen
import com.booknest.app.ui.screens.ShelfDetailScreen
import com.booknest.app.ui.screens.StatisticsScreen
import com.booknest.app.ui.screens.SyncScreen
import com.booknest.app.ui.screens.TtsScreen
import com.booknest.app.ui.screens.UpdateHistoryScreen
import com.booknest.app.ui.theme.effectiveDecorationIntensity
import com.booknest.app.ui.theme.effectiveSeason
import com.booknest.app.ui.viewmodel.ImportViewModel
import com.booknest.app.ui.viewmodel.LibraryViewModel
import com.booknest.app.ui.viewmodel.SettingsViewModel
import com.booknest.app.update.AppUpdateManager
import com.booknest.app.update.UpdateCheckResult
import com.booknest.app.update.UpdateRelease
import kotlinx.coroutines.launch

object Routes {
    const val LIBRARY = "library"
    const val SHELVES = "shelves"
    const val COLLECTIONS = "collections"
    const val DIARY = "diary"
    const val DIARY_GOALS = "diary/goals"
    const val DIARY_HISTORY = "diary/history"
    const val DIARY_NOTES_QUOTES = "diary/notes_quotes"
    const val STATS = "stats"
    const val SETTINGS = "settings"
    const val UPDATE_HISTORY = "updates/history"
const val BOOK = "book/{bookId}"
const val BOOK_METADATA = "book/{bookId}/metadata"
    const val READER = "reader/{bookId}"
    const val TTS = "tts/{bookId}?chapter={chapter}&block={block}&char={char}"
    const val READING_SETTINGS = "reader_settings"
    const val APPEARANCE = "appearance"
    const val BACKUP = "backup"
    const val SYNC = "sync"
    const val LIBRARY_STORAGE = "library_storage"
    const val SHELF = "shelf/{shelfId}"
    const val COLLECTION = "collection/{collectionId}"
    const val GROUP = "group/{kind}/{value}"
    const val NOTES = "notes?bookId={bookId}"
    const val ABOUT = "about"
}

private data class DrawerItem(val route: String, val label: Int, val icon: ImageVector)

@Composable
fun BookNestApp(
    settingsVm: SettingsViewModel,
    pendingUris: List<Uri>,
    onUrisConsumed: () -> Unit,
    pendingTtsBook: String?,
    onTtsConsumed: () -> Unit
) {
    val settings by settingsVm.settings.collectAsStateWithLifecycle()
    val settingsReady by settingsVm.settingsReady.collectAsStateWithLifecycle()
    val importVm: ImportViewModel = hiltViewModel()
    val libraryVm: LibraryViewModel = hiltViewModel()
    val updateContext = LocalContext.current
    var startupUpdate by remember { mutableStateOf<UpdateRelease?>(null) }

    // Check once automatically on app start (after settings/onboarding are ready). This is
    // deliberately silent for up-to-date/offline cases and only opens a dialog if a release
    // is available; the user still chooses whether to go to Settings and install it.
    LaunchedEffect(settingsReady, settings.onboardingDone) {
        if (settingsReady && settings.onboardingDone) {
            when (val result = AppUpdateManager(updateContext.applicationContext).checkForUpdate()) {
                is UpdateCheckResult.Available -> startupUpdate = result.release
                else -> Unit
            }
        }
    }

    // The ViewModel uses a default AppSettings(onboardingDone = false) until DataStore
    // emits. Do not interpret that placeholder as a request to show onboarding.
    if (!settingsReady) return
    if (!settings.onboardingDone) {
        OnboardingScreen(
            settingsVm = settingsVm, importVm = importVm, libraryVm = libraryVm,
            onComplete = { settingsVm.update { it.copy(onboardingDone = true) } }
        )
        return
    }

    val navController = rememberNavController()
    val openReader: (String) -> Unit = { bookId ->
        val book = libraryVm.books.value.firstOrNull { it.id == bookId }
        if (book != null && book.hasReadableFile()) {
            navController.navigate("reader/$bookId")
        } else if (book != null) {
            // Diary-only book imported from ReaderDiary: show its card/notes instead of a
            // reader screen that would wait forever for a missing file.
            navController.navigate("book/$bookId")
        }
    }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val route = backStackEntry?.destination?.route
    val bottomRoutes = listOf(Routes.LIBRARY, Routes.COLLECTIONS, Routes.DIARY, Routes.STATS, Routes.SETTINGS)
    val menu: () -> Unit = { scope.launch { drawerState.open() } }

    LaunchedEffect(pendingUris, settings.onboardingDone) {
        if (pendingUris.isNotEmpty()) {
            navController.navigate(Routes.LIBRARY) { launchSingleTop = true }
            importVm.importUris(pendingUris)
            onUrisConsumed()
        }
    }
    LaunchedEffect(pendingTtsBook) {
        val bookId = pendingTtsBook ?: return@LaunchedEffect
        val current = navController.currentBackStackEntry
        val alreadyOnRequestedTts = current?.destination?.route == Routes.TTS &&
            current.arguments?.getString("bookId") == bookId
        if (!alreadyOnRequestedTts) {
            // Widget/notification taps can arrive while the narration screen is already on
            // top. Pushing another TTS destination there makes Back reveal the previous TTS
            // copy. Replace any existing TTS destination instead, leaving the screen below it
            // as the single Back target (reader, book card or library).
            navController.navigate("tts/$bookId") {
                launchSingleTop = true
                popUpTo(Routes.TTS) { inclusive = true }
            }
        }
        onTtsConsumed()
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = route in bottomRoutes || route in listOf(
            Routes.READING_SETTINGS, Routes.APPEARANCE, Routes.BACKUP, Routes.SYNC,
            Routes.LIBRARY_STORAGE, Routes.ABOUT
        ),
        drawerContent = {
            DrawerContent(
                currentRoute = route,
                settings = settings,
                onNavigate = { target ->
                    scope.launch { drawerState.close() }
                    navController.navigate(target) {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            )
        }
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0)
        ) {
            NavHost(
                navController = navController,
                startDestination = Routes.LIBRARY,
                // The top-level bottom bar is drawn over the content on purpose. Keeping the
                // NavHost size stable means a reader's page layout never changes while the app
                // navigates back to a screen that shows the bottom bar.
                modifier = Modifier.fillMaxSize()
            ) {
                composable(Routes.LIBRARY) {
                    LibraryScreen(
                        libraryVm = libraryVm, settingsVm = settingsVm, importVm = importVm,
                        onMenu = menu,
                        onOpenBook = { navController.navigate("book/$it") },
                        onReadBook = openReader,
                        onOpenTts = { navController.navigate("tts/$it") },
                        onOpenSettings = { navController.navigate(Routes.SETTINGS) { launchSingleTop = true } },
                        onOpenShelf = { navController.navigate("shelf/$it") },
                        onOpenCollection = { navController.navigate("collection/$it") },
                        onOpenGroup = { kind, value -> navController.navigate("group/$kind/${Uri.encode(value)}") }
                    )
                }
                composable(Routes.COLLECTIONS) {
                    LibraryScreen(
                        libraryVm = libraryVm, settingsVm = settingsVm, importVm = importVm,
                        onMenu = menu, initialTab = 2,
                        onOpenBook = { navController.navigate("book/$it") },
                        onReadBook = openReader,
                        onOpenTts = { navController.navigate("tts/$it") },
                        onOpenSettings = { navController.navigate(Routes.SETTINGS) { launchSingleTop = true } },
                        onOpenShelf = { navController.navigate("shelf/$it") },
                        onOpenCollection = { navController.navigate("collection/$it") },
                        onOpenGroup = { kind, value -> navController.navigate("group/$kind/${Uri.encode(value)}") }
                    )
                }
                composable(Routes.SHELVES) {
                    LibraryScreen(
                        libraryVm = libraryVm, settingsVm = settingsVm, importVm = importVm,
                        onMenu = menu, initialTab = 1,
                        onOpenBook = { navController.navigate("book/$it") },
                        onReadBook = openReader,
                        onOpenTts = { navController.navigate("tts/$it") },
                        onOpenSettings = { navController.navigate(Routes.SETTINGS) { launchSingleTop = true } },
                        onOpenShelf = { navController.navigate("shelf/$it") },
                        onOpenCollection = { navController.navigate("collection/$it") },
                        onOpenGroup = { kind, value -> navController.navigate("group/$kind/${Uri.encode(value)}") }
                    )
                }
                composable(Routes.DIARY) {
                    DiaryScreen(
                        libraryVm = libraryVm, settingsVm = settingsVm, onMenu = menu,
                        onOpenBook = { navController.navigate("book/$it") },
                        onOpenLibrary = { navController.navigate(Routes.LIBRARY) { launchSingleTop = true } },
                        onOpenGoals = { navController.navigate(Routes.DIARY_GOALS) },
                        onOpenHistory = { navController.navigate(Routes.DIARY_HISTORY) },
                        onOpenNotesQuotes = { navController.navigate(Routes.DIARY_NOTES_QUOTES) }
                    )
                }
                composable(Routes.DIARY_GOALS) {
                    DiaryGoalsScreen(libraryVm = libraryVm, onBack = { navController.popBackStack() })
                }
                composable(Routes.DIARY_HISTORY) {
                    DiaryHistoryScreen(libraryVm = libraryVm, onBack = { navController.popBackStack() })
                }
                composable(Routes.DIARY_NOTES_QUOTES) {
                    DiaryNotesQuotesScreen(libraryVm = libraryVm, onBack = { navController.popBackStack() })
                }
                composable(Routes.STATS) {
                    StatisticsScreen(libraryVm = libraryVm, settingsVm = settingsVm, onMenu = menu)
                }
                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        settingsVm = settingsVm, libraryVm = libraryVm, onMenu = menu,
                        onOpenReadingSettings = { navController.navigate(Routes.READING_SETTINGS) },
                        onOpenAppearance = { navController.navigate(Routes.APPEARANCE) },
                        onOpenBackup = { navController.navigate(Routes.BACKUP) },
                        onOpenSync = { navController.navigate(Routes.SYNC) },
                        onOpenStorage = { navController.navigate(Routes.LIBRARY_STORAGE) },
                        onOpenAbout = { navController.navigate(Routes.ABOUT) },
                        onOpenUpdateHistory = { navController.navigate(Routes.UPDATE_HISTORY) }
                    )
                }
                composable(Routes.UPDATE_HISTORY) {
                    UpdateHistoryScreen(onBack = { navController.popBackStack() })
                }
                composable(Routes.BOOK, arguments = listOf(navArgument("bookId") { type = NavType.StringType })) { entry ->
                    val id = entry.arguments?.getString("bookId").orEmpty()
                    BookDetailScreen(
                        bookId = id, libraryVm = libraryVm, onBack = { navController.popBackStack() },
                        onRead = openReader,
                        onOpenNotes = { navController.navigate("notes?bookId=${Uri.encode(it)}") },
                        importVm = importVm,
                        onOpenBook = { newId ->
                            navController.popBackStack()
                            navController.navigate("book/$newId")
                        },
                        onOpenMetadata = { bookId ->
                            navController.navigate("book/${Uri.encode(bookId)}/metadata")
                        }
                    )
                }
                composable(
                    Routes.BOOK_METADATA,
                    arguments = listOf(navArgument("bookId") { type = NavType.StringType })
                ) { entry ->
                    OnlineMetadataScreen(
                        bookId = entry.arguments?.getString("bookId").orEmpty(),
                        libraryVm = libraryVm,
                        onBack = { navController.popBackStack() },
                        onApplied = { navController.popBackStack() }
                    )
                }
                composable(Routes.READER, arguments = listOf(navArgument("bookId") { type = NavType.StringType })) { entry ->
                    val id = entry.arguments?.getString("bookId").orEmpty()
                    ReaderScreen(
                        bookId = id, settingsVm = settingsVm,
                        onBack = { navController.popBackStack() },
                        onOpenTts = { id, anchor ->
                            if (anchor == null) {
                                navController.navigate("tts/$id")
                            } else {
                                navController.navigate("tts/$id?chapter=${anchor.chapterIndex}&block=${anchor.blockIndex}&char=${anchor.charOffset}")
                            }
                        },
                        onOpenReadingSettings = { navController.navigate(Routes.READING_SETTINGS) }
                    )
                }
                composable(
                    Routes.TTS,
                    arguments = listOf(
                        navArgument("bookId") { type = NavType.StringType },
                        navArgument("chapter") { type = NavType.IntType; defaultValue = -1 },
                        navArgument("block") { type = NavType.IntType; defaultValue = 0 },
                        navArgument("char") { type = NavType.IntType; defaultValue = 0 }
                    )
                ) { entry ->
                    val id = entry.arguments?.getString("bookId").orEmpty()
                    val chapterArgument = entry.arguments?.getInt("chapter", -1) ?: -1
                    val startAnchor = if (chapterArgument >= 0) {
                        ReaderAnchor(
                            chapterIndex = chapterArgument,
                            blockIndex = (entry.arguments?.getInt("block", 0) ?: 0).coerceAtLeast(0),
                            charOffset = (entry.arguments?.getInt("char", 0) ?: 0).coerceAtLeast(0)
                        )
                    } else null
                    TtsScreen(
                        bookId = id, settingsVm = settingsVm,
                        startAnchor = startAnchor,
                        onBack = { navController.popBackStack() },
                        onNarrationFinished = { navController.popBackStack() },
                        onOpenReadingSettings = { navController.navigate(Routes.READING_SETTINGS) }
                    )
                }
                composable(Routes.READING_SETTINGS) {
                    ReadingSettingsScreen(settingsVm = settingsVm, onBack = { navController.popBackStack() })
                }
                composable(Routes.APPEARANCE) {
                    AppearanceScreen(settingsVm = settingsVm, onBack = { navController.popBackStack() })
                }
                composable(Routes.BACKUP) {
                    BackupScreen(settingsVm = settingsVm, onBack = { navController.popBackStack() })
                }
                composable(Routes.SYNC) {
                    SyncScreen(settingsVm = settingsVm, onBack = { navController.popBackStack() })
                }
                composable(Routes.LIBRARY_STORAGE) {
                    LibraryStorageScreen(
                        settingsVm = settingsVm,
                        libraryVm = libraryVm,
                        onBack = { navController.popBackStack() }
                    )
                }
                composable(Routes.SHELF, arguments = listOf(navArgument("shelfId") { type = NavType.StringType })) { entry ->
                    ShelfDetailScreen(
                        shelfId = entry.arguments?.getString("shelfId").orEmpty(), libraryVm = libraryVm,
                        settingsVm = settingsVm, onBack = { navController.popBackStack() },
                        onOpenBook = { navController.navigate("book/$it") }
                    )
                }
                composable(Routes.COLLECTION, arguments = listOf(navArgument("collectionId") { type = NavType.StringType })) { entry ->
                    CollectionDetailScreen(
                        collectionId = entry.arguments?.getString("collectionId").orEmpty(),
                        libraryVm = libraryVm, onBack = { navController.popBackStack() },
                        onOpenBook = { navController.navigate("book/$it") }
                    )
                }
                composable(
                    Routes.GROUP,
                    arguments = listOf(
                        navArgument("kind") { type = NavType.StringType },
                        navArgument("value") { type = NavType.StringType }
                    )
                ) { entry ->
                    val rawValue = entry.arguments?.getString("value").orEmpty()
                    val value = Uri.decode(rawValue)
                    GroupDetailScreen(
                        kind = entry.arguments?.getString("kind").orEmpty(), value = value,
                        libraryVm = libraryVm, onBack = { navController.popBackStack() },
                        onOpenBook = { navController.navigate("book/$it") }
                    )
                }
                composable(
                    Routes.NOTES,
                    arguments = listOf(navArgument("bookId") {
                        type = NavType.StringType; nullable = true; defaultValue = null
                    })
                ) { entry ->
                    val id = entry.arguments?.getString("bookId")?.let { Uri.decode(it) }
                    NotesScreen(
                        bookId = id, libraryVm = libraryVm, onBack = { navController.popBackStack() },
                        onOpenReader = openReader
                    )
                }
                composable(Routes.ABOUT) {
                    AboutScreen(onBack = { navController.popBackStack() })
                }
            }
        }
        val availableUpdate = startupUpdate
        if (availableUpdate != null) {
            AlertDialog(
                onDismissRequest = { startupUpdate = null },
                title = { Text("Доступно обновление BookNest ${availableUpdate.versionName}") },
                text = {
                    Text(
                        availableUpdate.notes.ifBlank {
                            "В GitHub опубликована новая версия приложения. Откройте настройки, чтобы скачать и установить её."
                        }
                    )
                },
                confirmButton = {
                    Button(onClick = {
                        startupUpdate = null
                        navController.navigate(Routes.SETTINGS) { launchSingleTop = true }
                    }) { Text("Открыть настройки") }
                },
                dismissButton = {
                    TextButton(onClick = { startupUpdate = null }) { Text("Позже") }
                }
            )
        }
    }
}

@Composable
private fun DrawerContent(currentRoute: String?, settings: com.booknest.app.domain.model.AppSettings, onNavigate: (String) -> Unit) {
    val items = listOf(
        DrawerItem(Routes.LIBRARY, R.string.nav_library, Icons.Rounded.AutoStories),
        DrawerItem(Routes.SHELVES, R.string.tab_shelves, Icons.Rounded.ViewList),
        DrawerItem(Routes.DIARY, R.string.nav_diary, Icons.Rounded.RateReview),
        DrawerItem(Routes.STATS, R.string.nav_stats, Icons.Rounded.BarChart),
        DrawerItem(Routes.COLLECTIONS, R.string.nav_collections, Icons.Rounded.FolderSpecial),
        DrawerItem(Routes.SYNC, R.string.nav_sync, Icons.Rounded.CloudSync),
        DrawerItem(Routes.BACKUP, R.string.nav_backup, Icons.Rounded.Backup),
        DrawerItem(Routes.APPEARANCE, R.string.nav_appearance, Icons.Rounded.Palette),
        DrawerItem(Routes.SETTINGS, R.string.nav_settings, Icons.Rounded.Settings),
        DrawerItem(Routes.ABOUT, R.string.nav_about, Icons.Rounded.Info)
    )
    ModalDrawerSheet(
        modifier = Modifier.width(310.dp),
        drawerShape = RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp),
        drawerContainerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth().height(216.dp)) {
                CozyBanner(
                    season = effectiveSeason(settings), intensity = effectiveDecorationIntensity(settings),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Column(Modifier.align(Alignment.TopStart).padding(18.dp)) {
                        BookNestMark(Modifier.height(48.dp).width(48.dp), tint = Color(0xFFFFF1E0))
                        Text(stringResource(R.string.app_name), color = Color(0xFFFFF4E4), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.tagline), color = Color(0xFFF4E4D5).copy(alpha = 0.86f), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Column(Modifier.padding(10.dp)) {
                items.forEach { item ->
                    val selected = currentRoute == item.route
                    Surface(
                        onClick = { onNavigate(item.route) },
                        shape = RoundedCornerShape(18.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        androidx.compose.foundation.layout.Row(
                            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(item.icon, null, tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(24.dp))
                            Text(
                                stringResource(item.label), style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(start = 14.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
