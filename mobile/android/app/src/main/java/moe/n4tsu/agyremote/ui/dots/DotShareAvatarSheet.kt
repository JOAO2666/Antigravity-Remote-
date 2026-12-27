package moe.n4tsu.agyremote.ui.dots

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.n4tsu.agyremote.ui.chat.HomePrompts
import moe.n4tsu.agyremote.ui.components.AccountAvatar
import moe.n4tsu.agyremote.ui.components.GlassPillButton
import moe.n4tsu.agyremote.ui.components.decodeExifAwareBitmap
import moe.n4tsu.agyremote.ui.sheets.AppSheet
import moe.n4tsu.agyremote.ui.sheets.SheetBar
import moe.n4tsu.agyremote.ui.theme.AppType
import moe.n4tsu.agyremote.ui.theme.Brand
import moe.n4tsu.agyremote.ui.theme.LocalAppColors
import java.io.File
import java.io.FileOutputStream

private data class ShareCardStyle(
    val bgTop: Color,
    val bgBottom: Color,
    val bgTopArgb: Int,
    val bgBottomArgb: Int,
    val bubbleColor: Color,
    val bubbleArgb: Int,
    val textColor: Color,
    val textArgb: Int,
    val ringColor: Color,
    val ringArgb: Int,
)

private val SHARE_CARD_STYLES = listOf(
    // 1. Muse Warm Cream
    ShareCardStyle(
        bgTop = Color(0xFFF3EFE6),
        bgBottom = Color(0xFFE7E0D2),
        bgTopArgb = 0xFFF3EFE6.toInt(),
        bgBottomArgb = 0xFFE7E0D2.toInt(),
        bubbleColor = Color(0xFFFFFFFF),
        bubbleArgb = 0xFFFFFFFF.toInt(),
        textColor = Color(0xFF181A1C),
        textArgb = 0xFF181A1C.toInt(),
        ringColor = Color(0xFF15803D),
        ringArgb = 0xFF15803D.toInt(),
    ),
    // 2. AGY Liquid Emerald Night
    ShareCardStyle(
        bgTop = Color(0xFF0B241D),
        bgBottom = Color(0xFF071412),
        bgTopArgb = 0xFF0B241D.toInt(),
        bgBottomArgb = 0xFF071412.toInt(),
        bubbleColor = Color(0xFF15382E),
        bubbleArgb = 0xFF15382E.toInt(),
        textColor = Color(0xFFF0FDF4),
        textArgb = 0xFFF0FDF4.toInt(),
        ringColor = Brand.mint,
        ringArgb = 0xFF6EE7B7.toInt(),
    ),
    // 3. Cyber Mint Aurora
    ShareCardStyle(
        bgTop = Color(0xFF0E2936),
        bgBottom = Color(0xFF091720),
        bgTopArgb = 0xFF0E2936.toInt(),
        bgBottomArgb = 0xFF091720.toInt(),
        bubbleColor = Color(0xFF163A4A),
        bubbleArgb = 0xFF163A4A.toInt(),
        textColor = Color(0xFFE0F2FE),
        textArgb = 0xFFE0F2FE.toInt(),
        ringColor = Color(0xFF5EEAD4),
        ringArgb = 0xFF5EEAD4.toInt(),
    ),
    // 4. Charcoal Gold Minimal
    ShareCardStyle(
        bgTop = Color(0xFF202124),
        bgBottom = Color(0xFF131416),
        bgTopArgb = 0xFF202124.toInt(),
        bgBottomArgb = 0xFF131416.toInt(),
        bubbleColor = Color(0xFF2D3035),
        bubbleArgb = 0xFF2D3035.toInt(),
        textColor = Color(0xFFF8FAFC),
        textArgb = 0xFFF8FAFC.toInt(),
        ringColor = Brand.mint,
        ringArgb = 0xFF6EE7B7.toInt(),
    ),
)

