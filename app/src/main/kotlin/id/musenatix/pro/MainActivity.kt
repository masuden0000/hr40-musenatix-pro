package id.musenatix.pro

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import id.musenatix.pro.data.SlotStore
import id.musenatix.pro.notifications.MuseTalkNotifier
import id.musenatix.pro.ui.screens.AccountsTab
import id.musenatix.pro.ui.screens.MuseTalkTab
import id.musenatix.pro.ui.screens.SettingsTab
import id.musenatix.pro.ui.theme.MusenatixCustomTheme

class MainActivity : ComponentActivity() {

    private var selectedTab by mutableIntStateOf(0)
    private var slotsState by mutableStateOf<List<SlotStore.SlotInfo>>(emptyList())
    private var supabaseConfigState by mutableStateOf(SlotStore.SupabaseConfig())
    private var darkThemeState by mutableStateOf(true)

    private val notifPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        MuseTalkNotifier.ensureChannel(this)
        refreshStateFromDisk()
        MuseTalkNotifier.syncSchedule(this)
        handleIntentTab(intent)
        maybeRequestNotificationPermission()

        setContent {
            MusenatixCustomTheme(darkTheme = darkThemeState) {
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    bottomBar = {
                        NavigationBar {
                            NavigationBarItem(
                                selected = selectedTab == 0,
                                onClick = { selectedTab = 0 },
                                icon = { Icon(Icons.Rounded.GridView, contentDescription = "Akun") },
                                label = { Text("Akun") }
                            )
                            NavigationBarItem(
                                selected = selectedTab == 1,
                                onClick = { selectedTab = 1 },
                                icon = { Icon(Icons.Rounded.Chat, contentDescription = "Muse Talk") },
                                label = { Text("Muse Talk") }
                            )
                            NavigationBarItem(
                                selected = selectedTab == 2,
                                onClick = { selectedTab = 2 },
                                icon = { Icon(Icons.Rounded.Settings, contentDescription = "Pengaturan") },
                                label = { Text("Pengaturan") }
                            )
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        when (selectedTab) {
                            0 -> AccountsTab(
                                slots = slotsState,
                                onRefreshSlots = { slotsState = SlotStore.getAllSlots(this@MainActivity) }
                            )
                            1 -> MuseTalkTab(
                                config = supabaseConfigState,
                                onConfigUpdated = { supabaseConfigState = it }
                            )
                            else -> SettingsTab(
                                config = supabaseConfigState,
                                darkTheme = darkThemeState,
                                onConfigUpdated = { supabaseConfigState = it },
                                onThemeChanged = { darkThemeState = it }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntentTab(intent)
    }

    override fun onResume() {
        super.onResume()
        refreshStateFromDisk()
    }

    private fun refreshStateFromDisk() {
        slotsState = SlotStore.getAllSlots(this)
        supabaseConfigState = SlotStore.getSupabaseConfig(this)
        darkThemeState = SlotStore.isDarkTheme(this)
    }

    private fun handleIntentTab(intent: Intent?) {
        when (intent?.getStringExtra(MuseTalkNotifier.EXTRA_OPEN_TAB)) {
            "musetalk" -> selectedTab = 1
            "settings" -> selectedTab = 2
        }
    }

    private fun maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            SlotStore.getSupabaseConfig(this).notificationsEnabled &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
