package com.example

import com.example.ui.AppDestination
import com.example.ui.ChannelFilterState
import com.example.ui.MAX_NAV_BACK_STACK
import com.example.ui.NavigationState
import com.example.ui.popDestination
import com.example.ui.pushDestination
import com.example.ui.replaceCurrentDestination
import com.example.ui.screens.MAX_VIDEO_ZOOM
import com.example.ui.screens.MIN_VIDEO_ZOOM
import com.example.ui.screens.VideoZoomState
import com.example.ui.screens.applyZoomChange
import com.example.ui.screens.formatZoomLabel
import com.example.ui.screens.nudgeZoomPan
import com.example.ui.screens.setAbsoluteZoom
import com.example.ui.screens.toggleDoubleTapZoom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationAndZoomTest {

    @Test
    fun backStack_returnsToPreviousScreenAndRestoresFiltersAndSearch() {
        var nav = NavigationState()
        assertFalse(nav.canGoBack)

        // HOME -> COUNTRIES
        nav = pushDestination(nav, AppDestination.COUNTRIES, ChannelFilterState(), "")
        // COUNTRIES -> LIVE_TV (India)
        val indiaFilters = ChannelFilterState(country = "India")
        nav = pushDestination(nav, AppDestination.LIVE_TV, ChannelFilterState(), "")
        // LIVE_TV (India, query "star") -> SETTINGS
        nav = pushDestination(nav, AppDestination.SETTINGS, indiaFilters, "star")
        // SETTINGS -> ADDONS
        nav = pushDestination(nav, AppDestination.ADDONS, indiaFilters, "star")

        assertEquals(AppDestination.ADDONS, nav.currentDestination)
        assertTrue(nav.canGoBack)

        val (afterSettings, entrySettings) = popDestination(nav)
        assertEquals(AppDestination.SETTINGS, afterSettings.currentDestination)
        assertEquals(AppDestination.SETTINGS, entrySettings?.destination)

        val (afterLiveTv, entryLiveTv) = popDestination(afterSettings)
        assertEquals(AppDestination.LIVE_TV, afterLiveTv.currentDestination)
        assertEquals("India", entryLiveTv?.filters?.country)
        assertEquals("star", entryLiveTv?.searchQuery)

        val (afterCountries, _) = popDestination(afterLiveTv)
        assertEquals(AppDestination.COUNTRIES, afterCountries.currentDestination)

        val (afterHome, _) = popDestination(afterCountries)
        assertEquals(AppDestination.HOME, afterHome.currentDestination)
        assertFalse(afterHome.canGoBack)

        val (afterRoot, rootEntry) = popDestination(afterHome)
        assertEquals(AppDestination.HOME, afterRoot.currentDestination)
        assertNull(rootEntry)
    }

    @Test
    fun backStack_skipsConsecutiveDuplicatesAndCapsHistory() {
        var nav = NavigationState()
        nav = pushDestination(nav, AppDestination.HOME, ChannelFilterState(), "")
        assertFalse(nav.canGoBack)

        val destinations = AppDestination.entries
        repeat(40) { i ->
            nav = pushDestination(nav, destinations[i % destinations.size], ChannelFilterState(), "")
        }
        assertEquals(MAX_NAV_BACK_STACK, nav.backStack.size)
    }

    @Test
    fun replaceCurrentDestination_popsMatchingPreviousScreen() {
        var nav = NavigationState()
        nav = pushDestination(nav, AppDestination.BOUQUETS, ChannelFilterState(), "")
        nav = pushDestination(nav, AppDestination.LIVE_TV, ChannelFilterState(bouquetKey = "b1", bouquetLabel = "Telugu"), "")

        val replaced = replaceCurrentDestination(nav, AppDestination.BOUQUETS)
        assertEquals(AppDestination.BOUQUETS, replaced.currentDestination)
        // Back stack should now contain only HOME, not another duplicate BOUQUETS
        assertEquals(1, replaced.backStack.size)
        assertEquals(AppDestination.HOME, replaced.backStack.first().destination)
    }

    @Test
    fun videoZoom_clampsScaleAndOffsetsProperly() {
        val overZoomed = applyZoomChange(
            current = VideoZoomState(),
            zoomFactor = 10f,
            panX = 5000f,
            panY = -5000f,
            containerWidth = 1000f,
            containerHeight = 500f
        )
        assertEquals(MAX_VIDEO_ZOOM, overZoomed.scale, 0.001f)
        // At 4x zoom, maxOffset = (4 - 1) * size / 2
        assertEquals(1500f, overZoomed.offsetX, 0.001f)
        assertEquals(-750f, overZoomed.offsetY, 0.001f)

        val reset = applyZoomChange(
            current = overZoomed,
            zoomFactor = 0.01f,
            panX = 300f,
            panY = 300f,
            containerWidth = 1000f,
            containerHeight = 500f
        )
        assertEquals(MIN_VIDEO_ZOOM, reset.scale, 0.001f)
        assertEquals(0f, reset.offsetX, 0.001f)
        assertEquals(0f, reset.offsetY, 0.001f)
    }

    @Test
    fun doubleTapZoom_anchorsOnTapAndResetsOnSecondTap() {
        val zoomed = toggleDoubleTapZoom(
            current = VideoZoomState(),
            tapX = 900f,
            tapY = 250f,
            containerWidth = 1000f,
            containerHeight = 500f,
            targetZoom = 2f
        )
        assertEquals(2f, zoomed.scale, 0.001f)
        assertTrue(zoomed.isZoomed)
        // Tapping right of center shifts video left (negative offset) to keep tapped point under finger
        assertEquals(-400f, zoomed.offsetX, 0.01f)
        assertEquals(0f, zoomed.offsetY, 0.01f)

        val reset = toggleDoubleTapZoom(
            current = zoomed,
            tapX = 100f,
            tapY = 100f,
            containerWidth = 1000f,
            containerHeight = 500f
        )
        assertEquals(VideoZoomState(), reset)
    }

    @Test
    fun nudgeZoomPan_andFormatLabels_workAsExpected() {
        assertEquals(VideoZoomState(), nudgeZoomPan(VideoZoomState(), 0.2f, 0.2f, 1000f, 500f))

        val zoomed = setAbsoluteZoom(VideoZoomState(), 1.5f, 1000f, 500f)
        val panned = nudgeZoomPan(zoomed, 0.5f, -0.5f, 1000f, 500f)
        // At 1.5x zoom, max X offset = (0.5 * 1000)/2 = 250, max Y offset = (0.5 * 500)/2 = 125
        assertEquals(250f, panned.offsetX, 0.001f)
        assertEquals(-125f, panned.offsetY, 0.001f)

        assertEquals("1.0×", formatZoomLabel(1f))
        assertEquals("1.25×", formatZoomLabel(1.25f))
        assertEquals("1.5×", formatZoomLabel(1.5f))
        assertEquals("2.0×", formatZoomLabel(2f))
    }
}
