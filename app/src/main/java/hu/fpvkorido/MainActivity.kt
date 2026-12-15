package hu.fpvkorido

import android.content.Intent
import android.hardware.usb.UsbManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import hu.fpvkorido.ui.AppTheme
import hu.fpvkorido.ui.PilotsScreen
import hu.fpvkorido.ui.RaceScreen
import hu.fpvkorido.ui.ResultsScreen
import hu.fpvkorido.ui.ReviewScreen
import hu.fpvkorido.ui.SettingsScreen

class MainActivity : ComponentActivity() {
    private val model: AppModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleUsbIntent(intent)
        setContent {
            val s by model.settings.collectAsState()
            AppTheme(s.uiScale) { App(model) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleUsbIntent(intent)
    }

    private fun handleUsbIntent(i: Intent?) {
        if (i?.action == UsbManager.ACTION_USB_DEVICE_ATTACHED && model.live.value.node == null) model.connectUsb()
    }

    fun keepScreenOn(on: Boolean) {
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}

@androidx.compose.runtime.Composable
private fun App(m: AppModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val review by m.reviewRaceId.collectAsState()
    val live by m.live.collectAsState()
    val msg by m.message.collectAsState()
    val snack = remember { SnackbarHostState() }
    val activity = androidx.compose.ui.platform.LocalContext.current as? MainActivity

    LaunchedEffect(msg) {
        msg?.let { snack.showSnackbar(it); m.message.value = null }
    }
    // screen stays on while a timer is connected (calibration, racing)
    LaunchedEffect(live.node != null) { activity?.keepScreenOn(live.node != null) }
    // a finished race opens on the results tab
    LaunchedEffect(review) { if (review != null) tab = 2 }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            if (live.phase == Phase.IDLE) NavigationBar {
                NavigationBarItem(tab == 0, { tab = 0; m.reviewRaceId.value = null }, { Icon(Icons.Filled.PlayArrow, null) }, label = { Text(t("Futam", "Race")) })
                NavigationBarItem(tab == 1, { tab = 1; m.reviewRaceId.value = null }, { Icon(Icons.Filled.Person, null) }, label = { Text(t("Pilóták", "Pilots")) })
                NavigationBarItem(tab == 2, { tab = 2; m.reviewRaceId.value = null }, { Icon(Icons.Filled.List, null) }, label = { Text(t("Eredmények", "Results")) })
                NavigationBarItem(tab == 3, { tab = 3; m.reviewRaceId.value = null }, { Icon(Icons.Filled.Settings, null) }, label = { Text(t("Beállítások", "Settings")) })
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            val rid = review
            when {
                live.phase != Phase.IDLE -> RaceScreen(m)
                rid != null -> {
                    BackHandler { m.reviewRaceId.value = null }
                    ReviewScreen(m, rid) { m.reviewRaceId.value = null }
                }
                tab == 0 -> RaceScreen(m)
                tab == 1 -> PilotsScreen(m)
                tab == 2 -> ResultsScreen(m) { m.reviewRaceId.value = it }
                else -> SettingsScreen(m)
            }
        }
    }
}
