package com.focusmatrix.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import com.focusmatrix.app.util.ImageFiles
import java.io.File

/**
 * "Take photo / Choose from gallery" for an Activity. Create it as a property initializer
 * (Activity Result launchers must be registered before the Activity starts).
 *
 * Camera: asks for CAMERA permission, then ActivityResultContracts.TakePicture into a FileProvider URI.
 * Gallery: the system photo picker (no storage permission needed).
 */
class PhotoPicker(
    private val activity: AppCompatActivity,
    private val onPicked: (Uri) -> Unit
) {
    private var captureFile: File? = null

    private val takePicture = activity.registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        // If Android killed the app while the camera was open, fall back to the saved path,
        // then to the newest capture file (each launch writes a new one).
        val file = captureFile ?: restoredCaptureFile() ?: ImageFiles.latestCapture(activity)
        captureFile = null
        Log.d(TAG, "Camera returned ok=$ok file=${file?.name} size=${file?.length()}")
        if (ok && file != null && file.length() > 0) onPicked(Uri.fromFile(file)) else file?.delete()
    }

    private val pickImage = activity.registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onPicked(uri)
    }

    private val cameraPermission = activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCamera()
        else Toast.makeText(activity, "Camera permission is needed to snap a photo. You can pick one from the gallery instead.", Toast.LENGTH_LONG).show()
    }

    init {
        // Survive the Activity being recreated while the camera app is open.
        activity.savedStateRegistry.registerSavedStateProvider(STATE_KEY) {
            bundleOf(STATE_PATH to captureFile?.absolutePath)
        }
    }

    /** Shows the source chooser. [extra] adds one more option, e.g. "Remove photo". */
    fun show(title: String, extra: Pair<String, () -> Unit>? = null) {
        val labels = mutableListOf("Take photo", "Choose from gallery")
        extra?.let { labels += it.first }
        AlertDialog.Builder(activity)
            .setTitle(title)
            .setItems(labels.toTypedArray()) { _, which ->
                when (which) {
                    0 -> takePhoto()
                    1 -> pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    else -> extra?.second?.invoke()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun takePhoto() {
        val granted = ContextCompat.checkSelfPermission(activity, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (granted) launchCamera() else cameraPermission.launch(Manifest.permission.CAMERA)
    }

    private fun launchCamera() {
        val (file, uri) = ImageFiles.newCaptureUri(activity)
        captureFile = file
        try {
            takePicture.launch(uri)
        } catch (e: android.content.ActivityNotFoundException) {
            captureFile = null
            Toast.makeText(activity, "No camera app found. Pick a photo from the gallery instead.", Toast.LENGTH_LONG).show()
        }
    }

    private fun restoredCaptureFile(): File? =
        activity.savedStateRegistry.consumeRestoredStateForKey(STATE_KEY)
            ?.getString(STATE_PATH)?.let(::File)

    private companion object {
        const val TAG = "PhotoPicker"
        const val STATE_KEY = "photo_picker"
        const val STATE_PATH = "capture_path"
    }
}
