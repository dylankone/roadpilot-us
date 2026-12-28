package com.roadpilot.us

import com.roadpilot.us.ui.LayoutModeUtils
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutModeUtilsTest {

    @Test
    fun detectsSamsungTabS10FeLandscapeAndKeepsPhonePortraitSeparate() {
        // Samsung Galaxy Tab S10 FE landscape (~1080x675 dp)
        assertTrue(LayoutModeUtils.isTabletLandscape(widthDp = 1080, heightDp = 675))
        // Tablet portrait (~675x1080 dp)
        assertFalse(LayoutModeUtils.isTabletLandscape(widthDp = 675, heightDp = 1080))
        // Pixel 10 Pro XL portrait (~412x915 dp)
        assertFalse(LayoutModeUtils.isTabletLandscape(widthDp = 412, heightDp = 915))
        // Small phone landscape (< 700 dp width)
        assertFalse(LayoutModeUtils.isTabletLandscape(widthDp = 640, heightDp = 360))
    }
}
