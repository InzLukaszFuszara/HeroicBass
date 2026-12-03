package pl.heroicbass.launcher.ui

import android.os.Bundle
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import pl.heroicbass.launcher.core.console.ControllerLayout
import pl.heroicbass.launcher.core.console.Controllers
import pl.heroicbass.launcher.core.console.PadButton
import pl.heroicbass.launcher.ui.screens.ConsoleScreen
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WineBar
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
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
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.graphics.vector.ImageVector
import pl.heroicbass.launcher.ui.screens.AccountsScreen
import pl.heroicbass.launcher.ui.screens.DownloadsScreen
import pl.heroicbass.launcher.ui.screens.LibraryScreen
import pl.heroicbass.launcher.ui.screens.SettingsScreen
import pl.heroicbass.launcher.ui.screens.WineScreen
import pl.heroicbass.launcher.ui.theme.HeroicBassTheme

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    private fun layoutOf(device: InputDevice?) =
        if (device == null) ControllerLayout.XBOX else Controllers.detect(device.vendorId, device.productId, device.name ?: "")

    private fun isPad(e: InputEvent) =
        e.isFromSource(InputDevice.SOURCE_GAMEPAD) || e.isFromSource(InputDevice.SOURCE_JOYSTICK) || e.isFromSource(InputDevice.SOURCE_DPAD)

    private fun padButton(code: Int): PadButton? = when (code) {
        KeyEvent.KEYCODE_BUTTON_A -> PadButton.SOUTH
        KeyEvent.KEYCODE_BUTTON_B -> PadButton.EAST
        KeyEvent.KEYCODE_BUTTON_X -> PadButton.WEST
        KeyEvent.KEYCODE_BUTTON_Y -> PadButton.NORTH
        KeyEvent.KEYCODE_BUTTON_L1 -> PadButton.L1
        KeyEvent.KEYCODE_BUTTON_R1 -> PadButton.R1
        KeyEvent.KEYCODE_BUTTON_SELECT -> PadButton.SELECT
        KeyEvent.KEYCODE_BUTTON_START -> PadButton.START
        KeyEvent.KEYCODE_BUTTON_MODE -> PadButton.GUIDE
        KeyEvent.KEYCODE_DPAD_UP -> PadButton.UP
        KeyEvent.KEYCODE_DPAD_DOWN -> PadButton.DOWN
        KeyEvent.KEYCODE_DPAD_LEFT -> PadButton.LEFT
        KeyEvent.KEYCODE_DPAD_RIGHT -> PadButton.RIGHT
        else -> null
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val b = padButton(event.keyCode)
        if (b != null && isPad(event) && event.repeatCount == 0) {
            if (vm.onPad(b, event.action == KeyEvent.ACTION_DOWN, layoutOf(event.device))) return true
        } else if (b != null && vm.state.value.consoleMode && event.action == KeyEvent.ACTION_DOWN) {
            // Przytrzymany kierunek (pad, klawiatura, pilot) powtarza ruch;
            // przytrzymany przycisk akcji NIE może ponownie uruchamiać gry.
            val isDirection = b in setOf(PadButton.UP, PadButton.DOWN, PadButton.LEFT, PadButton.RIGHT)
            if (isDirection || !isPad(event)) return vm.onPad(b, true, vm.state.value.layout)
            return true
        } else if (vm.state.value.consoleMode && event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER -> return vm.onPad(PadButton.SOUTH, true, ControllerLayout.XBOX)
                KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BACK -> return vm.onPad(PadButton.EAST, true, ControllerLayout.XBOX)
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private var hatX = 0f
    private var hatY = 0f

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (isPad(event) && event.action == MotionEvent.ACTION_MOVE && vm.state.value.consoleMode) {
            val layout = layoutOf(event.device)
            // krzyżak zgłaszany jako oś HAT
            val hx = event.getAxisValue(MotionEvent.AXIS_HAT_X)
            val hy = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
            if (hx != hatX || hy != hatY) {
                when {
                    hx < -0.5f && hatX >= -0.5f -> vm.onPad(PadButton.LEFT, true, layout)
                    hx > 0.5f && hatX <= 0.5f -> vm.onPad(PadButton.RIGHT, true, layout)
                    hy < -0.5f && hatY >= -0.5f -> vm.onPad(PadButton.UP, true, layout)
                    hy > 0.5f && hatY <= 0.5f -> vm.onPad(PadButton.DOWN, true, layout)
                }
                hatX = hx; hatY = hy
            }
            vm.onStick(event.getAxisValue(MotionEvent.AXIS_X), event.getAxisValue(MotionEvent.AXIS_Y), layout)
            return true
        }
        return super.dispatchGenericMotionEvent(event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { HeroicBassTheme { App(vm) } }
    }
}

private data class Dest(val label: String, val icon: ImageVector)

private val destinations = listOf(
    Dest("Biblioteka", Icons.Default.GridView),
    Dest("Pobieranie", Icons.Default.Download),
    Dest("Wine", Icons.Default.WineBar),
    Dest("Konta", Icons.Default.AccountCircle),
    Dest("Logi", Icons.Default.Description),
    Dest("Ustawienia", Icons.Default.Settings),
)

@androidx.compose.runtime.Composable
private fun App(vm: MainViewModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val state by vm.state.collectAsState()
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        state.message?.let { snack.showSnackbar(it); vm.dismissMessage() }
    }
    if (state.consoleMode) {
        Box(Modifier.fillMaxSize()) {
            ConsoleScreen(vm)
            SnackbarHost(snack, Modifier.align(Alignment.BottomCenter))
        }
        return
    }
    Scaffold(snackbarHost = { SnackbarHost(snack) }) { pad ->
        Row(Modifier.fillMaxSize().padding(pad)) {
            NavigationRail {
                destinations.forEachIndexed { i, d ->
                    NavigationRailItem(selected = tab == i, onClick = { tab = i },
                        icon = { Icon(d.icon, d.label) }, label = { Text(d.label) })
                }
            }
            when (tab) {
                0 -> LibraryScreen(vm)
                1 -> DownloadsScreen(vm)
                2 -> WineScreen(vm)
                3 -> AccountsScreen(vm)
                4 -> pl.heroicbass.launcher.ui.screens.LogsScreen(vm)
                else -> SettingsScreen(vm)
            }
        }
    }
}
