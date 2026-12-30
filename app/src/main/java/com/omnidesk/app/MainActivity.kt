package com.omnidesk.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.omnidesk.app.ui.screens.CatalogScreen
import com.omnidesk.app.ui.screens.DevicesScreen
import com.omnidesk.app.ui.screens.HomeScreen
import com.omnidesk.app.ui.screens.SettingsScreen
import com.omnidesk.app.ui.screens.TestLabScreen
import com.omnidesk.app.ui.theme.OmniDeskTheme

private data class NavTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

private val NAV_TABS = listOf(
    NavTab("Home", Icons.Rounded.Home, Icons.Outlined.Home),
    NavTab("Full OS", Icons.Rounded.Science, Icons.Outlined.Science),
    NavTab("TV & Devices", Icons.Rounded.Devices, Icons.Outlined.Devices),
    NavTab("Catalog", Icons.Rounded.Download, Icons.Outlined.Download),
    NavTab("Settings", Icons.Rounded.Settings, Icons.Outlined.Settings),
)

class MainActivity : ComponentActivity() {
    private var initialTabState = mutableIntStateOf(0)
    private var initialLabModeState = mutableStateOf("native_linux")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleNavIntent(intent)
        enableEdgeToEdge()
        val app = application as OmniDeskApp
        setContent {
            val settings by app.preferences.state.collectAsState()
            OmniDeskTheme(
                themeMode = settings.themeMode,
                dynamicColor = settings.dynamicColor,
            ) {
                OmniDeskRoot(
                    app = app,
                    requestedTab = initialTabState.intValue,
                    requestedLabMode = initialLabModeState.value,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleNavIntent(intent)
    }

    private fun handleNavIntent(intent: Intent?) {
        if (intent?.hasExtra("open_tab") == true) {
            initialTabState.intValue = intent.getIntExtra("open_tab", 0).coerceIn(0, 4)
        }
        intent?.getStringExtra("lab_mode")?.let {
            initialLabModeState.value = it
        }
    }
}

@Composable
private fun OmniDeskRoot(
    app: OmniDeskApp,
    requestedTab: Int,
    requestedLabMode: String,
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(requestedTab) }
    var activeLabMode by rememberSaveable { mutableStateOf(requestedLabMode) }

    LaunchedEffect(requestedTab, requestedLabMode) {
        if (requestedTab != 0) selectedTab = requestedTab
        activeLabMode = requestedLabMode
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        bottomBar = {
            NavigationBar {
                NAV_TABS.forEachIndexed { idx, tab ->
                    val selected = selectedTab == idx
                    NavigationBarItem(
                        selected = selected,
                        onClick = { selectedTab = idx },
                        icon = {
                            Icon(
                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tab.label,
                            )
                        },
                        label = { Text(tab.label, maxLines = 1) },
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            Crossfade(targetState = selectedTab, label = "tab_crossfade") { tab ->
                when (tab) {
                    0 -> HomeScreen(
                        app = app,
                        onOpenTab = { selectedTab = it },
                        onOpenLabMode = { mode ->
                            activeLabMode = mode
                            selectedTab = 1
                        },
                    )
                    1 -> TestLabScreen(
                        app = app,
                        requestedMode = activeLabMode,
                        onOpenCatalog = { selectedTab = 3 },
                    )
                    2 -> DevicesScreen(app = app)
                    3 -> CatalogScreen(
                        app = app,
                        onBootInLab = {
                            activeLabMode = "qemu"
                            selectedTab = 1
                        },
                    )
                    4 -> SettingsScreen(app = app)
                }
            }
        }
    }
}
