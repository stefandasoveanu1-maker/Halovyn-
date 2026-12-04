package app.halovyn.visualizer

object AccessRule {
    const val ANDROID_TARGET_DP = 48
    const val WCAG_TARGET_PX = 24
    @JvmStatic fun androidTarget(dp: Int): Boolean {
        return dp >= ANDROID_TARGET_DP
    }
    @JvmStatic fun wcagTarget(cssPx: Int): Boolean {
        return cssPx >= WCAG_TARGET_PX
    }
    @JvmStatic fun dragAlternative(usesDrag: Boolean, hasTap: Boolean): Boolean {
        return !usesDrag || hasTap
    }
    @JvmStatic fun focusNotObscured(covered: Boolean, focusMoved: Boolean): Boolean {
        return !covered || focusMoved
    }
    @JvmStatic fun focusVisible(strokePx: Int, contrast: Double): Boolean {
        return strokePx >= 2 && contrast >= (3).toDouble()
    }
}
