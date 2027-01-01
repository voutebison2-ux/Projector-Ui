package com.projector.launcher.core.lock

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class LockScreenController(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val keyBuffer = mutableListOf<DpadKey>()
    private val pinBuffer = StringBuilder()

    init {
        // Seed default numeric PIN "1111" once on first run so the 3-screen flow is immediately testable.
        if (!prefs.getBoolean(KEY_PIN_INITIALIZED, false)) {
            prefs.edit()
                .putString(KEY_NUMERIC_PIN_HASH, PinSequenceHasher.hashNumericPin(DEFAULT_NUMERIC_PIN))
                .putInt(KEY_NUMERIC_PIN_LENGTH, DEFAULT_NUMERIC_PIN.length)
                .putBoolean(KEY_PIN_INITIALIZED, true)
                .apply()
        }
    }

    private val _state = MutableStateFlow(buildState(stage = LockStage.UNLOCKED))
    val state: StateFlow<LockScreenState> = _state.asStateFlow()

    fun getConfig(): LockScreenConfig {
        val numericHash = prefs.getString(KEY_NUMERIC_PIN_HASH, null)
        val dpadHash = prefs.getString(KEY_PIN_HASH, null)
        return LockScreenConfig(
            enabled = prefs.getBoolean(KEY_ENABLED, true),
            idleTimeoutSeconds = prefs.getInt(KEY_IDLE_TIMEOUT_SEC, DEFAULT_IDLE_TIMEOUT_SEC),
            depthEffectEnabled = prefs.getBoolean(KEY_DEPTH_ENABLED, true),
            parallaxEnabled = prefs.getBoolean(KEY_PARALLAX_ENABLED, true),
            hasPin = !numericHash.isNullOrBlank() || !dpadHash.isNullOrBlank()
        )
    }

    fun lockNow() {
        keyBuffer.clear()
        pinBuffer.setLength(0)
        _state.value = buildState(stage = LockStage.CLOCK)
    }

    fun showPinPad() {
        keyBuffer.clear()
        pinBuffer.setLength(0)
        if (hasNumericPin()) {
            _state.value = buildState(stage = LockStage.PIN_PAD)
        } else if (hasDpadPin()) {
            _state.value = buildState(stage = LockStage.PIN_PAD)
        } else {
            unlockImmediate()
        }
    }

    fun returnToClock() {
        keyBuffer.clear()
        pinBuffer.setLength(0)
        _state.value = buildState(stage = LockStage.CLOCK)
    }

    fun unlockImmediate() {
        keyBuffer.clear()
        pinBuffer.setLength(0)
        _state.value = buildState(stage = LockStage.UNLOCKED)
    }

    fun onDigit(digit: Int): Boolean {
        if (digit !in 0..9) return false
        val current = _state.value
        if (current.stage == LockStage.UNLOCKED) return false

        val expectedHash = prefs.getString(KEY_NUMERIC_PIN_HASH, null)
        val requiredLength = prefs.getInt(KEY_NUMERIC_PIN_LENGTH, DEFAULT_NUMERIC_PIN.length)
        if (expectedHash.isNullOrBlank() || requiredLength <= 0) {
            unlockImmediate()
            return true
        }

        if (current.stage == LockStage.CLOCK) {
            _state.value = buildState(stage = LockStage.PIN_PAD)
        }

        if (pinBuffer.length >= requiredLength) {
            pinBuffer.setLength(0)
        }
        pinBuffer.append(digit)

        if (pinBuffer.length < requiredLength) {
            _state.value = buildState(stage = LockStage.PIN_PAD, errorMessage = null)
            return false
        }

        val attempt = pinBuffer.toString()
        val ok = PinSequenceHasher.verifyNumericPin(attempt, expectedHash)
        pinBuffer.setLength(0)
        return if (ok) {
            _state.value = buildState(stage = LockStage.UNLOCKED)
            true
        } else {
            _state.value = buildState(stage = LockStage.PIN_PAD, errorMessage = "Wrong PIN — try again")
            false
        }
    }

    fun onBackspace() {
        if (_state.value.stage != LockStage.PIN_PAD) return
        if (pinBuffer.isNotEmpty()) {
            pinBuffer.deleteCharAt(pinBuffer.length - 1)
            _state.value = buildState(stage = LockStage.PIN_PAD, errorMessage = null)
        }
    }

    /**
     * Handles a D-pad key press for optional D-pad sequence unlock.
     */
    fun onDpadKey(key: DpadKey): Boolean {
        val current = _state.value
        if (!current.isLocked) return false

        val pinHash = prefs.getString(KEY_PIN_HASH, null)
        val pinLength = prefs.getInt(KEY_PIN_LENGTH, 0)
        if (pinHash.isNullOrBlank() || pinLength <= 0) {
            if (!hasNumericPin()) {
                unlockImmediate()
                return true
            }
            return false
        }

        keyBuffer.add(key)
        if (keyBuffer.size < pinLength) {
            _state.value = buildState(stage = current.stage, errorMessage = null)
            return false
        }

        val ok = PinSequenceHasher.verify(keyBuffer, pinHash)
        keyBuffer.clear()
        return if (ok) {
            _state.value = buildState(stage = LockStage.UNLOCKED)
            true
        } else {
            _state.value = buildState(stage = current.stage, errorMessage = "Incorrect sequence — try again")
            false
        }
    }

    fun setNumericPin(pin: String) {
        val clean = pin.trim()
        require(clean.isNotEmpty() && clean.all { it.isDigit() }) { "PIN must contain digits only" }
        prefs.edit()
            .putString(KEY_NUMERIC_PIN_HASH, PinSequenceHasher.hashNumericPin(clean))
            .putInt(KEY_NUMERIC_PIN_LENGTH, clean.length)
            .putBoolean(KEY_PIN_INITIALIZED, true)
            .apply()
        pinBuffer.setLength(0)
        _state.value = buildState(stage = _state.value.stage)
    }

    fun clearNumericPin() {
        prefs.edit()
            .remove(KEY_NUMERIC_PIN_HASH)
            .remove(KEY_NUMERIC_PIN_LENGTH)
            .putBoolean(KEY_PIN_INITIALIZED, true)
            .apply()
        pinBuffer.setLength(0)
        _state.value = buildState(stage = _state.value.stage)
    }

    fun toggleNumericPinDefault(): Boolean {
        return if (hasNumericPin()) {
            clearNumericPin()
            false
        } else {
            setNumericPin(DEFAULT_NUMERIC_PIN)
            true
        }
    }

    fun setPin(sequence: List<DpadKey>) {
        require(sequence.isNotEmpty()) { "PIN sequence cannot be empty" }
        prefs.edit()
            .putString(KEY_PIN_HASH, PinSequenceHasher.hash(sequence))
            .putInt(KEY_PIN_LENGTH, sequence.size)
            .apply()
        keyBuffer.clear()
        _state.value = buildState(stage = _state.value.stage)
    }

    fun clearPin() {
        prefs.edit()
            .remove(KEY_PIN_HASH)
            .remove(KEY_PIN_LENGTH)
            .apply()
        keyBuffer.clear()
        _state.value = buildState(stage = _state.value.stage)
    }

    fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
        _state.value = buildState(stage = _state.value.stage)
    }

    fun setIdleTimeoutSeconds(seconds: Int) {
        prefs.edit().putInt(KEY_IDLE_TIMEOUT_SEC, seconds.coerceAtLeast(15)).apply()
        _state.value = buildState(stage = _state.value.stage)
    }

    fun setDepthEffectEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DEPTH_ENABLED, enabled).apply()
        _state.value = buildState(stage = _state.value.stage)
    }

    fun setParallaxEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PARALLAX_ENABLED, enabled).apply()
        _state.value = buildState(stage = _state.value.stage)
    }

    private fun hasNumericPin(): Boolean {
        return !prefs.getString(KEY_NUMERIC_PIN_HASH, null).isNullOrBlank()
    }

    private fun hasDpadPin(): Boolean {
        return !prefs.getString(KEY_PIN_HASH, null).isNullOrBlank()
    }

    private fun buildState(stage: LockStage, errorMessage: String? = null): LockScreenState {
        val config = getConfig()
        val required = when {
            hasNumericPin() -> prefs.getInt(KEY_NUMERIC_PIN_LENGTH, DEFAULT_NUMERIC_PIN.length)
            hasDpadPin() -> prefs.getInt(KEY_PIN_LENGTH, 0)
            else -> 0
        }
        return LockScreenState(
            isLocked = stage != LockStage.UNLOCKED,
            stage = stage,
            config = config,
            enteredKeys = keyBuffer.size,
            requiredKeys = required,
            enteredPin = pinBuffer.toString(),
            errorMessage = errorMessage
        )
    }

    companion object {
        const val DEFAULT_NUMERIC_PIN = "1111"
        private const val PREFS_NAME = "projector_lock_prefs"
        private const val KEY_ENABLED = "lock_enabled"
        private const val KEY_IDLE_TIMEOUT_SEC = "idle_timeout_sec"
        private const val KEY_DEPTH_ENABLED = "depth_effect_enabled"
        private const val KEY_PARALLAX_ENABLED = "parallax_enabled"
        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_PIN_LENGTH = "pin_length"
        private const val KEY_NUMERIC_PIN_HASH = "numeric_pin_hash"
        private const val KEY_NUMERIC_PIN_LENGTH = "numeric_pin_length"
        private const val KEY_PIN_INITIALIZED = "numeric_pin_initialized"
        private const val DEFAULT_IDLE_TIMEOUT_SEC = 300
    }
}
