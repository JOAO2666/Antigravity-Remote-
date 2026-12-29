package moe.n4tsu.agyremote.ui.chat

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.androidworkspace.service.AppSettings
import com.androidworkspace.ui.i18n.AppLocalization
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.n4tsu.agyremote.state.Haptics
import moe.n4tsu.agyremote.ui.components.GlassCircleButton
import moe.n4tsu.agyremote.ui.components.exifOrientationTransform
import moe.n4tsu.agyremote.ui.components.glass
import moe.n4tsu.agyremote.ui.components.plainClickable
import moe.n4tsu.agyremote.ui.theme.AppType
import moe.n4tsu.agyremote.ui.theme.Brand
import moe.n4tsu.agyremote.ui.theme.LocalAppColors
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.util.Base64

/** Parsed image reference extracted from markdown or CLI output. */
data class ExtractedImageRef(
    val alt: String,
    val source: String,
)

/** Line split into prose and/or embedded markdown image blocks. */
sealed interface ImageLineSegment {
    data class Text(val value: String) : ImageLineSegment
    data class Image(val ref: ExtractedImageRef) : ImageLineSegment
}

/**
 * Safe image parsing, boundary-checked local file resolution, EXIF-upright decoding,
 * gallery saving, and FileProvider sharing for generated images across main chat,
 * Dots, and legacy markdown renderers.
 */
object GeneratedImageSupport {
    const val MAX_DATA_URI_BYTES: Int = 12 * 1024 * 1024

    val IMAGE_EXTENSIONS: Set<String> = setOf("png", "jpg", "jpeg", "webp")

    val BLOCKED_NON_BRAIN_SEGMENTS: Set<String> = setOf(
        ".ssh",
        ".aws",
        ".gnupg",
        "shared_prefs",
        "databases",
        "no_backup",
        ".git",
        "auth",
        "tokens",
        "credentials",
        "oauth",
        ".env",
        "keychain",
        "plugin_data",
    )

    private val MARKDOWN_IMAGE_REGEX = Regex("""!\[([^\]]*)\]\(([^)\n]+)\)""")
    private val SAVED_IMAGE_LINE_REGEX = Regex(
        """^(?:\*\*)?(?:Generated image is saved at|Image saved to|Saved at|Imagem gerada salva em|Imagem salva em):?(?:\*\*)?\s*`?((?:file://)?(?:/[^\s`"'()]+|[^\s`"'()]+\.(?:png|jpg|jpeg|webp)))`?\.?$""",
        RegexOption.IGNORE_CASE,
    )
    private val STANDALONE_PATH_REGEX = Regex(
        """^`?((?:file://)?/[^\s`"'()]+\.(?:png|jpg|jpeg|webp))`?$""",
        RegexOption.IGNORE_CASE,
    )
    private val DATA_URI_REGEX = Regex(
        """^data:image/(png|jpeg|jpg|webp);base64,([A-Za-z0-9+/=\s]+)$""",
        RegexOption.IGNORE_CASE,
    )

    fun isRemoteUrl(source: String): Boolean {
        val lower = source.trim().lowercase()
        return lower.startsWith("https://") || lower.startsWith("http://")
    }

    fun isDataUri(source: String): Boolean =
        source.trim().lowercase().startsWith("data:image/")

    fun extensionOf(source: String): String {
        val trimmed = source.trim()
        val dataMatch = DATA_URI_REGEX.matchEntire(trimmed)
        if (dataMatch != null) {
            return when (dataMatch.groupValues[1].lowercase()) {
                "jpeg" -> "jpg"
                else -> dataMatch.groupValues[1].lowercase()
            }
        }
        val clean = trimmed.removePrefix("file://").substringBefore('?').substringBefore('#')
        val name = clean.substringAfterLast('/')
        return name.substringAfterLast('.', "").lowercase()
    }

    fun isSupportedImageSource(source: String): Boolean {
        val trimmed = source.trim()
        if (trimmed.isEmpty()) return false
        if (DATA_URI_REGEX.matches(trimmed)) return true
        if (isRemoteUrl(trimmed)) return extensionOf(trimmed) in IMAGE_EXTENSIONS
        return extensionOf(trimmed) in IMAGE_EXTENSIONS
    }

