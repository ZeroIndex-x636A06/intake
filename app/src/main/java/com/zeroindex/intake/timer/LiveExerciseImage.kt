package com.zeroindex.intake.timer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import com.zeroindex.intake.domain.training.ExerciseGuideIndex
import com.zeroindex.intake.ui.components.ExerciseImages

/**
 * The picture shown on the workout's live update: the exercise's bundled start photo, or the person's own photo of a custom
 * exercise. Both are local files (assets or the app's `photos` folder); nothing here touches the network. Scaled to [EDGE] px and
 * kept in a small cache, because the notification is rebuilt every second during a rest. Null when the exercise has no photo.
 */
object LiveExerciseImage {
    private const val EDGE = 256
    private val cache = object : LruCache<String, Bitmap>(2 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }
    private val missing = HashSet<String>()

    @Synchronized
    fun get(context: Context, exerciseId: String?, photoPath: String?): Bitmap? {
        if (exerciseId.isNullOrBlank()) return null
        val own = ExerciseImages.ownPhoto(context, photoPath)
        val key = "${own?.name ?: exerciseId}"
        cache.get(key)?.let { return it }
        if (key in missing) return null
        val bitmap = runCatching {
            fun open() = when {
                own != null -> own.inputStream()
                ExerciseImages.index(context).has(exerciseId) -> context.assets.open(ExerciseGuideIndex.photoAsset(exerciseId, 0))
                else -> null
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            open()?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0) return@runCatching null
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= EDGE) sample *= 2
            open()?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
        }.getOrNull()
        if (bitmap != null) cache.put(key, bitmap) else missing.add(key)
        return bitmap
    }
}
