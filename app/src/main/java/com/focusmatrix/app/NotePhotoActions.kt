package com.focusmatrix.app

import android.net.Uri
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.focusmatrix.app.data.local.entity.NotePhotoEntity
import com.focusmatrix.app.util.ImageFiles
import kotlinx.coroutines.launch

/** Shared by Session Complete and Session Detail: add / remove photos of handwritten notes. */

fun addNotePhoto(activity: AppCompatActivity, app: FocusMatrixApp, sessionId: Long, uri: Uri) {
    activity.lifecycleScope.launch {
        try {
            val file = ImageFiles.importPhoto(activity, uri, prefix = "note_$sessionId")
            app.repository.addNotePhoto(sessionId, file.absolutePath)
            val msg = if (app.networkMonitor.online.value) "Photo saved · uploading" else "Photo saved · uploads when you're online"
            Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            android.util.Log.w("NotePhotos", "Photo import failed", e)
            Toast.makeText(activity, "Couldn't add the photo: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}

fun confirmDeletePhoto(activity: AppCompatActivity, app: FocusMatrixApp, photo: NotePhotoEntity) {
    AlertDialog.Builder(activity)
        .setTitle("Remove this photo?")
        .setMessage("It will be removed from this session on all your devices.")
        .setPositiveButton("Remove") { _, _ ->
            activity.lifecycleScope.launch {
                app.repository.deleteNotePhoto(photo)
                ImageFiles.delete(photo.localPath)
            }
        }
        .setNegativeButton("Cancel", null)
        .show()
}