    fun mimeTypeForSource(source: String): String = when (extensionOf(source)) {
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        else -> "image/png"
    }

    fun displayNameForSource(source: String): String {
        val trimmed = source.trim()
        if (isDataUri(trimmed)) return "generated_image.${extensionOf(trimmed).ifBlank { "png" }}"
        val clean = trimmed.removePrefix("file://").substringBefore('?').substringBefore('#')
        val base = clean.substringAfterLast('/').trim()
        return base.ifBlank { "generated_image.png" }
    }

    /**
     * Parses a standalone CLI output line (e.g. `Generated image is saved at: /path/out.png`)
     * or standalone local image file path line.
     */
    fun parseStandaloneImageLine(trimmedLine: String): ExtractedImageRef? {
        val t = trimmedLine.trim()
        if (t.isEmpty()) return null
        val savedMatch = SAVED_IMAGE_LINE_REGEX.matchEntire(t)
        if (savedMatch != null) {
            val raw = savedMatch.groupValues[1].trim()
            if (extensionOf(raw) in IMAGE_EXTENSIONS) {
                return ExtractedImageRef(alt = displayNameForSource(raw), source = raw)
            }
        }
        val pathMatch = STANDALONE_PATH_REGEX.matchEntire(t)
        if (pathMatch != null) {
            val raw = pathMatch.groupValues[1].trim()
            if (extensionOf(raw) in IMAGE_EXTENSIONS) {
                return ExtractedImageRef(alt = displayNameForSource(raw), source = raw)
            }
        }
        return null
    }

    /** Splits a line containing inline `![alt](src)` tags into prose and image segments. */
    fun splitLineWithMarkdownImages(rawLine: String): List<ImageLineSegment> {
        val standalone = parseStandaloneImageLine(rawLine)
        if (standalone != null) return listOf(ImageLineSegment.Image(standalone))

        if (!rawLine.contains("![")) return listOf(ImageLineSegment.Text(rawLine))

        val out = ArrayList<ImageLineSegment>()
        var cursor = 0
        for (match in MARKDOWN_IMAGE_REGEX.findAll(rawLine)) {
            val src = match.groupValues[2].trim()
            if (!isSupportedImageSource(src)) continue
            if (match.range.first > cursor) {
                val before = rawLine.substring(cursor, match.range.first)
                if (before.isNotBlank()) out += ImageLineSegment.Text(before)
            }
            val alt = match.groupValues[1].trim().ifBlank { displayNameForSource(src) }
            out += ImageLineSegment.Image(ExtractedImageRef(alt = alt, source = src))
            cursor = match.range.last + 1
        }
        if (out.isEmpty()) return listOf(ImageLineSegment.Text(rawLine))
        if (cursor < rawLine.length) {
            val after = rawLine.substring(cursor)
            if (after.isNotBlank()) out += ImageLineSegment.Text(after)
        }
        return out
    }

    /**
     * Pure-JVM boundary check for local generated image paths.
     * Strictly allows only image extensions inside [allowedRoots], explicitly supporting
     * `.gemini/antigravity/brain` and `.gemini/antigravity-cli/brain` image outputs while
     * rejecting sensitive segments elsewhere.
     */
    fun isImagePathInsideAllowedRoots(
        canonicalPath: String,
        allowedRoots: List<String>,
        blockedSegments: Set<String> = BLOCKED_NON_BRAIN_SEGMENTS,
    ): Boolean {
        val normalized = canonicalPath.replace('\\', '/')
        if (extensionOf(normalized) !in IMAGE_EXTENSIONS) return false
        val matchedRoot = allowedRoots
            .map { it.replace('\\', '/').trimEnd('/') }
            .filter { it.isNotEmpty() }
            .firstOrNull { root -> normalized == root || normalized.startsWith("$root/") }
            ?: return false

        val relative = normalized.removePrefix(matchedRoot).trimStart('/')
        if (relative.isEmpty()) return false
        val segments = relative.split('/').filter { it.isNotEmpty() }
        if (segments.any { it == ".." }) return false

        // Explicitly allow AGY CLI generated-image brain directories ONLY for verified image extensions.
        val isBrainImageDir =
            relative.startsWith(".gemini/antigravity-cli/brain/") ||
                relative.startsWith(".gemini/antigravity/brain/") ||
                normalized.contains("/.gemini/antigravity-cli/brain/") ||
                normalized.contains("/.gemini/antigravity/brain/")
        if (isBrainImageDir) {
            return segments.none { it == "auth" || it == "tokens" || it == "credentials" || it == "oauth" }
        }

        return segments.none { it.lowercase() in blockedSegments }
    }

