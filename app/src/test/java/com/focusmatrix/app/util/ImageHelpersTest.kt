package com.focusmatrix.app.util

import org.junit.Assert.assertEquals
import org.junit.Test

class ImageHelpersTest {

    @Test
    fun thumbnail_insertsTransformationAfterUpload() {
        val url = "https://res.cloudinary.com/demo/image/upload/v1795962268/focusmatrix/u1/notes/abc.jpg"
        assertEquals(
            "https://res.cloudinary.com/demo/image/upload/c_fill,g_auto,w_200,h_200,f_auto,q_auto/v1795962268/focusmatrix/u1/notes/abc.jpg",
            CloudinaryUrls.thumbnail(url, 200)
        )
    }

    @Test
    fun transform_leavesOtherUrlsAlone() {
        assertEquals("https://example.com/a.jpg", CloudinaryUrls.thumbnail("https://example.com/a.jpg", 100))
        assertEquals("/data/file.jpg", CloudinaryUrls.limitWidth("/data/file.jpg", 1080))
    }

    @Test
    fun sampleSize_keepsLongEdgeAtLeastTarget() {
        assertEquals(1, ImageFiles.sampleSize(1200, 900, 1600))
        assertEquals(2, ImageFiles.sampleSize(4000, 3000, 1600))  // 4000/2 = 2000 ≥ 1600, /4 = 1000 < 1600
        assertEquals(4, ImageFiles.sampleSize(3000, 8000, 1600))
    }

    @Test
    fun fitWithin_scalesLongEdgeAndKeepsAspect() {
        assertEquals(1600 to 1200, ImageFiles.fitWithin(2000, 1500, 1600))
        assertEquals(900 to 1600, ImageFiles.fitWithin(1800, 3200, 1600))
        assertEquals(800 to 600, ImageFiles.fitWithin(800, 600, 1600))
    }
}
