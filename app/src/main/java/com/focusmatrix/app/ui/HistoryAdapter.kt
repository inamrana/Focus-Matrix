package com.focusmatrix.app.ui

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.focusmatrix.app.R
import com.focusmatrix.app.data.local.entity.SessionSummary
import com.focusmatrix.app.data.local.entity.SyncStatus
import com.focusmatrix.app.util.CloudinaryUrls
import com.focusmatrix.app.util.TimeFormat
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.bitmap.CenterCrop
import com.bumptech.glide.load.resource.bitmap.RoundedCorners

/** Day headers + session cards for the History screen. */
class HistoryAdapter(
    private val onSessionClick: (SessionSummary) -> Unit
) : ListAdapter<HistoryRow, RecyclerView.ViewHolder>(Diff) {

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is HistoryRow.Header -> TYPE_HEADER
        is HistoryRow.Item -> TYPE_ITEM
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_HEADER) {
            HeaderHolder(inflater.inflate(R.layout.item_history_header, parent, false))
        } else {
            ItemHolder(inflater.inflate(R.layout.item_history_session, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = getItem(position)) {
            is HistoryRow.Header -> (holder as HeaderHolder).title.text = row.label
            is HistoryRow.Item -> (holder as ItemHolder).bind(row.summary)
        }
    }

    private class HeaderHolder(view: View) : RecyclerView.ViewHolder(view) {
        val title: TextView = view.findViewById(R.id.tvHistoryHeader)
    }

    private inner class ItemHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val score: TextView = view.findViewById(R.id.tvItemScore)
        private val subject: TextView = view.findViewById(R.id.tvItemSubject)
        private val meta: TextView = view.findViewById(R.id.tvItemMeta)
        private val sync: ImageView = view.findViewById(R.id.ivItemSync)
        private val thumb: ImageView = view.findViewById(R.id.ivItemThumb)

        fun bind(item: SessionSummary) {
            val s = item.session
            val ctx = itemView.context
            score.text = s.focusScore.toString()
            score.setTextColor(
                ContextCompat.getColor(ctx, if (s.focusScore >= 80) R.color.accent_lavender else R.color.accent_amber)
            )
            subject.text = s.subject

            val parts = mutableListOf(
                TimeFormat.time(s.startTime),
                "${s.focusedSeconds / 60} min",
                if (item.pickupCount == 1) "1 pickup" else "${item.pickupCount} pickups"
            )
            if (item.photoCount > 0) parts += if (item.photoCount == 1) "1 note" else "${item.photoCount} notes"
            meta.text = parts.joinToString(" · ")

            // First note photo: local file, or the Cloudinary thumbnail (Glide GET, cached on disk).
            val thumbPx = PhotoViews.dp(ctx, 40)
            val src = PhotoViews.source(item.firstPhotoPath, item.firstPhotoUrl) { CloudinaryUrls.thumbnail(it, thumbPx * 2) }
            if (src == null) {
                Glide.with(thumb).clear(thumb)
                thumb.visibility = View.GONE
            } else {
                thumb.visibility = View.VISIBLE
                Glide.with(thumb).load(src)
                    .transform(CenterCrop(), RoundedCorners(PhotoViews.dp(ctx, 8)))
                    .into(thumb)
            }

            val synced = s.syncStatus == SyncStatus.SYNCED
            sync.imageTintList = ColorStateList.valueOf(
                ContextCompat.getColor(ctx, if (synced) R.color.accent_green else R.color.accent_amber)
            )
            sync.contentDescription = if (synced) "Synced" else "Waiting to sync"
            itemView.setOnClickListener { onSessionClick(item) }
        }
    }

    private object Diff : DiffUtil.ItemCallback<HistoryRow>() {
        override fun areItemsTheSame(old: HistoryRow, new: HistoryRow): Boolean = when {
            old is HistoryRow.Header && new is HistoryRow.Header -> old.label == new.label
            old is HistoryRow.Item && new is HistoryRow.Item -> old.summary.session.id == new.summary.session.id
            else -> false
        }

        override fun areContentsTheSame(old: HistoryRow, new: HistoryRow): Boolean = old == new
    }

    private companion object {
        const val TYPE_HEADER = 0
        const val TYPE_ITEM = 1
    }
}
