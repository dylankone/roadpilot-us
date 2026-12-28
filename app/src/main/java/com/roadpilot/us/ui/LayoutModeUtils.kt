package com.roadpilot.us.ui

object LayoutModeUtils {
    fun isTabletLandscape(widthDp: Int, heightDp: Int): Boolean {
        return widthDp >= 700 && widthDp > heightDp
    }
}
