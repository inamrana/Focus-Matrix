package com.focusmatrix.app.util

/**
 * Builds Cloudinary delivery URLs with on-the-fly transformations, so list thumbnails download a
 * small resized image instead of the full photo. Non-Cloudinary URLs are returned unchanged.
 */
object CloudinaryUrls {

    private const val MARKER = "/image/upload/"

    /** Square, face/content-aware crop of [sizePx], auto format and quality. */
    fun thumbnail(url: String, sizePx: Int): String =
        transform(url, "c_fill,g_auto,w_$sizePx,h_$sizePx,f_auto,q_auto")

    /** Width-limited version for full-screen viewing. */
    fun limitWidth(url: String, widthPx: Int): String =
        transform(url, "c_limit,w_$widthPx,f_auto,q_auto")

    fun transform(url: String, transformation: String): String {
        val i = url.indexOf(MARKER)
        if (!url.contains("res.cloudinary.com") || i < 0) return url
        val head = url.substring(0, i + MARKER.length)
        val tail = url.substring(i + MARKER.length)
        return head + transformation + "/" + tail
    }
}
