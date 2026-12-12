package ovh.verbois.retrohub.ui

import org.junit.Test
import ovh.verbois.retrohub.ui.console.home.HomeLayout
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HomeLayoutTest {
    private val sizes = listOf(480f to 180f, 640f to 240f, 960f to 340f, 1280f to 720f, 1600f to 300f)

    @Test fun theFourCoversStayLeftOfThePanelAndInsideTheScreen() {
        for ((width, height) in sizes) {
            val fitted = HomeLayout.fit(width, height)
            val last = fitted.center(HomeLayout.SHOWN - 1) + fitted.smallSize / 2
            assertTrue(fitted.center(0) - fitted.coverSize / 2 >= 0f)
            assertTrue(last <= fitted.panelStart, "$width x $height: $last > ${fitted.panelStart}")
            assertTrue(fitted.panelStart + fitted.panelWidth <= width)
        }
    }

    @Test fun theCoverRowAndThePanelStayUnderTheCategoryBand() {
        for ((width, height) in sizes) {
            val fitted = HomeLayout.fit(width, height)
            val bandBottom = fitted.categoryCenter + fitted.categoryHeight / 2
            assertTrue(fitted.rowCenter - fitted.coverSize / 2 > bandBottom - 0.001f)
            assertTrue(fitted.panelTop > bandBottom)
            assertTrue(fitted.panelBottom <= height)
            assertTrue(fitted.rowCenter + fitted.coverSize / 2 <= height)
        }
    }

    @Test fun coversOrderLeftToRightAndTheSelectedOneIsTheBiggest() {
        val fitted = HomeLayout.fit(960f, 340f)
        assertTrue(fitted.coverSize > fitted.smallSize)
        for (relative in -1..3) assertTrue(fitted.center(relative) < fitted.center(relative + 1))
        assertTrue(fitted.center(1) - fitted.smallSize / 2 >= fitted.center(0) + fitted.coverSize / 2)
    }

    @Test fun onlyTheSelectedAndTheNextThreeAreShown() {
        val fitted = HomeLayout.fit(960f, 340f)
        assertTrue(!fitted.shown(-1))
        assertEquals(listOf(0, 1, 2, 3), (-2..5).filter(fitted::shown))
    }

    @Test fun aDistantSelectionDoesNotIncreaseTheRenderedWindow() {
        val fitted = HomeLayout.fit(960f, 340f)
        val indices = fitted.visibleIndices(5000, 10000)
        assertTrue(5000 in indices)
        assertTrue(indices.count() <= HomeLayout.SHOWN + 2)
    }

    @Test fun libraryEdgesNeverCreateInvalidIndices() {
        val fitted = HomeLayout.fit(960f, 340f)
        assertTrue(fitted.visibleIndices(0, 0).isEmpty())
        assertEquals(0..0, fitted.visibleIndices(0, 1))
        assertEquals(0, fitted.visibleIndices(0, 10000).first)
        assertEquals(9999, fitted.visibleIndices(9999, 10000).last)
    }

    @Test fun tabletsGrowTheCoversWithoutMakingThemUnbounded() {
        val phone = HomeLayout.fit(960f, 340f)
        val tablet = HomeLayout.fit(1280f, 720f)
        val large = HomeLayout.fit(1920f, 1080f)
        assertTrue(tablet.coverSize >= phone.coverSize)
        assertTrue(tablet.categoryIconSize > phone.categoryIconSize)
        assertEquals(tablet.coverSize, large.coverSize)
    }

    @Test fun theChipRowKeepsAChipAndASliceOfTheNextOneOnTheLeft() {
        for ((width, height) in sizes) {
            val fitted = HomeLayout.fit(width, height)
            val half = fitted.categoryBoxSize / 2
            // Two places before the selection, a part of the chip is still on screen.
            assertTrue(fitted.categoryCenterX(0, 2f) + half > 0f, "$width x $height")
            // One place before it, the whole chip is.
            assertTrue(fitted.categoryCenterX(1, 2f) - half >= 0f, "$width x $height")
        }
    }

    @Test fun theCameraCutoutPushesTheMarginsNotTheScreenEdges() {
        val flat = HomeLayout.fit(960f, 340f)
        val notched = HomeLayout.fit(960f, 340f, startInset = flat.inset + 40f, endInset = flat.endInset + 40f)
        assertEquals(flat.inset + 40f, notched.rowStart)
        assertEquals(960f - notched.endInset, notched.panelStart + notched.panelWidth)
        assertTrue(notched.panelStart + notched.panelWidth <= 960f - 40f)
    }
}
