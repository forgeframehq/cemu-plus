package info.cemu.cemu.common.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import info.cemu.cemu.common.settings.AppSettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

// whether the app draws its menus on pure black. It is Compose state, so every screen that reads a color from
// WiiUColors or the themes redraws as soon as the setting changes
object PureBlack {
    var isEnabled by mutableStateOf(true)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // reads the setting before the first screen is drawn, so the app never flashes white, then follows its changes
    fun init() {
        isEnabled = runBlocking { AppSettingsStore.dataStore.data.first().guiSettings.isPureBlackTheme }
        scope.launch {
            AppSettingsStore.dataStore.data
                .map { it.guiSettings.isPureBlackTheme }
                .distinctUntilChanged()
                .collect { isEnabled = it }
        }
    }

    suspend fun setEnabled(enabled: Boolean) {
        isEnabled = enabled
        AppSettingsStore.dataStore.updateData { it.copy(guiSettings = it.guiSettings.copy(isPureBlackTheme = enabled)) }
    }
}
