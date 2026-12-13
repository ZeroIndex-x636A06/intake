package com.zeroindex.intake.ui.screens.photos

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File

/** Camera and gallery launchers that hand back one picture. The camera asks for permission the first time. */
class PhotoSource internal constructor(val takePhoto: () -> Unit, val pickFromGallery: () -> Unit)

/**
 * The same capture and pick flow as the Progress photos screen (a FileProvider URI for the camera, the system photo
 * picker for the gallery, no storage permission), reusable by other screens. [newCaptureFile] gives an empty cache file
 * for the camera; [onPicked] gets the chosen or captured picture.
 */
@Composable
fun rememberPhotoSource(newCaptureFile: () -> File, onPicked: (Uri) -> Unit): PhotoSource {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<File?>(null) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) onPicked(uri) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val file = pending
        if (ok && file != null) onPicked(Uri.fromFile(file))
    }
    fun launchCamera() {
        val file = newCaptureFile().also { pending = it }
        camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file))
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) launchCamera() }
    return PhotoSource(
        takePhoto = {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) launchCamera()
            else permission.launch(Manifest.permission.CAMERA)
        },
        pickFromGallery = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
    )
}
