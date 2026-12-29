package fi.commuther

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.viewmodel.compose.viewModel
import fi.commuther.ui.AddCommuteScreen
import fi.commuther.ui.GraphScreen
import fi.commuther.ui.MainScreen
import fi.commuther.ui.MainViewModel
import fi.commuther.ui.OptionsScreen
import fi.commuther.ui.PickOnMapScreen
import fi.commuther.ui.RoutesScreen
import fi.commuther.ui.Screen
import org.osmdroid.config.Configuration
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().apply {
            // OpenStreetMap's tile servers require an identifying user agent.
            userAgentValue = "Commuther/0.1 ($packageName)"
            osmdroidBasePath = File(cacheDir, "osmdroid")
            osmdroidTileCache = File(cacheDir, "osmdroid/tiles")
        }
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(background = Color.White, surface = Color.White)) {
                Surface(Modifier.fillMaxSize()) {
                    val vm: MainViewModel = viewModel()
                    BackHandler(enabled = vm.stack.size > 1) { vm.back() }
                    when (val screen = vm.screen) {
                        Screen.Main -> MainScreen(vm)
                        Screen.Graphs -> GraphScreen(vm)
                        Screen.Routes -> RoutesScreen(vm)
                        Screen.AddCommute -> AddCommuteScreen(vm)
                        Screen.PickOnMap -> PickOnMapScreen(vm)
                        is Screen.Options -> OptionsScreen(vm, screen.id)
                    }
                }
            }
        }
    }
}
