package com.example.apiarymanager.data

import com.example.apiarymanager.R
import androidx.annotation.StringRes
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.room.*
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.util.UUID

enum class MediaKind(@get:StringRes val labelRes: Int, val extension: String) {
    PHOTO(R.string.photo, "jpg"), AUDIO(R.string.audio, "m4a"), VIDEO(R.string.video, "mp4")
}

// В базе остаются исходные коды категорий, включая категории старых фото.
internal enum class PhotoCategory(val stored: String, @get:StringRes val titleRes: Int) {
    HIVE("Улей", R.string.hive), QUEEN("Матка", R.string.queen), BROOD("Расплод", R.string.brood),
    DISEASES("Болезни и вредители", R.string.diseases), OTHER("Другое", R.string.other)
}

@Entity(
    foreignKeys = [ForeignKey(Inspection::class, ["id"], ["inspectionId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("inspectionId")],
)
data class MediaAttachment(
    @PrimaryKey val fileName: String,
    val inspectionId: Long,
    val kind: MediaKind,
    val category: String? = null,
    val durationMs: Long = 0,
) : java.io.Serializable

data class MediaDraft(val folder: String, val items: List<MediaAttachment>)

/** Рабочие и постоянные файлы находятся на одном разделе для атомарного переименования. */
class MediaFiles(private val root: File) {
    private val saved = File(root, "inspection_media")
    private val drafts = File(root, "inspection_drafts")
    private fun directory(folder: String): File {
        require(UUID.fromString(folder).toString() == folder)
        return File(drafts, folder)
    }

    fun create(folder: String, kind: MediaKind): File {
        val dir = directory(folder)
        check(dir.isDirectory || dir.mkdirs() || dir.isDirectory)
        return File(dir, "${UUID.randomUUID()}.${kind.extension}").also { check(it.createNewFile()) }
    }

    fun resolve(item: MediaAttachment, folder: String? = null): File {
        require(item.fileName.matches(Regex("[a-f0-9-]{36}[.](jpg|mp4|m4a)")))
        return File(if (item.inspectionId == 0L) directory(requireNotNull(folder)) else saved, item.fileName)
    }

    fun captureUri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.capture", file)

    suspend fun copy(context: Context, uri: Uri, folder: String, kind: MediaKind): MediaAttachment {
        require(uri.scheme == "content")
        val file = create(folder, kind)
        try {
            requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(65536)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val size = input.read(buffer)
                        if (size < 0) break
                        output.write(buffer, 0, size)
                    }
                }
            }
            return inspect(file, kind)
        } catch (failure: Throwable) {
            file.delete()
            throw failure
        }
    }

    fun inspect(file: File, kind: MediaKind): MediaAttachment {
        require(file.isFile && file.length() > 0)
        if (kind == MediaKind.PHOTO) {
            requireNotNull(photo(file, 320)).recycle()
            return MediaAttachment(file.name, 0, kind, PhotoCategory.OTHER.stored)
        }
        val reader = MediaMetadataRetriever()
        try {
            reader.setDataSource(file.path)
            val track = if (kind == MediaKind.VIDEO) MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO
                else MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO
            require(reader.extractMetadata(track) == "yes")
            val duration = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            require(duration > 0)
            return MediaAttachment(file.name, 0, kind, durationMs = duration)
        } finally { reader.release() }
    }

    internal fun promote(folder: String, item: MediaAttachment): File {
        val source = resolve(item, folder)
        val target = File(saved, source.name)
        saved.mkdirs()
        check(source.length() > 0 && !target.exists() && source.renameTo(target))
        return source
    }

    internal fun rollback(source: File) {
        File(saved, source.name).renameTo(source)
    }

    fun discard(folder: String) {
        val dir = directory(folder)
        dir.listFiles()?.filter { it.isFile }?.forEach { it.delete() }
        dir.delete()
    }

    suspend fun prune(db: JournalDatabase) {
        // Очистка после COMMIT не должна превращать успешное сохранение в повторную вставку.
        try {
            db.withTransaction {
                val live = db.dao().attachments().mapTo(hashSetOf()) { it.fileName }
                saved.listFiles()?.filter { it.name !in live }?.forEach { it.delete() }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            android.util.Log.w("Journal", "Очистка вложений отложена до перезапуска", error)
        }
    }

    fun removeAbandoned() {
        val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        drafts.listFiles()?.filter { it.isDirectory && it.lastModified() < cutoff }
            ?.forEach { runCatching { discard(it.name) } }
    }
}

/** Не декодируем оригинал целиком для миниатюры, учитываем ориентацию камеры. */
internal fun photo(file: File, edge: Int): Bitmap? {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, opts)
    if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
    while (maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize.coerceAtLeast(1) > edge)
        opts.inSampleSize = opts.inSampleSize.coerceAtLeast(1) * 2
    opts.inJustDecodeBounds = false
    val image = BitmapFactory.decodeFile(file.path, opts) ?: return null
    val orientation = runCatching {
        ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)
    }.getOrDefault(1)
    val matrix = Matrix().apply {
        when (orientation) {
            2 -> setScale(-1f, 1f)
            3 -> setRotate(180f)
            4 -> setScale(1f, -1f)
            5, 7 -> { setRotate(if (orientation == 5) 90f else -90f); postScale(-1f, 1f) }
            6 -> setRotate(90f)
            8 -> setRotate(-90f)
        }
    }
    return if (matrix.isIdentity) image else Bitmap.createBitmap(image, 0, 0, image.width, image.height, matrix, true)
}
