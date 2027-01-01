package com.projector.launcher.core.lock

enum class DpadKey {
    UP,
    DOWN,
    LEFT,
    RIGHT
}

enum class LockStage {
    UNLOCKED,
    CLOCK,
    PIN_PAD
}

enum class UnlockMode(val label: String) {
    PIN("PIN Code"),
    DOTS("Pattern Dots"),
    NONE("None")
}

data class LockScreenConfig(
    val enabled: Boolean = true,
    val idleTimeoutSeconds: Int = 300,
    val depthEffectEnabled: Boolean = true,
    val parallaxEnabled: Boolean = true,
    val hasPin: Boolean = false,
    val hasPattern: Boolean = true,
    val unlockMode: UnlockMode = UnlockMode.PIN
)

data class LockScreenState(
    val isLocked: Boolean = false,
    val stage: LockStage = LockStage.UNLOCKED,
    val config: LockScreenConfig = LockScreenConfig(),
    val unlockMode: UnlockMode = UnlockMode.PIN,
    val activeChallengeMode: UnlockMode = UnlockMode.PIN,
    val enteredKeys: Int = 0,
    val requiredKeys: Int = 0,
    val enteredPin: String = "",
    val errorMessage: String? = null,
    val failedAttempts: Int = 0,
    val lockoutUntilMs: Long = 0L,
    val lockoutRemainingSeconds: Int = 0
) {
    val isLockedOut: Boolean get() = lockoutRemainingSeconds > 0
}
