package app.olauncher.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class WallpaperTest {
    @Test fun wideImageFillsPortraitAndPansToBothEdges() {
        assertEquals(Crop(2f, -150f, 0f), crop(200, 100, 100, 200, .5f))
        assertEquals(0f, crop(200, 100, 100, 200, -1f).x, .001f)
        assertEquals(-300f, crop(200, 100, 100, 200, 2f).x, .001f)
    }

    @Test fun tallImagePansVerticallyWithoutStretch() {
        assertEquals(Crop(1f, 0f, -50f), crop(100, 300, 100, 200, .5f))
    }

    @Test fun zoomKeepsTheTouchedSourcePixelAtTheFocalPoint() {
        val crop = WallpaperCrop(640, 800)
        val before = crop.at(150, 300)
        val x = (35 - before.x) / before.scale
        val y = (230 - before.y) / before.scale
        crop.magnify(150, 300, 35f, 230f, 2f)
        val preview = crop.at(150, 300)
        assertEquals(35f, x * preview.scale + preview.x, .001f)
        assertEquals(230f, y * preview.scale + preview.y, .001f)
        val result = crop.at(1200, 2400)
        assertEquals(35 * 8f, x * result.scale + result.x, .01f)
        assertEquals(230 * 8f, y * result.scale + result.y, .01f)
    }

    @Test fun dragAndZoomAreBoundedAndResetRecentresTheImage() {
        val crop = WallpaperCrop(100, 200)
        crop.magnify(100, 200, 50f, 100f, 80f)
        assertEquals(4f, crop.zoom, 0f)
        crop.drag(100, 200, 1000f, -1000f)
        assertEquals(0f, crop.at(100, 200).x, .001f)
        assertEquals(-600f, crop.at(100, 200).y, .001f)
        crop.reset()
        assertEquals(Crop(1f, 0f, 0f), crop.at(100, 200))
        crop.zoom = 0f
        assertEquals(1f, crop.zoom, 0f)
    }
}
