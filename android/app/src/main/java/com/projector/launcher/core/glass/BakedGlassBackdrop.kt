package com.projector.launcher.core.glass

import android.graphics.Bitmap

data class BakedGlassBackdrop(
    val backgroundId: String,
    val styleKey: String,
    val bitmap: Bitmap,
    val sourceWidth: Int,
    val sourceHeight: Int
)
