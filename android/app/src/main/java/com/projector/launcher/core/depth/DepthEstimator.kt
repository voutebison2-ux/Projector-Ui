package com.projector.launcher.core.depth

import android.graphics.Bitmap

/**
 * Pluggable interface for monocular depth estimation.
 * Implementations can swap between the lightweight heuristic estimator and
 * a future TFLite/ONNX model (e.g., Depth Anything v2) without touching the UI.
 */
interface DepthEstimator {
    val name: String
    suspend fun estimate(source: Bitmap): DepthMap
}
