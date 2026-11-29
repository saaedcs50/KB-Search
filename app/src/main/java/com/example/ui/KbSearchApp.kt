package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.OndemandVideo
import androidx.compose.material.icons.outlined.RateReview
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.AppLanguage
import com.example.core.ArabicStrings
import com.example.core.CsvJsonlUtils
import com.example.core.EnglishStrings
import com.example.core.LocalAppStrings
import com.example.data.prefs.UserSettings
import com.example.ui.screens.GoldSetReviewScreen
import com.example.ui.screens.KbManagerScreen
import com.example.ui.screens.SavedScreen
import com.example.ui.screens.ScriptBuilderScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StatsScreen
import com.example.ui.screens.TopicReviewScreen
import com.example.ui.screens.VideoBrowserScreen
import com.example.ui.theme.KbSearchTheme
import com.example.viewmodel.LibraryViewModel
import com.example.viewmodel.ReviewViewModel
import com.example.viewmodel.SearchViewModel
import com.example.viewmodel.SettingsViewModel
import kotlinx.coroutines.launch

enum class AppDestination {
    SEARCH,
    VIDEOS,
    SAVED,
    SCRIPT_BUILDER,
    TOPIC_REVIEW,
    GOLD_SET_REVIEW,
    KNOWLEDGE_BASES,
    STATS,
    SETTINGS
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KbSearchApp(
    searchVm: SearchViewModel,
    libraryVm: LibraryViewModel,
    reviewVm: ReviewViewModel,
    settingsVm: SettingsViewModel
) {
    val settings by settingsVm.settings.collectAsStateWithLifecycle()
    val kbs by libraryVm.knowledgeBases.collectAsStateWithLifecycle()

    val strings = if (settings.language == AppLanguage.EN) EnglishStrings else ArabicStrings
    val layoutDir = if (settings.language == AppLanguage.AR) LayoutDirection.Rtl else LayoutDirection.Ltr

    var currentDestination by remember { mutableStateOf(AppDestination.SEARCH) }
    var showKbSwitcherSheet by remember { mutableStateOf(false) }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun openDrawer() = scope.launch { drawerState.open() }
    fun selectDestination(dest: AppDestination) {
        currentDestination = dest
        scope.launch { drawerState.close() }
    }
    fun showMessage(msg: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Back from any secondary screen returns smoothly to Search-first screen
    if (currentDestination != AppDestination.SEARCH) {
        BackHandler {
            if (drawerState.isOpen) {
                scope.launch { drawerState.close() }
            } else {
                currentDestination = AppDestination.SEARCH
            }
        }
    }

    CompositionLocalProvider(
        LocalLayoutDirection provides layoutDir,
        LocalAppStrings provides strings
    ) {
        KbSearchTheme(
            themeMode = settings.themeMode,
            fontSizeLevel = settings.fontSizeLevel
        ) {
            val cs = MaterialTheme.colorScheme

            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(
                        drawerContainerColor = cs.surface,
                        drawerContentColor = cs.onSurface,
                        modifier = Modifier.width(304.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 16.dp)
                        ) {
                            // Brand header
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Text(strings.appTitle, style = MaterialTheme.typography.headlineSmall, color = cs.primary)
                                Text(strings.appSubtitle, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                                Spacer(modifier = Modifier.height(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = cs.primaryContainer.copy(alpha = 0.55f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Outlined.Shield, contentDescription = null, tint = cs.primary, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(strings.offlineBadge, style = MaterialTheme.typography.labelSmall, color = cs.onPrimaryContainer)
                                    }
                                }
                            }

                            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = cs.outlineVariant)

                            DrawerGroupLabel(strings.drawerGroupCore)
                            DrawerNavEntry(strings.navSearch, Icons.Outlined.Search, currentDestination == AppDestination.SEARCH, "drawer_search") {
                                selectDestination(AppDestination.SEARCH)
                            }
                            DrawerNavEntry(strings.navVideos, Icons.Outlined.OndemandVideo, currentDestination == AppDestination.VIDEOS, "drawer_videos") {
                                selectDestination(AppDestination.VIDEOS)
                            }

                            DrawerGroupLabel(strings.drawerGroupResearch)
                            DrawerNavEntry(strings.navSaved, Icons.Outlined.Bookmarks, currentDestination == AppDestination.SAVED, "drawer_saved") {
                                selectDestination(AppDestination.SAVED)
                            }
                            DrawerNavEntry(strings.navScriptBuilder, Icons.Outlined.Description, currentDestination == AppDestination.SCRIPT_BUILDER, "drawer_script") {
                                selectDestination(AppDestination.SCRIPT_BUILDER)
                            }

                            DrawerGroupLabel(strings.drawerGroupReview)
                            DrawerNavEntry(strings.navTopicReview, Icons.Outlined.RateReview, currentDestination == AppDestination.TOPIC_REVIEW, "drawer_topic_review") {
                                selectDestination(AppDestination.TOPIC_REVIEW)
                            }
                            DrawerNavEntry(strings.navGoldSetReview, Icons.Outlined.FactCheck, currentDestination == AppDestination.GOLD_SET_REVIEW, "drawer_goldset") {
                                selectDestination(AppDestination.GOLD_SET_REVIEW)
                            }

                            DrawerGroupLabel(strings.drawerGroupSystem)
                            DrawerNavEntry(
                                "${strings.navKnowledgeBases} (${kbs.size})",
                                Icons.Outlined.Storage,
                                currentDestination == AppDestination.KNOWLEDGE_BASES,
                                "drawer_kbs"
                            ) {
                                selectDestination(AppDestination.KNOWLEDGE_BASES)
                            }
                            DrawerNavEntry(strings.navStats, Icons.Outlined.BarChart, currentDestination == AppDestination.STATS, "drawer_stats") {
                                selectDestination(AppDestination.STATS)
                            }
                            DrawerNavEntry(strings.navSettings, Icons.Outlined.Settings, currentDestination == AppDestination.SETTINGS, "drawer_settings") {
                                selectDestination(AppDestination.SETTINGS)
                            }
                        }
                    }
                }
            ) {
                Scaffold(
                    containerColor = cs.background,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(snackbarHostState) }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        when (currentDestination) {
                            AppDestination.SEARCH -> SearchScreen(
                                searchVm = searchVm,
                                libraryVm = libraryVm,
                                onOpenDrawer = ::openDrawer,
                                onOpenKbSwitcher = { showKbSwitcherSheet = true },
                                onOpenKbManager = { currentDestination = AppDestination.KNOWLEDGE_BASES },
                                onShowMessage = ::showMessage
                            )
                            AppDestination.VIDEOS -> VideoBrowserScreen(
                                libraryVm = libraryVm,
                                onOpenDrawer = ::openDrawer,
                                onShowMessage = ::showMessage
                            )
                            AppDestination.SAVED -> SavedScreen(
                                libraryVm = libraryVm,
                                onOpenDrawer = ::openDrawer,
                                onShowMessage = ::showMessage
                            )
                            AppDestination.SCRIPT_BUILDER -> ScriptBuilderScreen(
                                libraryVm = libraryVm,
                                onOpenDrawer = ::openDrawer,
                                onShowMessage = ::showMessage
                            )
                            AppDestination.TOPIC_REVIEW -> TopicReviewScreen(
                                reviewVm = reviewVm,
                                onOpenDrawer = ::openDrawer,
                                onShowMessage = ::showMessage
                            )
                            AppDestination.GOLD_SET_REVIEW -> GoldSetReviewScreen(
                                reviewVm = reviewVm,
                                onOpenDrawer = ::openDrawer,
                                onShowMessage = ::showMessage
                            )
                            AppDestination.KNOWLEDGE_BASES -> KbManagerScreen(
                                libraryVm = libraryVm,
                                settingsVm = settingsVm,
                                onOpenDrawer = ::openDrawer,
                                onNavigateToSearch = { currentDestination = AppDestination.SEARCH },
                                onShowMessage = ::showMessage
                            )
                            AppDestination.STATS -> StatsScreen(
                                libraryVm = libraryVm,
                                onOpenDrawer = ::openDrawer,
                                onRerunQuery = { query ->
                                    currentDestination = AppDestination.SEARCH
                                    searchVm.runQueryFromHistory(query)
                                }
                            )
                            AppDestination.SETTINGS -> SettingsScreen(
                                settingsVm = settingsVm,
                                onOpenDrawer = ::openDrawer
                            )
                        }
                    }
                }