    /** Decodes a bounded `data:image/(png|jpeg|jpg|webp);base64,...` URI into raw bytes. */
    fun decodeDataUriBytes(dataUri: String, maxBytes: Int = MAX_DATA_URI_BYTES): ByteArray? {
        val match = DATA_URI_REGEX.matchEntire(dataUri.trim()) ?: return null
        val compact = match.groupValues[2].filterNot { it.isWhitespace() }
        if (compact.isEmpty()) return null
        val estimatedDecoded = (compact.length.toLong() * 3L) / 4L
        if (estimatedDecoded > maxBytes.toLong()) return null
        val decoded = runCatching { Base64.getDecoder().decode(compact) }.getOrNull() ?: return null
        return if (decoded.isEmpty() || decoded.size > maxBytes) null else decoded
    }

    /** Maps PRoot `/root/workspace/...` paths to Android storage and checks safe image roots. */
    fun resolveImageFile(context: Context, rawSource: String): File? {
        val trimmed = rawSource.trim()
        if (trimmed.isEmpty() || isDataUri(trimmed) || isRemoteUrl(trimmed)) return null
        val homeDir = File(context.filesDir, "home")
        val rawClean = trimmed.removePrefix("file://").substringBefore('?').substringBefore('#').trim()
            .trim('`', '[', ']', '(', ')')
        if (rawClean.isBlank() || extensionOf(rawClean) !in IMAGE_EXTENSIONS) return null

        val mapped = when {
            rawClean == "/root/workspace" -> homeDir.absolutePath
            rawClean.startsWith("/root/workspace/") -> File(homeDir, rawClean.removePrefix("/root/workspace/")).absolutePath
            else -> rawClean
        }

        val activeWorkspace = runCatching { AppSettings.getInstance(context).activeWorkspace.value }.getOrNull()
        val roots = buildList {
            add(homeDir)
            add(File(context.filesDir, "workspaces"))
            add(File(context.filesDir, "dots"))
            add(File(context.cacheDir, "shared"))
            add(File(context.cacheDir, "exports"))
            if (!activeWorkspace.isNullOrBlank()) add(File(activeWorkspace))
        }.mapNotNull { runCatching { it.canonicalFile.absolutePath }.getOrNull() }

        fun accept(file: File): File? {
            if (!file.exists() || !file.isFile || !file.canRead() || file.length() <= 0L) return null
            val canonical = runCatching { file.canonicalFile.absolutePath }.getOrNull() ?: return null
            return if (isImagePathInsideAllowedRoots(canonical, roots)) file.canonicalFile else null
        }

        if (mapped.startsWith("/")) {
            return accept(File(mapped))
        }

        val fileName = File(mapped).name
        val candidates = buildList {
            if (!activeWorkspace.isNullOrBlank()) {
                add(File(activeWorkspace, mapped))
                add(File(activeWorkspace, fileName))
            }
            add(File(File(homeDir, "workspaces"), fileName))
            add(File(homeDir, mapped))
            add(File(homeDir, fileName))
            add(File(File(context.filesDir, "dots"), fileName))
            add(File(File(context.cacheDir, "shared"), fileName))
        }
        candidates.forEach { candidate -> accept(candidate)?.let { return it } }

        // Shallow lookup inside brain directories used by Antigravity CLI for generated images.
        val brainDirs = listOf(
            File(homeDir, ".gemini/antigravity/brain"),
            File(homeDir, ".gemini/antigravity-cli/brain"),
        )
        for (dir in brainDirs) {
            if (!dir.isDirectory) continue
            runCatching {
                dir.walkTopDown().maxDepth(4).firstOrNull { it.isFile && it.name == fileName }
            }.getOrNull()?.let { accept(it)?.let { valid -> return valid } }
        }
        return null
    }

