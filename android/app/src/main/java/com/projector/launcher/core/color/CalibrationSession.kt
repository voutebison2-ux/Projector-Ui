package com.projector.launcher.core.color

enum class CalibrationStep { INTRO, ROOM, WHITE, BLACK, PEAK, COLOR, REVIEW }

enum class CalibrationAction { UP, DOWN, LEFT, RIGHT, OK, BACK }

enum class RoomPattern { MENU, BLACK, WHITE }

data class CalibrationState(
    val step: CalibrationStep = CalibrationStep.INTRO,
    val profile: ColorProfile = ColorProfile(),
    val roomPattern: RoomPattern = RoomPattern.MENU,
    val preset: RoomPreset = RoomPreset.DIM,
    val measuredRoom: Float? = null,
    val photoError: Boolean = false,
    val colorRound: Int = 0,
    val satLow: Float = 0.9f,
    val satHigh: Float = 1.4f,
    val pickedRight: Boolean = false,
    val showBefore: Boolean = false,
    val finished: Boolean = false,
    val cancelled: Boolean = false
) {
    private val swapped get() = colorRound % 2 == 1
    private val third get() = (satHigh - satLow) / 3f

    // Sides alternate every round so that picking the same side does not bias the result.
    val leftSaturation get() = if (swapped) satHigh - third else satLow + third
    val rightSaturation get() = if (swapped) satLow + third else satHigh - third
}