/**
 * Muse-inspired "Compartilhar meu avatar" sheet with a 4-card pager carousel and PNG card export.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DotShareAvatarSheet(
    dotName: String,
    accountName: String?,
    avatarPath: String?,
    isPt: Boolean,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = LocalAppColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(pageCount = { SHARE_CARD_STYLES.size })

    val shortOwner = remember(accountName) { HomePrompts.formatShortDisplayName(accountName) }
    val greetingText = remember(dotName, shortOwner, isPt) {
        if (isPt) {
            val ownerPart = if (!shortOwner.isNullOrBlank() && !shortOwner.equals(dotName, ignoreCase = true)) {
                " de $shortOwner"
            } else ""
            "Oi! Sou $dotName, agente da IA pessoal$ownerPart. Crie o seu no AGY."
        } else {
            val ownerPart = if (!shortOwner.isNullOrBlank() && !shortOwner.equals(dotName, ignoreCase = true)) {
                " for $shortOwner"
            } else ""
            "Hi! I'm $dotName, a personal AI agent$ownerPart. Build yours in AGY."
        }
    }

    fun shareCurrentCard() {
        val style = SHARE_CARD_STYLES[pagerState.currentPage]
        scope.launch {
            val uri = withContext(Dispatchers.IO) {
                runCatching {
                    val file = renderShareCardPng(
                        context = context,
                        style = style,
                        greeting = greetingText,
                        dotName = dotName,
                        avatarPath = avatarPath,
                    )
                    FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
                }.getOrNull()
            }
            if (uri == null) {
                onToast(if (isPt) "Erro ao gerar cartão" else "Could not render avatar card")
                return@launch
            }
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, greetingText)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching {
                context.startActivity(Intent.createChooser(send, dotName))
            }
        }
    }

    AppSheet(onDismiss, fitContent = true) {
        SheetBar(
            title = if (isPt) "Compartilhar meu avatar" else "Share my avatar",
            onDone = onDismiss,
        )
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(top = 8.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            HorizontalPager(
                state = pagerState,
                contentPadding = PaddingValues(horizontal = 34.dp),
                pageSpacing = 14.dp,
                modifier = Modifier.fillMaxWidth(),
            ) { page ->
                val style = SHARE_CARD_STYLES[page]
                val cardShape = RoundedCornerShape(28.dp)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .height(350.dp)
                        .clip(cardShape)
                        .background(Brush.verticalGradient(listOf(style.bgTop, style.bgBottom)))
                        .border(1.dp, style.ringColor.copy(alpha = 0.28f), cardShape)
                        .padding(horizontal = 22.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    // Speech bubble
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(style.bubbleColor)
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = greetingText,
                            style = AppType.sans(14.5f, FontWeight.Medium, style.textColor).copy(lineHeight = 20.sp),
                            textAlign = TextAlign.Center,
                        )
                    }

                    // Upright EXIF-safe circular avatar
                    AccountAvatar(
                        avatarPath = avatarPath,
                        displayName = dotName,
                        size = 162.dp,
                        ringColor = style.ringColor,
                        ringWidth = 2.5.dp,
                    )

                    Text(
                        text = "AGY · Dots",
                        style = AppType.mono(11.5f, FontWeight.SemiBold, style.ringColor),
                    )
                }
            }

            // Pager dots
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                repeat(SHARE_CARD_STYLES.size) { i ->
                    val active = pagerState.currentPage == i
                    Box(
                        Modifier
                            .size(if (active) 8.dp else 6.dp)
                            .clip(CircleShape)
                            .background(if (active) c.onSurface else c.onSurfaceVariant.copy(alpha = 0.35f)),
                    )
                }
            }

            GlassPillButton(
                text = if (isPt) "Compartilhar" else "Share",
                icon = Icons.Outlined.IosShare,
                filled = true,
                onClick = ::shareCurrentCard,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp)
                    .height(48.dp),
            )
        }
    }
}

private fun renderShareCardPng(
    context: Context,
    style: ShareCardStyle,
    greeting: String,
    dotName: String,
    avatarPath: String?,
): File {
    val w = 960
    val h = 1160
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)

    // Card background
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            style.bgTopArgb, style.bgBottomArgb,
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), 72f, 72f, bgPaint)

    // Speech bubble
    val bubbleRect = RectF(84f, 86f, (w - 84).toFloat(), 336f)
    val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = style.bubbleArgb }
    canvas.drawRoundRect(bubbleRect, 56f, 56f, bubblePaint)
    val tail = Path().apply {
        moveTo(w / 2f - 28f, bubbleRect.bottom - 2f)
        lineTo(w / 2f + 28f, bubbleRect.bottom - 2f)
        lineTo(w / 2f, bubbleRect.bottom + 34f)
        close()
    }
    canvas.drawPath(tail, bubblePaint)

    val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = style.textArgb
        textSize = 38f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }
    val textWidth = (bubbleRect.width() - 96f).toInt()
    val sl = StaticLayout.Builder
        .obtain(greeting, 0, greeting.length, textPaint, textWidth)
        .setAlignment(Layout.Alignment.ALIGN_CENTER)
        .setLineSpacing(4f, 1.12f)
        .build()
    canvas.save()
    canvas.translate(bubbleRect.left + 48f, bubbleRect.centerY() - sl.height / 2f)
    sl.draw(canvas)
    canvas.restore()

    // Circular avatar (EXIF-normalized!)
    val cx = w / 2f
    val cy = 690f
    val radius = 248f
    val avatarBmp = avatarPath?.let { decodeExifAwareBitmap(it, maxDim = 640) }
    if (avatarBmp != null) {
        val scaled = centerCropSquare(avatarBmp, (radius * 2).toInt())
        val avatarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        canvas.save()
        canvas.translate(cx - radius, cy - radius)
        canvas.drawCircle(radius, radius, radius, avatarPaint)
        canvas.restore()
        if (scaled !== avatarBmp) scaled.recycle()
        avatarBmp.recycle()
    } else {
        val fallbackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF10372A.toInt() }
        canvas.drawCircle(cx, cy, radius, fallbackPaint)
        val initPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = style.ringArgb
            textSize = 148f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val initials = dotName.trim().take(2).uppercase()
        canvas.drawText(initials, cx, cy + 52f, initPaint)
    }

    val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = style.ringArgb
        this.style = Paint.Style.STROKE
        strokeWidth = 8f
    }
    canvas.drawCircle(cx, cy, radius + 12f, ringPaint)

    val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = style.ringArgb
        textSize = 32f
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    canvas.drawText("AGY · Dots", cx, (h - 72).toFloat(), brandPaint)

    val outDir = File(context.cacheDir, "exports").apply { mkdirs() }
    val outFile = File(outDir, "agy-dot-avatar.png")
    FileOutputStream(outFile).use { fos ->
        bmp.compress(Bitmap.CompressFormat.PNG, 95, fos)
    }
    bmp.recycle()
    return outFile
}

private fun centerCropSquare(src: Bitmap, side: Int): Bitmap {
    val minSide = minOf(src.width, src.height).coerceAtLeast(1)
    val x = ((src.width - minSide) / 2).coerceAtLeast(0)
    val y = ((src.height - minSide) / 2).coerceAtLeast(0)
    val cropped = Bitmap.createBitmap(src, x, y, minSide, minSide)
    val scaled = Bitmap.createScaledBitmap(cropped, side, side, true)
    if (cropped !== src && cropped !== scaled) cropped.recycle()
    return scaled
}
