package com.example

import android.Manifest
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.ime.KeyboardPreferences
import com.example.ui.screens.PlaygroundScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SetupScreen
import com.example.ui.theme.VKeyTheme
import com.example.util.ImeStatusHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class AppTab(
    val key: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
) {
    SETUP(
        key = MainActivity.TAB_SETUP,
        labelRes = R.string.nav_setup,
        selectedIcon = Icons.Rounded.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        testTag = "nav_setup",
    ),
    PLAYGROUND(
        key = MainActivity.TAB_PLAYGROUND,
        labelRes = R.string.nav_playground,
        selectedIcon = Icons.Rounded.EditNote,
        unselectedIcon = Icons.Outlined.EditNote,
        testTag = "nav_playground",
    ),
    SETTINGS(
        key = MainActivity.TAB_SETTINGS,
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Rounded.Tune,
        unselectedIcon = Icons.Outlined.Tune,
        testTag = "nav_settings",
    ),
}

class MainActivity : ComponentActivity() {

    private var initialTabState = mutableStateOf(AppTab.SETUP)
    private var requestMicState = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        initialTabState.value = resolveTabFromIntent(intent)
        requestMicState.value = intent?.getBooleanExtra(EXTRA_REQUEST_MIC, false) == true

        val preferences = KeyboardPreferences.getInstance(this)
        setContent {
            val settings by preferences.settings.collectAsState()
            VKeyTheme(themeMode = settings.themeMode) {
                HmbKeyboardApp(
                    preferences = preferences,
                    initialTab = initialTabState.value,
                    requestMicPermission = requestMicState.value,
                    onConsumeInitialTab = { initialTabState.value = it },
                    onMicRequestConsumed = { requestMicState.value = false },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        initialTabState.value = resolveTabFromIntent(intent)
        if (intent.getBooleanExtra(EXTRA_REQUEST_MIC, false)) {
            requestMicState.value = true
        }
    }

    private fun resolveTabFromIntent(intent: Intent?): AppTab {
        return when (intent?.getStringExtra(EXTRA_OPEN_TAB)) {
            TAB_SETTINGS -> AppTab.SETTINGS
            TAB_PLAYGROUND -> AppTab.PLAYGROUND
            else -> AppTab.SETUP
        }
    }

    companion object {
        const val EXTRA_OPEN_TAB = "open_tab"
        const val EXTRA_REQUEST_MIC = "request_mic_permission"
        const val TAB_SETUP = "setup"
        const val TAB_PLAYGROUND = "playground"
        const val TAB_SETTINGS = "settings"
    }
}

@Composable
private fun HmbKeyboardApp(
    preferences: KeyboardPreferences,
    initialTab: AppTab,
    requestMicPermission: Boolean,
    onConsumeInitialTab: (AppTab) -> Unit,
    onMicRequestConsumed: () -> Unit,
) {
    val context = LocalContext.current
    val settings by preferences.settings.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val settingsErrorMsg = stringResource(R.string.setup_settings_error)
    val micDeniedMsg = stringResource(R.string.msg_mic_permission_needed)

    var selectedTab by remember { mutableStateOf(initialTab) }
    var imeStatus by remember { mutableStateOf(ImeStatusHelper.getStatus(context)) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted) {
            scope.launch { snackbarHostState.showSnackbar(micDeniedMsg) }
        }
    }

    LaunchedEffect(requestMicPermission) {
        if (requestMicPermission) {
            onMicRequestConsumed()
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(initialTab) {
        selectedTab = initialTab
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        imeStatus = ImeStatusHelper.getStatus(context)
    }

    var refreshTrigger by remember { mutableStateOf(0) }
    LaunchedEffect(refreshTrigger) {
        if (refreshTrigger > 0) {
            repeat(6) {
                delay(700L)
                imeStatus = ImeStatusHelper.getStatus(context)
            }
        }
    }

    if (selectedTab != AppTab.SETUP) {
        BackHandler {
            selectedTab = AppTab.SETUP
            onConsumeInitialTab(AppTab.SETUP)
        }
    }

    val openImeSettings: () -> Unit = {
        val opened = ImeStatusHelper.openInputMethodSettings(context)
        if (!opened) {
            scope.launch { snackbarHostState.showSnackbar(settingsErrorMsg) }
        }
    }

    val pickDefaultIme: () -> Unit = {
        val opened = ImeStatusHelper.showInputMethodPicker(context)
        refreshTrigger++
        if (!opened) {
            scope.launch { snackbarHostState.showSnackbar(settingsErrorMsg) }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            CompactBottomBar(
                selectedTab = selectedTab,
                onSelectTab = { tab ->
                    selectedTab = tab
                    onConsumeInitialTab(tab)
                    imeStatus = ImeStatusHelper.getStatus(context)
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when (selectedTab) {
                AppTab.SETUP -> SetupScreen(
                    status = imeStatus,
                    onOpenImeSettings = openImeSettings,
                    onPickDefaultIme = pickDefaultIme,
                    onOpenPlayground = {
                        selectedTab = AppTab.PLAYGROUND
                        onConsumeInitialTab(AppTab.PLAYGROUND)
                    },
                )

                AppTab.PLAYGROUND -> PlaygroundScreen(
                    settings = settings,
                    status = imeStatus,
                    onOpenSettingsTab = {
                        selectedTab = AppTab.SETTINGS
                        onConsumeInitialTab(AppTab.SETTINGS)
                    },
                )

                AppTab.SETTINGS -> SettingsScreen(
                    settings = settings,
                    preferences = preferences,
                    onOpenImeSettings = openImeSettings,
                    onPickDefaultIme = pickDefaultIme,
                )
            }
        }
    }
}

@Composable
private fun CompactBottomBar(
    selectedTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppTab.entries.forEach { tab ->
                val selected = selectedTab == tab
                val label = stringResource(tab.labelRes)
                val iconTint = if (selected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
                val labelColor = if (selected) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(bounded = true),
                            role = Role.Tab,
                            onClick = { onSelectTab(tab) },
                        )
                        .testTag(tab.testTag),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                ) {
                    Box(
                        modifier = Modifier
                            .width(48.dp)
                            .height(26.dp)
                            .clip(CircleShape)
                            .background(
                                if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = label,
                            tint = iconTint,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = labelColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
