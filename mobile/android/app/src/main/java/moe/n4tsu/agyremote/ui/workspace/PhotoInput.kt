package moe.n4tsu.agyremote.ui.workspace

import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Build
import androidx.annotation.RequiresApi
import moe.n4tsu.agyremote.BuildConfig
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.n4tsu.agyremote.R
import moe.n4tsu.agyremote.net.Attachment
import moe.n4tsu.agyremote.state.WorkspaceViewModel

internal fun photoSize(width: Int, height: Int): Pair<Int, Int> {
    require(width > 0 && height > 0)
    val scale = minOf(1.0, 1600.0 / maxOf(width, height))
    return maxOf(1, (width * scale).toInt()) to maxOf(1, (height * scale).toInt())
}

/** Decode with EXIF orientation and a bounded size, stripping EXIF on re-encode. */
internal fun readPhoto(context: Context, uri: Uri): Attachment {
    require(uri.scheme == "content")
    val bitmap = if (Build.VERSION.SDK_INT >= 28) decodeModern(context, uri) else decodeOreo(context, uri)
    return try {
        val out = ByteArrayOutputStream()
        check(bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out))
        Attachment("image", "photo.jpg", "image/jpeg", Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP))
    } finally {
        bitmap.recycle()
    }
}

@RequiresApi(28)
private fun decodeModern(context: Context, uri: Uri): Bitmap {
    val source = ImageDecoder.createSource(context.contentResolver, uri)
    return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        val (width, height) = photoSize(info.size.width, info.size.height)
        val scale = if (BuildConfig.WATCH) minOf(1f, 1024f / maxOf(width, height)) else 1f
        decoder.setTargetSize(maxOf(1, (width * scale).toInt()), maxOf(1, (height * scale).toInt()))
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
}

// ImageDecoder was added in API 28. Read bounds before allocating any pixels on Oreo.
private fun decodeOreo(context: Context, uri: Uri): Bitmap {
    fun stream() = requireNotNull(context.contentResolver.openInputStream(uri))
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    stream().use { BitmapFactory.decodeStream(it, null, options) }
    require(options.outWidth > 0 && options.outHeight > 0)
    options.inJustDecodeBounds = false
    options.inSampleSize = 1
    while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 1024) {
        options.inSampleSize *= 2
    }
    val orientation = runCatching {
        stream().use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    val matrix = Matrix().apply {
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
            ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(270f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { setRotate(90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { setRotate(270f); postScale(-1f, 1f) }
        }
    }
    val bitmap = stream().use { requireNotNull(BitmapFactory.decodeStream(it, null, options)) }
    if (matrix.isIdentity) return bitmap
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        .also { if (it !== bitmap) bitmap.recycle() }
}

internal fun cameraFile(context: Context): File {
    val dir = File(context.cacheDir, "shared/camera").apply { mkdirs() }
    dir.listFiles()?.filter { it.name.startsWith("capture-") && it.lastModified() < System.currentTimeMillis() - 86_400_000L }
        ?.forEach { it.delete() }
    return File.createTempFile("capture-", ".jpg", dir)
}

internal fun cameraUri(context: Context, file: File): Uri =
    FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)

@Composable
internal fun rememberCapturePhoto(vm: WorkspaceViewModel, onPhoto: (Attachment) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    fun failed() { vm.toast(context.getString(R.string.photo_camera_unavailable)) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val file = pending?.let(::File) ?: return@rememberLauncherForActivityResult
        pending = null
        scope.launch {
            try {
                if (ok) {
                    val photo = withContext(Dispatchers.IO) {
                        runCatching { readPhoto(context, cameraUri(context, file)) }.getOrNull()
                    }
                    if (photo == null) vm.toast(context.getString(R.string.cannot_read_photo)) else onPhoto(photo)
                }
            } finally {
                file.delete()
            }
        }
    }
    fun open() {
        try {
            val file = cameraFile(context)
            pending = file.absolutePath
            camera.launch(cameraUri(context, file))
        } catch (_: Exception) {
            pending?.let { File(it).delete() }
            pending = null
            failed()
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) open() else vm.toast(context.getString(R.string.camera_denied))
    }
    return {
        if (pending == null) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) open()
            else try { permission.launch(Manifest.permission.CAMERA) } catch (_: Exception) { failed() }
        }
    }
}
