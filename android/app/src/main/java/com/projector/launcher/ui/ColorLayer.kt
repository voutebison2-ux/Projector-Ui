package com.projector.launcher.ui

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.view.View
import com.projector.launcher.core.color.ColorManager
import com.projector.launcher.core.color.RgbTransform
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Corrects one of our own screens on the GPU, unless the whole system is already corrected. */
object ColorLayer {

    fun attach(view: View, scope: CoroutineScope, manager: ColorManager) {
        scope.launch {
            combine(manager.transform, manager.status) { transform, status ->
                if (status.systemWide) RgbTransform.IDENTITY else transform
            }.collect { apply(view, it) }
        }
    }

    private fun apply(view: View, transform: RgbTransform) {
        if (transform.distance(RgbTransform.IDENTITY) < 0.0005f) {
            if (view.layerType != View.LAYER_TYPE_NONE) view.setLayerType(View.LAYER_TYPE_NONE, null)
            return
        }
        view.setLayerType(View.LAYER_TYPE_HARDWARE, Paint().apply { colorFilter = filterOf(transform) })
    }

    fun filterOf(transform: RgbTransform) = ColorMatrixColorFilter(ColorMatrix(transform.toAndroidMatrix()))
}
