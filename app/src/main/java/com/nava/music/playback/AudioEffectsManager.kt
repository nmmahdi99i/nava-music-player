package com.nava.music.playback

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import com.nava.music.domain.model.EqBandInfo
import com.nava.music.domain.model.EqualizerUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

class AudioEffectsManager(context: Context) {

    companion object {
        private const val PREFS_NAME = "nava_audio_fx_prefs"
        private const val KEY_ENABLED = "eq_enabled"
        private const val KEY_PRESET = "eq_preset"
        private const val KEY_BASS = "eq_bass"
        private const val KEY_BANDS = "eq_bands_csv"

        // 0=Flat, 1=Bass Boost, 2=Pop, 3=Rock, 4=Classical, 5=Vocal, 6=Custom
        val PRESET_BAND_RATIOS: List<List<Float>> = listOf(
            listOf(0f, 0f, 0f, 0f, 0f),
            listOf(0.85f, 0.55f, 0.05f, 0.10f, 0.20f),
            listOf(-0.15f, 0.35f, 0.55f, 0.40f, -0.10f),
            listOf(0.65f, 0.25f, -0.20f, 0.40f, 0.65f),
            listOf(0.45f, 0.20f, -0.10f, 0.30f, 0.55f),
            listOf(-0.25f, 0.10f, 0.65f, 0.55f, 0.15f)
        )
    }

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var currentSessionId: Int = 0

    private val _state = MutableStateFlow(loadInitialUiState())
    val state: StateFlow<EqualizerUiState> = _state.asStateFlow()

    private fun loadInitialUiState(): EqualizerUiState {
        val enabled = prefs.getBoolean(KEY_ENABLED, false)
        val preset = prefs.getInt(KEY_PRESET, 0)
        val bass = prefs.getInt(KEY_BASS, 0).coerceIn(0, 1000)
        val defaultFreqs = listOf(60, 230, 910, 3600, 14000)
        val savedBands = parseSavedBands()
        val bands = defaultFreqs.mapIndexed { idx, hz ->
            EqBandInfo(
                index = idx,
                centerFreqHz = hz,
                levelMb = savedBands.getOrElse(idx) { 0 }
            )
        }
        return EqualizerUiState(
            isSupported = true,
            isEnabled = enabled,
            selectedPresetIndex = preset,
            minLevelMb = -1500,
            maxLevelMb = 1500,
            bands = bands,
            bassBoostStrength = bass,
            audioSessionId = currentSessionId
        )
    }

    private fun parseSavedBands(): List<Int> {
        val raw = prefs.getString(KEY_BANDS, null) ?: return emptyList()
        return raw.split(",").mapNotNull { it.trim().toIntOrNull() }
    }

    private fun saveCurrentState(st: EqualizerUiState) {
        prefs.edit()
            .putBoolean(KEY_ENABLED, st.isEnabled)
            .putInt(KEY_PRESET, st.selectedPresetIndex)
            .putInt(KEY_BASS, st.bassBoostStrength)
            .putString(KEY_BANDS, st.bands.joinToString(",") { it.levelMb.toString() })
            .apply()
    }

    @Synchronized
    fun attachToSession(audioSessionId: Int) {
        if (audioSessionId == 0) return
        if (audioSessionId == currentSessionId && equalizer != null) return

        releaseInternal()
        currentSessionId = audioSessionId

        val current = _state.value
        try {
            val eq = Equalizer(0, audioSessionId)
            val numBands = eq.numberOfBands.toInt().coerceAtLeast(1)
            val range = eq.bandLevelRange
            val minMb = range[0].toInt()
            val maxMb = range[1].toInt()

            val savedBands = parseSavedBands()
            val bandInfos = (0 until numBands).map { i ->
                val bandShort = i.toShort()
                val freqHz = (eq.getCenterFreq(bandShort) / 1000).coerceAtLeast(1)
                val targetMb = savedBands.getOrElse(i) {
                    current.bands.getOrNull(i)?.levelMb ?: 0
                }.coerceIn(minMb, maxMb)
                try {
                    eq.setBandLevel(bandShort, targetMb.toShort())
                } catch (_: Throwable) {
                }
                EqBandInfo(index = i, centerFreqHz = freqHz, levelMb = targetMb)
            }
            eq.enabled = current.isEnabled
            equalizer = eq

            try {
                val bb = BassBoost(0, audioSessionId)
                bb.setStrength(current.bassBoostStrength.coerceIn(0, 1000).toShort())
                bb.enabled = current.isEnabled && current.bassBoostStrength > 0
                bassBoost = bb
            } catch (_: Throwable) {
                bassBoost = null
            }

            _state.value = current.copy(
                isSupported = true,
                minLevelMb = minMb,
                maxLevelMb = maxMb,
                bands = bandInfos,
                audioSessionId = audioSessionId
            )
        } catch (_: Throwable) {
            equalizer = null
            bassBoost = null
            _state.value = current.copy(
                isSupported = false,
                audioSessionId = audioSessionId
            )
        }
    }

