package com.zeroindex.intake.data.photos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.zeroindex.intake.domain.photos.ProfilePhotoCrop
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/**
 * The profile photo: one centre-cropped square JPEG in app-private storage (`filesDir/profile/avatar.jpg`), never in
 * shared storage, never synced or uploaded. EXIF (GPS, device) is dropped by the re-encode. It goes into the optional
 * photo zip with the progress photos (same opt-in switch). Removing it deletes only this derived copy; the person's
 * original picture is untouched and the avatar falls back to the initial letter.
 */
@Singleton
class ProfilePhotoRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    companion object {
        const val FILE_NAME = "avatar.jpg"
        const val ZIP_ENTRY = "profile-photo.jpg"
        private const val DIR = "profile"
        private const val QUALITY = 88
    }

    private val dir: File get() = File(context.filesDir, DIR)
    private val file: File get() = File(dir, FILE_NAME)

    private val _version = MutableStateFlow(file.takeIf { it.isFile }?.lastModified())

    /** Changes whenever the photo is set or removed (the file's modified time); null when there is none. Drives reloads. */
    val version: StateFlow<Long?> = _version

    /** The stored square, or null when no profile photo is set. */
    fun file(): File? = file.takeIf { it.isFile }

    /** Crops [uri] to a centred square, stores it and returns true; false when it is not a readable image. */
    suspend fun set(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
            require(bounds.outWidth > 0 && bounds.outHeight > 0)
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= ProfilePhotoCrop.SIZE_PX * 2) sample *= 2
            val decoded = resolver.openInputStream(uri).use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: error("undecodable")
            val rotation = resolver.openInputStream(uri).use { s -> s?.let { ExifInterface(it).rotationDegrees } ?: 0 }
            val upright = if (rotation != 0) {
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, Matrix().apply { postRotate(rotation.toFloat()) }, true)
            } else decoded
            val crop = ProfilePhotoCrop.centre(upright.width, upright.height) ?: error("empty")
            val square = Bitmap.createBitmap(upright, crop.x, crop.y, crop.size, crop.size)
            val out = ProfilePhotoCrop.outputSize(crop.size)
            val ready = if (out != crop.size) Bitmap.createScaledBitmap(square, out, out, true) else square
            dir.mkdirs()
            val tmp = File(dir, "$FILE_NAME.tmp")
            tmp.outputStream().use { ready.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
            check(tmp.renameTo(file) || (file.delete() && tmp.renameTo(file)))
            _version.value = file.lastModified()
            true
        }.getOrDefault(false)
    }

    /** Removes the stored square. The avatar goes back to the initial letter. */
    suspend fun remove() = withContext(Dispatchers.IO) {
        file.delete()
        _version.value = null
    }
}
