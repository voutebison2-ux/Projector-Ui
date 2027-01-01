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

data class LockScreenConfig(
    val enabled: Boolean = true,
    val idleTimeoutSeconds: Int = 300,
    val depthEffectEnabled: Boolean = true,
    val parallaxEnabled: Boolean = true,
    val hasPin: Boolean = false
)

data class LockScreenState(
    val isLocked: Boolean = false,
    val stage: LockStage = LockStage.UNLOCKED,
    val config: LockScreenConfig = LockScreenConfig(),
    val enteredKeys: Int = 0,
    val requiredKeys: Int = 0,
    val enteredPin: String = "",
    val errorMessage: String? = null
)