    private fun calculateSampleSize(outW: Int, outH: Int, reqW: Int, reqH: Int): Int {
        var sample = 1
        if (outH > reqH || outW > reqW) {
            val halfH = outH / 2
            val halfW = outW / 2
            while ((halfH / sample) >= reqH && (halfW / sample) >= reqW) {
                sample *= 2
            }
        }
        val maxSingle = maxOf(reqW, reqH) * 2
        while ((outW / sample) > maxSingle || (outH / sample) > maxSingle) {
            sample *= 2
        }
        return sample
    }

    /** Applies EXIF orientation (rotate/flip) so generated or photographed images never appear inverted. */
    fun applyExifOrientation(bitmap: android.graphics.Bitmap, orientation: Int): android.graphics.Bitmap {
        val transform = exifOrientationTransform(orientation)
        if (transform.isIdentity) return bitmap
        val matrix = Matrix().apply {
            if (transform.degreesCw != 0f) postRotate(transform.degreesCw)
            if (transform.postFlipHorizontal) postScale(-1f, 1f)
        }
        return runCatching {
            val out = android.graphics.Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (out !== bitmap) bitmap.recycle()
            out
        }.getOrDefault(bitmap)
    }

    fun decodeSampledUprightBitmap(
        context: Context,
        source: String,
        reqWidth: Int,
        reqHeight: Int,
    ): ImageBitmap? = runCatching {
        if (isDataUri(source)) {
            val bytes = decodeDataUriBytes(source) ?: return@runCatching null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            val opts = BitmapFactory.Options().apply {
                inSampleSize = calculateSampleSize(bounds.outWidth, bounds.outHeight, reqWidth, reqHeight)
            }
            val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return@runCatching null
            val orientation = runCatching {
                ExifInterface(ByteArrayInputStream(bytes))
                    .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
            applyExifOrientation(raw, orientation).asImageBitmap()
        } else {
            val file = resolveImageFile(context, source) ?: return@runCatching null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            val opts = BitmapFactory.Options().apply {
                inSampleSize = calculateSampleSize(bounds.outWidth, bounds.outHeight, reqWidth, reqHeight)
            }
            val raw = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return@runCatching null
            val orientation = runCatching {
                ExifInterface(file.absolutePath)
                    .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
            applyExifOrientation(raw, orientation).asImageBitmap()
        }
    }.getOrNull()

    private fun loadSourceBytes(context: Context, source: String): Pair<String, ByteArray>? {
        if (isDataUri(source)) {
            val bytes = decodeDataUriBytes(source) ?: return null
            val ext = extensionOf(source).ifBlank { "png" }
            return "agy_image_${System.currentTimeMillis()}.$ext" to bytes
        }
        val file = resolveImageFile(context, source) ?: return null
        if (file.length() > MAX_DATA_URI_BYTES.toLong() * 2L) return null
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
        return file.name.ifBlank { "agy_image_${System.currentTimeMillis()}.png" } to bytes
    }

    suspend fun saveToPictures(context: Context, source: String): Result<String> = withContext(Dispatchers.IO) {
        val loaded = loadSourceBytes(context, source)
            ?: return@withContext Result.failure(
                IllegalStateException(AppLocalization.tr(context, "Image unavailable", "Imagem indisponível")),
            )
        val (fileName, bytes) = loaded
        val mime = mimeTypeForSource(fileName)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, mime)
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/AGY")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("MediaStore insert failed")
                try {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                        ?: error("Unable to open gallery stream")
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    context.contentResolver.update(uri, values, null, null)
                } catch (e: Exception) {
                    runCatching { context.contentResolver.delete(uri, null, null) }
                    throw e
                }
            } else {
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "AGY")
                dir.mkdirs()
                File(dir, fileName).writeBytes(bytes)
            }
            "Pictures/AGY/$fileName"
        }
    }

    suspend fun share(context: Context, source: String): Result<Unit> = withContext(Dispatchers.IO) {
        val loaded = loadSourceBytes(context, source)
            ?: return@withContext Result.failure(
                IllegalStateException(AppLocalization.tr(context, "Image unavailable", "Imagem indisponível")),
            )
        val (fileName, bytes) = loaded
        val ext = extensionOf(fileName).ifBlank { "png" }
        val mime = mimeTypeForSource(fileName)
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes).take(6)
            .joinToString("") { "%02x".format(it) }
        val shareDir = File(context.cacheDir, "shared").apply { mkdirs() }
        val staged = File(shareDir, "agy_img_$digest.$ext")
        runCatching {
            staged.writeBytes(bytes)
            val authority = "${context.packageName}.fileprovider"
            val uri = FileProvider.getUriForFile(context, authority, staged)
            withContext(Dispatchers.Main) {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, fileName)
                    clipData = ClipData.newRawUri(fileName, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val chooserTitle = AppLocalization.tr(context, "Share image", "Compartilhar imagem")
                context.startActivity(Intent.createChooser(intent, chooserTitle).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            }
        }
    }
}