                // Quick KB Switcher bottom sheet accessible right from Search header
                if (showKbSwitcherSheet) {
                    ModalBottomSheet(
                        onDismissRequest = { showKbSwitcherSheet = false },
                        containerColor = cs.surface
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(strings.navKnowledgeBases, style = MaterialTheme.typography.titleLarge)

                            if (kbs.size > 1) {
                                val isAll = settings.activeKbScope == UserSettings.SCOPE_ALL
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isAll) cs.primaryContainer else cs.surfaceVariant,
                                    border = BorderStroke(1.dp, if (isAll) cs.primary else cs.outlineVariant),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            libraryVm.selectKbScope(UserSettings.SCOPE_ALL)
                                            showKbSwitcherSheet = false
                                            searchVm.executeSearch(reset = true)
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("${strings.allSeries} (${kbs.size})", style = MaterialTheme.typography.titleMedium)
                                        if (isAll) Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = cs.primary)
                                    }
                                }
                            }

                            kbs.forEach { kb ->
                                val isSelected = settings.activeKbScope == kb.id
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSelected) cs.primaryContainer else cs.surfaceVariant,
                                    border = BorderStroke(1.dp, if (isSelected) cs.primary else cs.outlineVariant),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            libraryVm.selectKbScope(kb.id)
                                            showKbSwitcherSheet = false
                                            searchVm.executeSearch(reset = true)
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(kb.name, style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                text = "${CsvJsonlUtils.formatFileSize(kb.sizeBytes)} • ${kb.videosCount} ${strings.videosUnit} • ${kb.segmentsCount} ${strings.segmentsUnit}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = cs.onSurfaceVariant
                                            )
                                        }
                                        if (isSelected) Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = cs.primary)
                                    }
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    showKbSwitcherSheet = false
                                    currentDestination = AppDestination.KNOWLEDGE_BASES
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Outlined.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(strings.importSqliteOrZip)
                            }
                            Spacer(modifier = Modifier.height(16.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerGroupLabel(label: String) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 4.dp)
    )
}

@Composable
private fun DrawerNavEntry(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    NavigationDrawerItem(
        label = { Text(label, style = MaterialTheme.typography.labelLarge) },
        icon = { Icon(icon, contentDescription = null) },
        selected = selected,
        onClick = onClick,
        colors = NavigationDrawerItemDefaults.colors(
            selectedContainerColor = cs.primaryContainer,
            selectedIconColor = cs.onPrimaryContainer,
            selectedTextColor = cs.onPrimaryContainer,
            unselectedContainerColor = cs.surface,
            unselectedIconColor = cs.onSurfaceVariant,
            unselectedTextColor = cs.onSurface
        ),
        modifier = Modifier
            .padding(vertical = 2.dp)
            .testTag(tag)
    )
}
