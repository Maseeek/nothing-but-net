package com.nothingbutnet.live.data.local

import android.content.Context
import android.content.SharedPreferences
import com.nothingbutnet.live.engine.EngineConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

data class SettingsState(
    val miniHoop: Boolean = false,
    val hasNet: Boolean = true,
    val heightCm: Int = 180,
    val targetRelease: Int = 52,
    val voice: Boolean = false,
    val haptics: Boolean = true,
    val showEngineStats: Boolean = false,
    /** Film with the selfie camera, so the screen faces the shooter. */
    val frontCamera: Boolean = false,
) {
    fun engineConfig() = EngineConfig(
        ballToRim = if (miniHoop) 0.2f else 0.264f,
        hasNet = hasNet,
        // A jump shot leaves the hand at roughly 1.2 times standing height. The rim is at 3.05 m.
        releaseDropM = (3.05f - 0.012f * heightCm).coerceIn(0.2f, 1.8f),
    )
}

@Singleton
class Settings @Inject constructor(@ApplicationContext context: Context) {
    private val prefs: SharedPreferences by lazy { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    private val _state by lazy { MutableStateFlow(read()) }
    val state: StateFlow<SettingsState> get() = _state

    fun update(change: (SettingsState) -> SettingsState) {
        val s = change(_state.value)
        _state.value = s
        prefs.edit()
            .putBoolean("miniHoop", s.miniHoop)
            .putBoolean("hasNet", s.hasNet)
            .putInt("heightCm", s.heightCm)
            .putInt("targetRelease", s.targetRelease)
            .putBoolean("voice", s.voice)
            .putBoolean("haptics", s.haptics)
            .putBoolean("showEngineStats", s.showEngineStats)
            .putBoolean("frontCamera", s.frontCamera)
            .apply()
    }

    private fun read(): SettingsState {
        val d = SettingsState()
        return SettingsState(
            miniHoop = prefs.getBoolean("miniHoop", d.miniHoop),
            hasNet = prefs.getBoolean("hasNet", d.hasNet),
            heightCm = prefs.getInt("heightCm", d.heightCm),
            targetRelease = prefs.getInt("targetRelease", d.targetRelease),
            voice = prefs.getBoolean("voice", d.voice),
            haptics = prefs.getBoolean("haptics", d.haptics),
            showEngineStats = prefs.getBoolean("showEngineStats", d.showEngineStats),
            frontCamera = prefs.getBoolean("frontCamera", d.frontCamera),
        )
    }
}