/** Calibration wizard logic. The remote and the phone feed the same actions. */
class CalibrationSession(
    private val roomOnly: Boolean = false,
    existing: ColorProfile = ColorProfile(),
    private val onChange: (CalibrationState) -> Unit = {}
) {
    private val previous = existing

    var state = CalibrationState(
        step = if (roomOnly) CalibrationStep.ROOM else CalibrationStep.INTRO,
        profile = if (roomOnly) existing else ColorProfile()
    )
        private set(value) {
            field = value
            onChange(value)
        }

    fun showRoomPattern(pattern: RoomPattern) {
        if (state.step == CalibrationStep.ROOM) {
            state = state.copy(roomPattern = pattern, photoError = false)
        }
    }

    fun submitPhotos(black: Float, white: Float) {
        if (state.step != CalibrationStep.ROOM) return
        val room = ColorMath.roomFromPhotos(black, white)
        state = state.copy(roomPattern = RoomPattern.MENU, measuredRoom = room, photoError = room == null)
    }

    fun act(action: CalibrationAction) {
        val s = state
        if (s.finished || s.cancelled) return
        if (action == CalibrationAction.BACK) {
            goBack()
            return
        }
        when (s.step) {
            CalibrationStep.INTRO -> if (action == CalibrationAction.OK) goTo(CalibrationStep.ROOM)
            CalibrationStep.ROOM -> actRoom(action)
            CalibrationStep.WHITE -> when (action) {
                CalibrationAction.LEFT -> edit { it.copy(warmth = it.warmth - STEP) }
                CalibrationAction.RIGHT -> edit { it.copy(warmth = it.warmth + STEP) }
                CalibrationAction.UP -> edit { it.copy(tint = it.tint + STEP) }
                CalibrationAction.DOWN -> edit { it.copy(tint = it.tint - STEP) }
                else -> goTo(CalibrationStep.BLACK)
            }
            CalibrationStep.BLACK -> when (action) {
                CalibrationAction.RIGHT, CalibrationAction.UP -> edit { it.copy(blackLift = it.blackLift + FINE_STEP) }
                CalibrationAction.LEFT, CalibrationAction.DOWN -> edit { it.copy(blackLift = it.blackLift - FINE_STEP) }
                else -> goTo(CalibrationStep.PEAK)
            }
            CalibrationStep.PEAK -> when (action) {
                CalibrationAction.RIGHT, CalibrationAction.UP -> edit { it.copy(whiteLevel = it.whiteLevel + STEP) }
                CalibrationAction.LEFT, CalibrationAction.DOWN -> edit { it.copy(whiteLevel = it.whiteLevel - STEP) }
                else -> goTo(CalibrationStep.COLOR)
            }
            CalibrationStep.COLOR -> when (action) {
                CalibrationAction.LEFT -> state = s.copy(pickedRight = false)
                CalibrationAction.RIGHT -> state = s.copy(pickedRight = true)
                CalibrationAction.OK -> choosePreferred()
                else -> Unit
            }
            CalibrationStep.REVIEW -> when (action) {
                CalibrationAction.OK -> state = s.copy(finished = true, showBefore = false)
                else -> state = s.copy(showBefore = !s.showBefore)
            }
        }
    }

    private fun actRoom(action: CalibrationAction) {
        val s = state
        val presets = RoomPreset.entries
        when (action) {
            CalibrationAction.LEFT, CalibrationAction.RIGHT -> {
                val delta = if (action == CalibrationAction.LEFT) -1 else 1
                val index = (presets.indexOf(s.preset) + delta).coerceIn(0, presets.lastIndex)
                // Choosing by hand replaces a photo measurement.
                state = s.copy(
                    preset = presets[index],
                    measuredRoom = null,
                    photoError = false,
                    roomPattern = RoomPattern.MENU
                )
            }
            CalibrationAction.OK -> {
                if (s.roomPattern != RoomPattern.MENU) {
                    state = s.copy(roomPattern = RoomPattern.MENU)
                    return
                }
                val room = s.measuredRoom ?: s.preset.ratio
                if (roomOnly) {
                    // The calibrated look stays tied to its own room; only the current room changes.
                    state = s.copy(measuredRoom = room, finished = true)
                } else {
                    edit { it.copy(roomLight = room) }
                    goTo(CalibrationStep.WHITE)
                }
            }
            else -> Unit
        }
    }

    private fun choosePreferred() {
        val s = state
        val chosen = if (s.pickedRight) s.rightSaturation else s.leftSaturation
        val other = if (s.pickedRight) s.leftSaturation else s.rightSaturation
        val low = if (chosen > other) other else s.satLow
        val high = if (chosen > other) s.satHigh else other
        val next = s.copy(satLow = low, satHigh = high, colorRound = s.colorRound + 1, pickedRight = false)
        state = if (next.colorRound < COLOR_ROUNDS) {
            next
        } else {
            next.copy(
                step = CalibrationStep.REVIEW,
                profile = s.profile.copy(saturation = (low + high) / 2f).sanitized()
            )
        }
    }

    private fun goBack() {
        val s = state
        if (s.step == CalibrationStep.ROOM && s.roomPattern != RoomPattern.MENU) {
            state = s.copy(roomPattern = RoomPattern.MENU)
            return
        }
        if (roomOnly || s.step == CalibrationStep.INTRO) {
            state = s.copy(cancelled = true, profile = previous)
            return
        }
        goTo(CalibrationStep.entries[s.step.ordinal - 1])
    }

    private fun goTo(step: CalibrationStep) {
        val fresh = CalibrationState()
        // The A/B test always starts from neutral color, including when stepping back into it.
        state = if (step == CalibrationStep.COLOR) {
            state.copy(
                step = step,
                profile = state.profile.copy(saturation = 1f),
                colorRound = 0,
                satLow = fresh.satLow,
                satHigh = fresh.satHigh,
                pickedRight = false,
                showBefore = false
            )
        } else {
            state.copy(step = step, roomPattern = RoomPattern.MENU, showBefore = false)
        }
    }

    private fun edit(change: (ColorProfile) -> ColorProfile) {
        state = state.copy(profile = change(state.profile).sanitized())
    }

    companion object {
        const val COLOR_ROUNDS = 4
        private const val STEP = 0.01f
        private const val FINE_STEP = 0.004f
    }
}
