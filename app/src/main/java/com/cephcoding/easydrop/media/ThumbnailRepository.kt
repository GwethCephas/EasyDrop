package com.cephcoding.easydrop.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import com.cephcoding.easydrop.core.transfer.model.MediaSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private const val THUMBNAIL_CACHE_BUDGET_BYTES = 50L * 1024 * 1024
private const val THUMBNAIL_MAX_DIMENSION_PX = 512
private const val THUMBNAIL_JPEG_QUALITY = 80

/**
 * Video-frame thumbnails only — images are loaded and downsampled directly by Coil from their
 * real [MediaSource], never duplicated into a generated file. Generated frames live under
 * `cacheDir/thumbnails/`, a disposable, regenerable cache bounded to [THUMBNAIL_CACHE_BUDGET_BYTES]
 * via [filesToEvict], never [android.content.Context.getFilesDir] — that's transfer staging's space.
 */
class ThumbnailRepository(private val context: Context) {

    private val cacheDirectory: File by lazy {
        File(context.cacheDir, "thumbnails").apply { mkdirs() }
    }

    suspend fun videoThumbnail(cacheKey: String, source: MediaSource): File? = withContext(Dispatchers.IO) {
        val cacheFile = cacheFileFor(cacheKey)
        if (cacheFile.exists() && cacheFile.length() > 0) {
            cacheFile.setLastModified(System.currentTimeMillis())
            return@withContext cacheFile
        }

        val bitmap = extractFrame(source) ?: return@withContext null
        val written = runCatching {
            FileOutputStream(cacheFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, THUMBNAIL_JPEG_QUALITY, out)
            }
        }.isSuccess
        bitmap.recycle()
        if (!written) {
            cacheFile.delete()
            return@withContext null
        }

        evictIfOverBudget()
        cacheFile
    }

    private fun cacheFileFor(cacheKey: String): File = File(cacheDirectory, "$cacheKey.jpg")

    private fun extractFrame(source: MediaSource): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            when (source) {
                is MediaSource.ContentUri -> retriever.setDataSource(context, Uri.parse(source.uri))
                is MediaSource.SavedUri -> retriever.setDataSource(context, Uri.parse(source.uri))
                is MediaSource.LocalFile -> retriever.setDataSource(source.path)
                MediaSource.Unavailable -> return null
            }
            val rawFrame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    -1,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    THUMBNAIL_MAX_DIMENSION_PX,
                    THUMBNAIL_MAX_DIMENSION_PX
                )
            } else {
                // No scaled-extraction API below 27 — the frame comes back full-resolution (real OOM
                // risk on 4K video), so it must always be downsampled manually afterward.
                retriever.getFrameAtTime(-1, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } ?: return null
            downsampleIfNeeded(rawFrame)
        } catch (_: Exception) {
            null
        } finally {
            retriever.release()
        }
    }

    private fun downsampleIfNeeded(bitmap: Bitmap): Bitmap {
        val longestSide = maxOf(bitmap.width, bitmap.height)
        if (longestSide <= THUMBNAIL_MAX_DIMENSION_PX) return bitmap
        val scale = THUMBNAIL_MAX_DIMENSION_PX.toFloat() / longestSide
        val scaled = Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * scale).toInt().coerceAtLeast(1),
            (bitmap.height * scale).toInt().coerceAtLeast(1),
            true
        )
        if (scaled !== bitmap) bitmap.recycle()
        return scaled
    }

    private fun evictIfOverBudget() {
        val files = cacheDirectory.listFiles()?.toList().orEmpty()
        val metas = files.map { FileMeta(it.name, it.length(), it.lastModified()) }
        val evictNames = filesToEvict(metas, THUMBNAIL_CACHE_BUDGET_BYTES).map { it.name }.toSet()
        files.filter { it.name in evictNames }.forEach { it.delete() }
    }
}
