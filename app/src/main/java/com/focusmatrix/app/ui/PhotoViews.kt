package com.focusmatrix.app.ui

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.bitmap.CenterCrop
import com.bumptech.glide.load.resource.bitmap.RoundedCorners
import com.focusmatrix.app.R
import com.focusmatrix.app.data.local.entity.NotePhotoEntity
import com.focusmatrix.app.data.local.entity.UploadStatus
import com.focusmatrix.app.data.local.entity.UserProfileEntity
import com.focusmatrix.app.util.CloudinaryUrls
import java.io.File
import kotlin.math.roundToInt

/** Glide helpers: the phone's own file first (works offline), the Cloudinary URL (GET) otherwise. */
object PhotoViews {

    /** What Glide should load for an image that may exist locally, remotely, or both. */
    fun source(localPath: String?, remoteUrl: String?, transform: (String) -> String = { it }): Any? =
        localPath?.let(::File)?.takeIf { it.exists() } ?: remoteUrl?.let(transform)

    /** Shows the avatar photo over the initials circle, or just the initials when there is none. */
    fun bindAvatar(image: ImageView, initials: TextView, profile: UserProfileEntity) {
        initials.text = profile.initials
        val sizePx = image.layoutParams.width.takeIf { it > 0 } ?: dp(image.context, 84)
        val src = source(profile.avatarLocalPath, profile.avatarUrl) { CloudinaryUrls.thumbnail(it, sizePx * 2) }
        if (src == null) {
            Glide.with(image).clear(image)
            image.setTag(R.id.ivHomeAvatar, null)
            image.visibility = View.GONE
            return
        }
        if (image.getTag(R.id.ivHomeAvatar) == src && image.visibility == View.VISIBLE) return // already shown
        image.setTag(R.id.ivHomeAvatar, src)
        image.visibility = View.VISIBLE
        Glide.with(image)
            .load(src)
            .circleCrop()
            .listener(GlideHide(image))
            .into(image)
    }

    /**
     * Fills [container] with one tile per photo, plus an "Add photo" tile when [onAdd] is given.
     * Tap opens the full-screen viewer; long-press calls [onLongPress] (e.g. delete).
     */
    fun renderStrip(
        container: LinearLayout,
        photos: List<NotePhotoEntity>,
        onAdd: (() -> Unit)?,
        onLongPress: ((NotePhotoEntity) -> Unit)? = null
    ) {
        val ctx = container.context
        container.removeAllViews()
        val w = dp(ctx, 104)
        val h = dp(ctx, 92)
        val gap = dp(ctx, 8)
        val radius = dp(ctx, 12)

        photos.forEach { photo ->
            val tile = FrameLayout(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(w, h).apply { marginEnd = gap }
                background = ContextCompat.getDrawable(ctx, R.drawable.bg_parchment_card)
                contentDescription = "Note photo"
                setOnClickListener { showViewer(ctx, photo) }
                onLongPress?.let { cb -> setOnLongClickListener { cb(photo); true } }
            }
            val image = ImageView(ctx).apply {
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                scaleType = ImageView.ScaleType.CENTER_CROP
            }
            tile.addView(image)
            tile.addView(statusBadge(ctx, photo.uploadStatus))
            Glide.with(image)
                .load(source(photo.localPath, photo.remoteUrl) { CloudinaryUrls.thumbnail(it, w * 2) })
                .transform(CenterCrop(), RoundedCorners(radius))
                .into(image)
            container.addView(tile)
        }

        if (onAdd != null) {
            val add = LinearLayout(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(w, h)
                background = ContextCompat.getDrawable(ctx, R.drawable.bg_button_secondary)
                gravity = Gravity.CENTER
                orientation = LinearLayout.VERTICAL
                contentDescription = "Add photo"
                setOnClickListener { onAdd() }
            }
            add.addView(ImageView(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(dp(ctx, 22), dp(ctx, 22))
                setImageResource(R.drawable.ic_camera)
                setColorFilter(ContextCompat.getColor(ctx, R.color.accent_lavender))
            })
            add.addView(TextView(ctx).apply {
                gravity = Gravity.CENTER
                text = "Add photo"
                textSize = 12f
                setTextColor(ContextCompat.getColor(ctx, R.color.accent_lavender))
                setPadding(0, dp(ctx, 6), 0, 0)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            container.addView(add)
        }
    }

    /** "2 photos · 1 uploading" style summary for a strip header. */
    fun summary(photos: List<NotePhotoEntity>): String {
        if (photos.isEmpty()) return "No photos yet"
        val count = if (photos.size == 1) "1 photo" else "${photos.size} photos"
        val waiting = photos.count { it.uploadStatus != UploadStatus.UPLOADED }
        return if (waiting == 0) "$count · in the cloud" else "$count · $waiting uploading"
    }

    private fun statusBadge(ctx: Context, status: UploadStatus): TextView = TextView(ctx).apply {
        val (label, color) = when (status) {
            UploadStatus.UPLOADED -> "Cloud" to R.color.accent_green
            UploadStatus.UPLOADING -> "Uploading" to R.color.accent_lavender
            UploadStatus.FAILED -> "Retrying" to R.color.accent_amber
            UploadStatus.LOCAL_ONLY -> "On phone" to R.color.accent_amber
        }
        text = label
        textSize = 10f
        setTextColor(ContextCompat.getColor(ctx, color))
        setBackgroundColor(Color.argb(190, 13, 16, 23))
        setPadding(dp(ctx, 6), dp(ctx, 2), dp(ctx, 6), dp(ctx, 2))
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.START
        ).apply { setMargins(dp(ctx, 6), 0, 0, dp(ctx, 6)) }
    }

    /** Full-screen view of one photo; tap anywhere to close. */
    fun showViewer(ctx: Context, photo: NotePhotoEntity) {
        val dialog = Dialog(ctx, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val image = ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.BLACK)
            contentDescription = "Note photo"
            setOnClickListener { dialog.dismiss() }
        }
        dialog.setContentView(image)
        val width = ctx.resources.displayMetrics.widthPixels
        Glide.with(image)
            .load(source(photo.localPath, photo.remoteUrl) { CloudinaryUrls.limitWidth(it, width) })
            .into(image)
        dialog.show()
    }

    fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density).roundToInt()
}

/** Hides the avatar ImageView if loading fails, so the initials underneath stay visible. */
private class GlideHide(private val view: View) :
    com.bumptech.glide.request.RequestListener<android.graphics.drawable.Drawable> {
    override fun onLoadFailed(
        e: com.bumptech.glide.load.engine.GlideException?,
        model: Any?,
        target: com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable>,
        isFirstResource: Boolean
    ): Boolean {
        view.visibility = View.GONE
        return false
    }

    override fun onResourceReady(
        resource: android.graphics.drawable.Drawable,
        model: Any,
        target: com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable>?,
        dataSource: com.bumptech.glide.load.DataSource,
        isFirstResource: Boolean
    ): Boolean = false
}