private sealed interface DecodedImageState {
    data object Loading : DecodedImageState
    data class Ready(val bitmap: ImageBitmap) : DecodedImageState
    data object Remote : DecodedImageState
    data object Unavailable : DecodedImageState
}

@Composable
fun GeneratedImageCard(
    alt: String,
    source: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val c = LocalAppColors.current
    val isPt = AppLocalization.isPortuguese(context)
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp.dp
    val maxW = remember(screenWidthDp, density) { with(density) { screenWidthDp.roundToPx().coerceAtLeast(320) } }
    val maxH = remember(density) { with(density) { 420.dp.roundToPx().coerceAtLeast(320) } }
    var fullscreen by remember { mutableStateOf(false) }
    var busyAction by remember { mutableStateOf(false) }

    val state by produceState<DecodedImageState>(
        initialValue = DecodedImageState.Loading,
        key1 = source,
        key2 = maxW,
    ) {
        value = if (GeneratedImageSupport.isRemoteUrl(source)) {
            DecodedImageState.Remote
        } else {
            val bmp = withContext(Dispatchers.IO) {
                GeneratedImageSupport.decodeSampledUprightBitmap(context, source, maxW, maxH)
            }
            if (bmp != null) DecodedImageState.Ready(bmp) else DecodedImageState.Unavailable
        }
    }

    val cardShape = RoundedCornerShape(20.dp)
    val cardFill = if (c.isDark) Color(0xFF141D20).copy(alpha = 0.72f) else Color.White.copy(alpha = 0.76f)
    val cardRim = Brush.verticalGradient(
        if (c.isDark) {
            listOf(Color.White.copy(alpha = 0.22f), Brand.mint.copy(alpha = 0.18f))
        } else {
            listOf(Color.White.copy(alpha = 0.90f), c.connectedGreen.copy(alpha = 0.18f))
        },
    )
    val label = alt.ifBlank { GeneratedImageSupport.displayNameForSource(source) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(cardFill, cardShape)
            .border(0.9.dp, cardRim, cardShape),
    ) {
        when (val s = state) {
            DecodedImageState.Loading -> Box(
                Modifier.fillMaxWidth().height(170.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(26.dp),
                    strokeWidth = 2.4.dp,
                    color = c.connectedGreen,
                )
            }
            is DecodedImageState.Ready -> Image(
                bitmap = s.bitmap,
                contentDescription = label,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 160.dp, max = 380.dp)
                    .background(Color.Black.copy(alpha = if (c.isDark) 0.28f else 0.04f))
                    .plainClickable {
                        Haptics.light(context)
                        fullscreen = true
                    },
            )
            DecodedImageState.Remote -> Box(
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .plainClickable { ChatLinks.onLink?.invoke(source) },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Outlined.OpenInBrowser, null, Modifier.size(22.dp), tint = c.connectedGreen)
                    Column(Modifier.weight(1f)) {
                        Text(label, style = AppType.sans(13.5f, FontWeight.SemiBold, c.onSurface), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (isPt) "Toque para abrir a imagem no navegador" else "Tap to open image in browser",
                            style = AppType.sans(12f, color = c.onSurfaceVariant),
                        )
                    }
                }
            }
            DecodedImageState.Unavailable -> Box(
                Modifier.fillMaxWidth().padding(18.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Outlined.BrokenImage, null, Modifier.size(20.dp), tint = c.onSurfaceMuted)
                    Text(
                        if (isPt) "Imagem indisponível ou removida" else "Image unavailable or removed",
                        style = AppType.sans(13f, color = c.onSurfaceVariant),
                    )
                }
            }
        }

        if (state is DecodedImageState.Ready) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    label,
                    style = AppType.sans(12.5f, FontWeight.Medium, c.onSurfaceVariant),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    Modifier
                        .clip(CircleShape)
                        .background(c.connectedGreen.copy(alpha = if (c.isDark) 0.18f else 0.12f))
                        .plainClickable {
                            if (busyAction) return@plainClickable
                            busyAction = true
                            scope.launch {
                                val res = GeneratedImageSupport.saveToPictures(context, source)
                                busyAction = false
                                val msg = res.fold(
                                    onSuccess = { path -> if (isPt) "Salva em $path" else "Saved to $path" },
                                    onFailure = { e -> e.message ?: (if (isPt) "Erro ao salvar" else "Save failed") },
                                )
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Icons.Outlined.Download, null, Modifier.size(15.dp), tint = c.connectedGreen)
                    Text(if (isPt) "Salvar" else "Save", style = AppType.sans(11.5f, FontWeight.SemiBold, c.onSurface))
                }
                Row(
                    Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = if (c.isDark) 0.10f else 0.60f))
                        .plainClickable {
                            if (busyAction) return@plainClickable
                            busyAction = true
                            scope.launch {
                                val res = GeneratedImageSupport.share(context, source)
                                busyAction = false
                                res.onFailure { e ->
                                    Toast.makeText(
                                        context,
                                        e.message ?: (if (isPt) "Erro ao compartilhar" else "Share failed"),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Icons.Outlined.Share, null, Modifier.size(15.dp), tint = c.onSurface)
                    Text(if (isPt) "Enviar" else "Share", style = AppType.sans(11.5f, FontWeight.SemiBold, c.onSurface))
                }
            }
        }
    }

    val ready = state as? DecodedImageState.Ready
    if (fullscreen && ready != null) {
        GeneratedImageLightbox(
            bitmap = ready.bitmap,
            label = label,
            isPt = isPt,
            onSave = {
                scope.launch {
                    val res = GeneratedImageSupport.saveToPictures(context, source)
                    val msg = res.fold(
                        onSuccess = { path -> if (isPt) "Salva em $path" else "Saved to $path" },
                        onFailure = { e -> e.message ?: (if (isPt) "Erro ao salvar" else "Save failed") },
                    )
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            },
            onShare = {
                scope.launch {
                    GeneratedImageSupport.share(context, source).onFailure { e ->
                        Toast.makeText(
                            context,
                            e.message ?: (if (isPt) "Erro ao compartilhar" else "Share failed"),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            },
            onDismiss = { fullscreen = false },
        )
    }
}

@Composable
private fun GeneratedImageLightbox(
    bitmap: ImageBitmap,
    label: String,
    isPt: Boolean,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val next = (scale * zoom).coerceIn(1f, 4f)
                        scale = next
                        offset = if (next > 1f) offset + pan else Offset.Zero
                    }
                },
        ) {
            Image(
                bitmap = bitmap,
                contentDescription = label,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .align(Alignment.Center)
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y,
                    ),
            )

            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    label,
                    style = AppType.sans(14f, FontWeight.SemiBold, Color.White),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                )
                GlassCircleButton(
                    size = 40.dp,
                    onClick = onDismiss,
                    contentDescription = if (isPt) "Fechar" else "Close",
                ) {
                    Icon(Icons.Filled.Close, null, Modifier.size(20.dp), tint = Color.White)
                }
            }

            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    Modifier
                        .glass(CircleShape)
                        .plainClickable(onClick = onSave)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Download, null, Modifier.size(18.dp), tint = Brand.mint)
                    Spacer(Modifier.width(6.dp))
                    Text(if (isPt) "Salvar" else "Save", style = AppType.sans(13.5f, FontWeight.SemiBold, Color.White))
                }
                Row(
                    Modifier
                        .glass(CircleShape)
                        .plainClickable(onClick = onShare)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Share, null, Modifier.size(18.dp), tint = Color.White)
                    Spacer(Modifier.width(6.dp))
                    Text(if (isPt) "Compartilhar" else "Share", style = AppType.sans(13.5f, FontWeight.SemiBold, Color.White))
                }
            }
        }
    }
}
