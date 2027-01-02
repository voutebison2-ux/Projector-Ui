package com.projector.launcher.ui

import com.projector.launcher.core.recs.Verdict

/**
 * Pure JVM color scale for recommendation match percentages and rating verdicts:
 * green for loved / high match, amber for okay / mid, red for disliked / low match.
 */
object RecsColorHelper {

    fun verdictColor(verdict: Verdict, isLight: Boolean): Int = when (verdict) {
        Verdict.LOVED -> if (isLight) 0xFF15803D.toInt() else 0xFF22C55E.toInt()
        Verdict.LIKED -> if (isLight) 0xFF16A34A.toInt() else 0xFF4ADE80.toInt()
        Verdict.OKAY -> if (isLight) 0xFFB45309.toInt() else 0xFFF59E0B.toInt()
        Verdict.DISLIKED -> if (isLight) 0xFFDC2626.toInt() else 0xFFEF4444.toInt()
        Verdict.NOT_INTERESTED -> if (isLight) 0xFFB91C1C.toInt() else 0xFFF87171.toInt()
    }

    fun percentColor(percent: Int, isLight: Boolean): Int = when {
        percent >= 80 -> if (isLight) 0xFF15803D.toInt() else 0xFF22C55E.toInt()
        percent >= 65 -> if (isLight) 0xFF4D7C0F.toInt() else 0xFF84CC16.toInt()
        percent >= 50 -> if (isLight) 0xFFB45309.toInt() else 0xFFF59E0B.toInt()
        percent >= 35 -> if (isLight) 0xFFC2410C.toInt() else 0xFFF97316.toInt()
        else -> if (isLight) 0xFFDC2626.toInt() else 0xFFEF4444.toInt()
    }
}
