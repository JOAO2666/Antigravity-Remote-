package moe.n4tsu.agyremote.ui.components

import android.graphics.BitmapFactory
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
import java.io.File
import java.util.Locale

private object AvatarBitmapCache {
    private val cache = LruCache<String, ImageBitmap>(12)

    fun get(key: String): ImageBitmap? = synchronized(cache) { cache.get(key) }
    fun put(key: String, bmp: ImageBitmap) = synchronized(cache) { cache.put(key, bmp) }
}

/** Loads a local avatar image file asynchronously with safe downsampling and caching. */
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
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(cleanPath, bounds)
                var sample = 1
                while (bounds.outWidth / sample > 512 || bounds.outHeight / sample > 512) {
                    sample *= 2
                }
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                BitmapFactory.decodeFile(cleanPath, opts)?.asImageBitmap()
            }.getOrNull()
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
