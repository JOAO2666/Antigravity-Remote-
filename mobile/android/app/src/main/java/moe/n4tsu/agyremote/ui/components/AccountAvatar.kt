package moe.n4tsu.agyremote.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.n4tsu.agyremote.ui.theme.AppType
import moe.n4tsu.agyremote.ui.theme.Brand
import moe.n4tsu.agyremote.ui.theme.LocalAppColors
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale

private object AvatarBitmapCache {
    private val cache = LruCache<String, ImageBitmap>(16)

    fun get(key: String): ImageBitmap? = synchronized(cache) { cache.get(key) }
    fun put(key: String, bmp: ImageBitmap) = synchronized(cache) { cache.put(key, bmp) }
}

/**
 * Pure EXIF orientation descriptor: clockwise rotation followed by optional horizontal flip.
 * Covers all 8 standard EXIF orientation tags (including selfie mirror & Samsung/Android portrait tags).
 */
data class ExifTransform(
    val degreesCw: Float,
    val postFlipHorizontal: Boolean,
) {
    val isIdentity: Boolean get() = degreesCw == 0f && !postFlipHorizontal
}

fun exifOrientationTransform(orientation: Int): ExifTransform = when (orientation) {
    ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> ExifTransform(0f, true)
    ExifInterface.ORIENTATION_ROTATE_180 -> ExifTransform(180f, false)
    ExifInterface.ORIENTATION_FLIP_VERTICAL -> ExifTransform(180f, true)
    ExifInterface.ORIENTATION_TRANSPOSE -> ExifTransform(90f, true)
    ExifInterface.ORIENTATION_ROTATE_90 -> ExifTransform(90f, false)
    ExifInterface.ORIENTATION_TRANSVERSE -> ExifTransform(270f, true)
    ExifInterface.ORIENTATION_ROTATE_270 -> ExifTransform(270f, false)
    else -> ExifTransform(0f, false)
}

private fun applyExifTransform(src: Bitmap, orientation: Int): Bitmap {
    val t = exifOrientationTransform(orientation)
    if (t.isIdentity) return src
    val matrix = Matrix().apply {
        if (t.degreesCw != 0f) postRotate(t.degreesCw)
        if (t.postFlipHorizontal) postScale(-1f, 1f)
    }
    return runCatching {
        val transformed = Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
        if (transformed !== src) src.recycle()
        transformed
    }.getOrDefault(src)
}

/** Decodes a local image file respecting EXIF rotation and mirror flags so selfies/gallery photos are upright. */
fun decodeExifAwareBitmap(path: String, maxDim: Int = 512): Bitmap? = runCatching {
    val file = File(path)
    if (!file.isFile || file.length() <= 0L) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    val raw = BitmapFactory.decodeFile(path, opts) ?: return null
    val orientation = runCatching {
        ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    applyExifTransform(raw, orientation)
}.getOrNull()

/**
 * Reads an image [Uri] via Android's EXIF-aware [ImageDecoder] (with [ExifInterface] fallback),
 * scales to [maxDim], and re-encodes upright pixels with EXIF metadata stripped so avatars never
 * appear upside-down, sideways, or inverted.
 */
fun readNormalizedAvatarBytes(context: Context, uri: Uri, maxDim: Int = 640): ByteArray? {
    val decoded = runCatching {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val w = info.size.width.coerceAtLeast(1)
            val h = info.size.height.coerceAtLeast(1)
            val scale = minOf(1.0, maxDim.toDouble() / maxOf(w, h))
            decoder.setTargetSize(
                (w * scale).toInt().coerceAtLeast(1),
                (h * scale).toInt().coerceAtLeast(1),
            )
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }.getOrNull() ?: runCatching {
        val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        val orientation = runCatching {
            ExifInterface(ByteArrayInputStream(rawBytes))
                .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
            sample *= 2
        }
        val bmp = BitmapFactory.decodeByteArray(
            rawBytes,
            0,
            rawBytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: return null
        applyExifTransform(bmp, orientation)
    }.getOrNull() ?: return null

    return try {
        val out = ByteArrayOutputStream()
        val format = if (decoded.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        val ok = decoded.compress(format, 92, out)
        if (ok) out.toByteArray() else null
    } finally {
        decoded.recycle()
    }
}

/** Loads a local avatar image file asynchronously with EXIF normalization, safe downsampling, and caching. */
@Composable
fun rememberAvatarBitmap(path: String?): ImageBitmap? {
    val cleanPath = path?.trim()?.ifBlank { null }
    val fileStamp = remember(cleanPath) {
        cleanPath?.let { p ->
            val f = File(p)
            if (f.isFile) "$p:${f.lastModified()}:${f.length()}" else null
        }
    }
    var bitmap by remember(fileStamp) {
        mutableStateOf(fileStamp?.let { AvatarBitmapCache.get(it) })
    }
    LaunchedEffect(fileStamp) {
        if (fileStamp == null || cleanPath == null || bitmap != null) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            decodeExifAwareBitmap(cleanPath, maxDim = 512)?.asImageBitmap()
        }
        if (loaded != null) {
            AvatarBitmapCache.put(fileStamp, loaded)
            bitmap = loaded
        }
    }
    return bitmap
}

/** Computes crisp 1-2 character uppercase initials from a display name. */
fun avatarInitials(displayName: String?): String? {
    val parts = displayName
        ?.trim()
        ?.split(Regex("[\\s\\p{Z}]+"))
        ?.filter { it.isNotBlank() }
        .orEmpty()
    if (parts.isEmpty()) return null
    return when (parts.size) {
        1 -> parts[0].take(2).uppercase(Locale.getDefault())
        else -> "${parts.first().first()}${parts.last().first()}".uppercase(Locale.getDefault())
    }
}

/**
 * Circular Liquid Glass account avatar displaying the cached Google/Antigravity photo,
 * initials fallback, or person icon inside an optional status ring.
 */
@Composable
fun AccountAvatar(
    avatarPath: String?,
    displayName: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    ringColor: Color? = null,
    ringWidth: Dp = 1.8.dp,
    ringInset: Dp = 1.5.dp,
    fallbackIcon: (@Composable () -> Unit)? = null,
) {
    val c = LocalAppColors.current
    val bmp = rememberAvatarBitmap(avatarPath)
    val initials = remember(displayName) { avatarInitials(displayName) }

    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        if (ringColor != null) {
            Box(
                Modifier
                    .matchParentSize()
                    .border(ringWidth, ringColor, CircleShape),
            )
        }
        val innerPadding = if (ringColor != null) ringInset + ringWidth else 0.dp
        Box(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        if (c.isDark) {
                            listOf(Color(0xFF10372A), Color(0xFF0A2422))
                        } else {
                            listOf(Color(0xFFD1FAE5), Color(0xFFCCFBF1))
                        },
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            when {
                bmp != null -> Image(
                    bitmap = bmp,
                    contentDescription = displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                !initials.isNullOrBlank() -> Text(
                    text = initials,
                    style = AppType.sans(
                        size = (size.value * 0.34f).coerceIn(10f, 34f),
                        weight = FontWeight.Bold,
                        color = if (c.isDark) Brand.mint else c.connectedGreen,
                    ),
                    maxLines = 1,
                )
                fallbackIcon != null -> fallbackIcon()
                else -> Icon(
                    imageVector = Icons.Outlined.Person,
                    contentDescription = displayName,
                    tint = if (c.isDark) Brand.mint else c.connectedGreen,
                    modifier = Modifier.size((size.value * 0.5f).coerceIn(12f, 40f).dp),
                )
            }
        }
    }
}
