package com.todol.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.viewModels
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import com.todol.app.ui.AccountScreen
import com.todol.app.ui.AccountTab
import com.todol.app.ui.ExamsScreen
import com.todol.app.ui.FocusScreen
import com.todol.app.ui.InfoScreen
import com.todol.app.ui.TasksScreen
import com.todol.app.ui.ToDoTheme

class MainActivity : FragmentActivity() {
    private val vm: TodoViewModel by viewModels()

    /** Opening the app silences a ringing timer. */
    override fun onResume() {
        super.onResume()
        AlarmService.stop(this)
    }

    // The info vault locks itself after the app has been away for a minute
    override fun onStart() {
        super.onStart()
        vm.onAppForegrounded()
    }

    override fun onStop() {
        super.onStop()
        vm.onAppBackgrounded()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Notifications.ensureChannel(this)
        ExamRefresh.schedule(this, replace = false)
        setContent {
            ToDoTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    ToDoApp(vm)
                }
            }
        }
    }
}

private data class Tab(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

private val TABS = listOf(
    Tab("משימות", Icons.Filled.TaskAlt),
    Tab("פוקוס", Icons.Filled.Timer),
    Tab("מבחנים", Icons.Filled.CalendarMonth),
    Tab("מידע", Icons.Filled.Lock),
    Tab("חשבון", Icons.Filled.AccountCircle),
)

@Composable
fun ToDoApp(vm: TodoViewModel = viewModel()) {
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // Once, after the update: offer to back the data up to an account
    if (vm.accountPromptPending) {
        AccountScreen(vm, firstRun = true, onClose = { vm.dismissAccountPrompt() })
    } else {
        MainScaffold(vm)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MainScaffold(vm: TodoViewModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val keyboardOpen = WindowInsets.isImeVisible
    Scaffold(
        modifier = Modifier.imePadding(),
        bottomBar = {
            if (!keyboardOpen) NavigationBar {
                TABS.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Icon(t.icon, contentDescription = t.label) },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (tab) {
                0 -> TasksScreen(vm)
                1 -> FocusScreen(vm)
                2 -> ExamsScreen(vm)
                3 -> InfoScreen(vm)
                else -> AccountTab(vm, onClose = { tab = 0 })
            }
        }
    }
}
