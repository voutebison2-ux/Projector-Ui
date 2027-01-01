package com.projector.launcher.core.lock

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class LockScreenController(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val keyBuffer = mutableListOf<DpadKey>()
    private val pinBuffer = StringBuilder()
    private var activeChallengeMode: UnlockMode = UnlockMode.PIN

    init {
        // Seed default numeric PIN "1111" once on first run so the flow is immediately testable.
        if (!prefs.getBoolean(KEY_PIN_INITIALIZED, false)) {
            prefs.edit()
                .putString(KEY_NUMERIC_PIN_HASH, PinSequenceHasher.hashNumericPin(DEFAULT_NUMERIC_PIN))
                .putInt(KEY_NUMERIC_PIN_LENGTH, DEFAULT_NUMERIC_PIN.length)
                .putBoolean(KEY_PIN_INITIALIZED, true)
                .apply()
        }
        // Seed default 3x3 pattern (0->1->2->5, shown as 1->2->3->6) once on first run.
        if (!prefs.getBoolean(KEY_PATTERN_INITIALIZED, false)) {
            prefs.edit()
                .putString(KEY_PATTERN_HASH, PinSequenceHasher.hashPattern(DEFAULT_PATTERN))
                .putInt(KEY_PATTERN_LENGTH, DEFAULT_PATTERN.size)
                .putBoolean(KEY_PATTERN_INITIALIZED, true)
                .apply()
        }
        activeChallengeMode = resolveDefaultChallengeMode()
    }

    private val _state = MutableStateFlow(buildState(stage = LockStage.UNLOCKED))
    val state: StateFlow<LockScreenState> = _state.asStateFlow()

    fun getUnlockMode(): UnlockMode {
        val raw = prefs.getString(KEY_UNLOCK_MODE, null)
        return when (raw) {
            UnlockMode.DOTS.name -> UnlockMode.DOTS
            UnlockMode.NONE.name -> UnlockMode.NONE
            UnlockMode.PIN.name -> UnlockMode.PIN
            else -> if (hasNumericPin()) UnlockMode.PIN else UnlockMode.NONE
        }
    }

    fun getConfig(): LockScreenConfig {
        val mode = getUnlockMode()
        return LockScreenConfig(
            enabled = prefs.getBoolean(KEY_ENABLED, true),
            idleTimeoutSeconds = prefs.getInt(KEY_IDLE_TIMEOUT_SEC, DEFAULT_IDLE_TIMEOUT_SEC),
            depthEffectEnabled = prefs.getBoolean(KEY_DEPTH_ENABLED, true),
            parallaxEnabled = prefs.getBoolean(KEY_PARALLAX_ENABLED, true),
            hasPin = hasNumericPin() || hasDpadPin(),
            hasPattern = hasPattern(),
            unlockMode = mode
        )
    }

    fun lockNow() {
        keyBuffer.clear()
        pinBuffer.setLength(0)
        activeChallengeMode = resolveDefaultChallengeMode()
        _state.value = buildState(stage = LockStage.CLOCK)
    }

    fun showPinPad() {
        keyBuffer.clear()
        pinBuffer.setLength(0)
        when (val mode = getUnlockMode()) {
            UnlockMode.NONE -> unlockImmediate()
            UnlockMode.DOTS -> {
                if (hasPattern()) {
                    activeChallengeMode = UnlockMode.DOTS
                    _state.value = buildState(stage = LockStage.PIN_PAD)
                } else if (hasNumericPin()) {
                    activeChallengeMode = UnlockMode.PIN
                    _state.value = buildState(stage = LockStage.PIN_PAD)
                } else {
                    unlockImmediate()
                }
            }
            UnlockMode.PIN -> {
                if (hasNumericPin() || hasDpadPin()) {
                    activeChallengeMode = UnlockMode.PIN
                    _state.value = buildState(stage = LockStage.PIN_PAD)
                } else if (hasPattern()) {
                    activeChallengeMode = UnlockMode.DOTS
                    _state.value = buildState(stage = LockStage.PIN_PAD)
                } else {
                    unlockImmediate()
                }
            }
        }
    }

    fun switchChallengeToPinFallback() {
        pinBuffer.setLength(0)
        activeChallengeMode = UnlockMode.PIN
        _state.value = buildState(stage = LockStage.PIN_PAD, errorMessage = null)
    }

    fun switchChallengeToDots() {
        pinBuffer.setLength(0)
        activeChallengeMode = UnlockMode.DOTS
        _state.value = buildState(stage = LockStage.PIN_PAD, errorMessage = null)
    }

    fun returnToClock() {
        keyBuffer.clear()
        pinBuffer.setLength(0)
        activeChallengeMode = resolveDefaultChallengeMode()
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

        if (current.stage == LockStage.CLOCK || activeChallengeMode != UnlockMode.PIN) {
            activeChallengeMode = UnlockMode.PIN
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

    fun onPatternSubmitted(dots: List<Int>): Boolean {
        if (_state.value.stage == LockStage.UNLOCKED) return false
        val expectedHash = prefs.getString(KEY_PATTERN_HASH, null)
        if (expectedHash.isNullOrBlank()) {
            unlockImmediate()
            return true
        }
        if (dots.size < MIN_PATTERN_DOTS) {
            _state.value = buildState(stage = LockStage.PIN_PAD, errorMessage = "Connect at least 4 dots")
            return false
        }
        val ok = PinSequenceHasher.verifyPattern(dots, expectedHash)
        return if (ok) {
            _state.value = buildState(stage = LockStage.UNLOCKED)
            true
        } else {
            _state.value = buildState(stage = LockStage.PIN_PAD, errorMessage = "Wrong pattern — try again")
            false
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
            if (!hasNumericPin() && !hasPattern()) {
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

    fun setUnlockMode(mode: UnlockMode) {
        prefs.edit().putString(KEY_UNLOCK_MODE, mode.name).apply()
        if (mode == UnlockMode.PIN && !hasNumericPin()) {
            setNumericPin(DEFAULT_NUMERIC_PIN)
        } else if (mode == UnlockMode.DOTS && !hasPattern()) {
            setPattern(DEFAULT_PATTERN)
        }
        activeChallengeMode = resolveDefaultChallengeMode()
        _state.value = buildState(stage = _state.value.stage)
    }

    fun cycleUnlockMode(): UnlockMode {
        val modes = UnlockMode.entries
        val next = modes[(modes.indexOf(getUnlockMode()) + 1) % modes.size]
        setUnlockMode(next)
        return next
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

    fun setPattern(dots: List<Int>) {
        require(dots.size >= MIN_PATTERN_DOTS && dots.all { it in 0..8 }) { "Pattern must contain at least 4 dots (0..8)" }
        prefs.edit()
            .putString(KEY_PATTERN_HASH, PinSequenceHasher.hashPattern(dots))
            .putInt(KEY_PATTERN_LENGTH, dots.size)
            .putBoolean(KEY_PATTERN_INITIALIZED, true)
            .apply()
        _state.value = buildState(stage = _state.value.stage)
    }

    fun clearNumericPin() {
        prefs.edit()
            .remove(KEY_NUMERIC_PIN_HASH)
            .remove(KEY_NUMERIC_PIN_LENGTH)
            .putString(KEY_UNLOCK_MODE, UnlockMode.NONE.name)
            .putBoolean(KEY_PIN_INITIALIZED, true)
            .apply()
        pinBuffer.setLength(0)
        _state.value = buildState(stage = _state.value.stage)
    }

    fun toggleNumericPinDefault(): Boolean {
        return if (getUnlockMode() != UnlockMode.NONE) {
            setUnlockMode(UnlockMode.NONE)
            false
        } else {
            setNumericPin(DEFAULT_NUMERIC_PIN)
            setUnlockMode(UnlockMode.PIN)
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

    private fun resolveDefaultChallengeMode(): UnlockMode {
        return when (val mode = getUnlockMode()) {
            UnlockMode.DOTS -> if (hasPattern()) UnlockMode.DOTS else UnlockMode.PIN
            UnlockMode.PIN -> if (hasNumericPin() || hasDpadPin()) UnlockMode.PIN else UnlockMode.DOTS
            UnlockMode.NONE -> UnlockMode.NONE
        }
    }

    private fun hasNumericPin(): Boolean {
        return !prefs.getString(KEY_NUMERIC_PIN_HASH, null).isNullOrBlank()
    }

    private fun hasPattern(): Boolean {
        return !prefs.getString(KEY_PATTERN_HASH, null).isNullOrBlank()
    }

    private fun hasDpadPin(): Boolean {
        return !prefs.getString(KEY_PIN_HASH, null).isNullOrBlank()
    }

    private fun buildState(stage: LockStage, errorMessage: String? = null): LockScreenState {
        val config = getConfig()
        val required = when (activeChallengeMode) {
            UnlockMode.PIN -> if (hasNumericPin()) {
                prefs.getInt(KEY_NUMERIC_PIN_LENGTH, DEFAULT_NUMERIC_PIN.length)
            } else {
                prefs.getInt(KEY_PIN_LENGTH, 0)
            }
            UnlockMode.DOTS -> prefs.getInt(KEY_PATTERN_LENGTH, DEFAULT_PATTERN.size)
            UnlockMode.NONE -> 0
        }
        return LockScreenState(
            isLocked = stage != LockStage.UNLOCKED,
            stage = stage,
            config = config,
            unlockMode = config.unlockMode,
            activeChallengeMode = activeChallengeMode,
            enteredKeys = keyBuffer.size,
            requiredKeys = required,
            enteredPin = pinBuffer.toString(),
            errorMessage = errorMessage
        )
    }

    companion object {
        const val DEFAULT_NUMERIC_PIN = "1111"
        val DEFAULT_PATTERN: List<Int> = listOf(0, 1, 2, 5) // 1 -> 2 -> 3 -> 6
        const val MIN_PATTERN_DOTS = 4

        private const val PREFS_NAME = "projector_lock_prefs"
        private const val KEY_ENABLED = "lock_enabled"
        private const val KEY_IDLE_TIMEOUT_SEC = "idle_timeout_sec"
        private const val KEY_DEPTH_ENABLED = "depth_effect_enabled"
        private const val KEY_PARALLAX_ENABLED = "parallax_enabled"
        private const val KEY_UNLOCK_MODE = "unlock_mode"
        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_PIN_LENGTH = "pin_length"
        private const val KEY_NUMERIC_PIN_HASH = "numeric_pin_hash"
        private const val KEY_NUMERIC_PIN_LENGTH = "numeric_pin_length"
        private const val KEY_PIN_INITIALIZED = "numeric_pin_initialized"
        private const val KEY_PATTERN_HASH = "pattern_hash"
        private const val KEY_PATTERN_LENGTH = "pattern_length"
        private const val KEY_PATTERN_INITIALIZED = "pattern_initialized"
        private const val DEFAULT_IDLE_TIMEOUT_SEC = 300
    }
}
