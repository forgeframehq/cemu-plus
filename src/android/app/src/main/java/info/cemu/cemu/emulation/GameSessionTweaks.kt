package info.cemu.cemu.emulation

import android.app.Activity
import android.app.GameManager
import android.app.GameState
import android.os.Build

// small things that help a handheld like the Odin 2 while a game runs
internal object GameSessionTweaks {
    // the fastest refresh rate the screen has at its current resolution. Frame generation can only show as many
    // frames as the screen refreshes, so a screen left at 60 Hz would cap it. Screens with one rate are untouched
    fun useHighestRefreshRate(activity: Activity) {
        val display = activity.display ?: return
        val current = display.mode
        val fastest = display.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .maxByOrNull { it.refreshRate }
            ?: return
        if (fastest.refreshRate <= current.refreshRate + 0.5f) return
        val attributes = activity.window.attributes
        attributes.preferredDisplayModeId = fastest.modeId
        activity.window.attributes = attributes
    }

    // tells Android that a game is being played, or that it isn't anymore. Game mode and the performance tools of
    // the device use it to keep the CPU and GPU clocks up during play instead of letting them drop and stutter
    fun setPlaying(activity: Activity, playing: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val gameManager = activity.getSystemService(GameManager::class.java) ?: return
        runCatching {
            gameManager.setGameState(
                GameState(false, if (playing) GameState.MODE_GAMEPLAY_UNINTERRUPTIBLE else GameState.MODE_NONE)
            )
        }
    }
}