    @Synchronized
    fun setEnabled(enabled: Boolean) {
        val current = _state.value
        try {
            equalizer?.enabled = enabled
            bassBoost?.enabled = enabled && current.bassBoostStrength > 0
        } catch (_: Throwable) {
        }
        val updated = current.copy(isEnabled = enabled)
        _state.value = updated
        saveCurrentState(updated)
    }

    @Synchronized
    fun setBandLevel(bandIndex: Int, levelMb: Int) {
        val current = _state.value
        val clamped = levelMb.coerceIn(current.minLevelMb, current.maxLevelMb)
        try {
            equalizer?.setBandLevel(bandIndex.toShort(), clamped.toShort())
        } catch (_: Throwable) {
        }
        val newBands = current.bands.map { b ->
            if (b.index == bandIndex) b.copy(levelMb = clamped) else b
        }
        val updated = current.copy(
            bands = newBands,
            selectedPresetIndex = PRESET_BAND_RATIOS.size
        )
        _state.value = updated
        saveCurrentState(updated)
    }

    @Synchronized
    fun applyPreset(presetIndex: Int) {
        val current = _state.value
        val ratios = PRESET_BAND_RATIOS.getOrNull(presetIndex) ?: return
        val maxAbs = maxOf(abs(current.maxLevelMb), abs(current.minLevelMb))

        val newBands = current.bands.mapIndexed { idx, band ->
            val ratio = if (ratios.size == current.bands.size) {
                ratios[idx]
            } else {
                val mapped = ((idx.toFloat() / (current.bands.size - 1).coerceAtLeast(1)) * (ratios.size - 1))
                    .toInt()
                    .coerceIn(0, ratios.lastIndex)
                ratios[mapped]
            }
            val level = (ratio * maxAbs * 0.72f).toInt().coerceIn(current.minLevelMb, current.maxLevelMb)
            try {
                equalizer?.setBandLevel(band.index.toShort(), level.toShort())
            } catch (_: Throwable) {
            }
            band.copy(levelMb = level)
        }

        val targetBass = when (presetIndex) {
            1 -> 650
            0 -> 0
            else -> current.bassBoostStrength
        }
        try {
            equalizer?.enabled = true
            bassBoost?.setStrength(targetBass.toShort())
            bassBoost?.enabled = targetBass > 0
        } catch (_: Throwable) {
        }

        val updated = current.copy(
            isEnabled = true,
            selectedPresetIndex = presetIndex,
            bands = newBands,
            bassBoostStrength = targetBass
        )
        _state.value = updated
        saveCurrentState(updated)
    }

    @Synchronized
    fun setBassBoost(strength: Int) {
        val current = _state.value
        val clamped = strength.coerceIn(0, 1000)
        try {
            bassBoost?.setStrength(clamped.toShort())
            bassBoost?.enabled = current.isEnabled && clamped > 0
        } catch (_: Throwable) {
        }
        val updated = current.copy(bassBoostStrength = clamped)
        _state.value = updated
        saveCurrentState(updated)
    }

    @Synchronized
    fun release() {
        releaseInternal()
        currentSessionId = 0
    }

    private fun releaseInternal() {
        try { equalizer?.release() } catch (_: Throwable) {}
        try { bassBoost?.release() } catch (_: Throwable) {}
        equalizer = null
        bassBoost = null
    }
}
