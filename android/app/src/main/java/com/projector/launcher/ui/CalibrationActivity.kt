package com.projector.launcher.ui

import android.app.Activity
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import com.projector.launcher.core.WallpaperRepository
import com.projector.launcher.core.color.CalibrationAction
import com.projector.launcher.core.color.CalibrationSession
import com.projector.launcher.core.color.CalibrationState
import com.projector.launcher.core.color.CalibrationStep
import com.projector.launcher.core.color.ColorManager
import com.projector.launcher.core.color.ColorMath
import com.projector.launcher.core.color.PhoneLinkServer
import com.projector.launcher.core.color.RgbTransform
import com.projector.launcher.core.color.RoomPattern
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Full-screen calibration wizard, driven by the remote, a phone on the same Wi-Fi, or both. */
class CalibrationActivity : Activity() {

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var color: ColorManager
    private lateinit var view: CalibrationView
    private lateinit var session: CalibrationSession
    private lateinit var phone: PhoneLinkServer
    private var roomOnly = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        roomOnly = intent.getBooleanExtra(EXTRA_ROOM_ONLY, false)
        color = ColorManager.get(this)
        view = CalibrationView(this).also { it.roomOnly = roomOnly }
        setContentView(view)
        ColorLayer.attach(view, uiScope, color)

        session = CalibrationSession(roomOnly, color.profile, ::render)
        phone = PhoneLinkServer(this, session::act, session::showRoomPattern, session::submitPhotos)
        render(session.state)
        uiScope.launch {
            withContext(Dispatchers.IO) { phone.start() }
            view.setPhoneUrl(phone.url)
        }
        uiScope.launch {
            view.photo = withContext(Dispatchers.IO) {
                val wallpapers = WallpaperRepository(applicationContext)
                wallpapers.loadBitmap(wallpapers.getActiveOption(), maxWidth = 1280, maxHeight = 720)
            }
        }
    }

    private fun render(state: CalibrationState) {
        view.state = state
        phone.publish(state)
        when {
            state.finished -> {
                if (roomOnly) state.measuredRoom?.let(color::addReading) else color.saveCalibration(state.profile)
                finish()
            }
            state.cancelled -> finish()
            else -> color.preview(previewFor(state))
        }
    }

    private fun previewFor(state: CalibrationState): RgbTransform {
        // Photos compare the raw black and white of the projector.
        val raw = state.showBefore || state.step == CalibrationStep.INTRO || state.step == CalibrationStep.ROOM
        return if (raw) RgbTransform.IDENTITY else ColorMath.transform(state.profile, state.profile.roomLight)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val action = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> CalibrationAction.UP
            KeyEvent.KEYCODE_DPAD_DOWN -> CalibrationAction.DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> CalibrationAction.LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> CalibrationAction.RIGHT
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> CalibrationAction.OK
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> CalibrationAction.BACK
            else -> return super.dispatchKeyEvent(event)
        }
        // Holding an arrow keeps adjusting; holding OK or Back must not skip steps.
        val repeatable = action != CalibrationAction.OK && action != CalibrationAction.BACK
        if (event.action == KeyEvent.ACTION_DOWN && (event.repeatCount == 0 || repeatable)) session.act(action)
        return true
    }

    override fun onStop() {
        super.onStop()
        // Leaving midway (Home button) discards the run, so test colors never stay on.
        if (!isFinishing) finish()
    }

    override fun onDestroy() {
        phone.stop()
        color.endPreview()
        uiScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_ROOM_ONLY = "room_only"
    }
}
