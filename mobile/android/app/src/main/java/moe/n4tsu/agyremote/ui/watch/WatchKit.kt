package moe.n4tsu.agyremote.ui.watch

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.n4tsu.agyremote.R

internal val Mint = Color(0xFF6EE7A0)
internal val Ink = Color(0xFFF3F8F6)
internal val Muted = Color(0xFFB7C7C1)
internal val Face = FontFamily(Font(R.font.product_sans_regular), Font(R.font.product_sans_bold, FontWeight.Bold))

// All controls scroll into the inscribed safe area, even with the IME visible.
internal fun watchInset(width: Int, round: Boolean) =
    if (round) (width * 0.15f).toInt() else (width / 22).coerceIn(5, 14)

@Composable
internal fun Label(text: String, color: Color = Ink, bold: Boolean = false,
                   size: Int = 14, center: Boolean = false, lines: Int = Int.MAX_VALUE,
                   modifier: Modifier = Modifier) {
    Text(text, modifier, color = color, fontSize = size.sp, lineHeight = (size + 3).sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, fontFamily = Face,
        textAlign = if (center) TextAlign.Center else TextAlign.Start, maxLines = lines,
        overflow = TextOverflow.Ellipsis)
}

internal fun Modifier.watchGlass(active: Boolean = false): Modifier {
    val shape = RoundedCornerShape(20.dp)
    val shade = if (active) Color(0xFF17432F) else Color(0xFF151A1C)
    return clip(shape).background(shade)
        .background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.06f), Color.Transparent)))
        .border(1.dp, if (active) Mint.copy(alpha = 0.52f) else Color.White.copy(alpha = 0.10f), shape)
}

@Composable
internal fun Action(title: String, icon: ImageVector? = null, selected: Boolean = false,
                    detail: String? = null, enabled: Boolean = true, click: () -> Unit) {
    val cfg = LocalConfiguration.current
    val narrow = cfg.screenWidthDp - 2 * watchInset(cfg.screenWidthDp, cfg.isScreenRound) < 140 * cfg.fontScale
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).watchGlass(selected)
        .clickable(enabled = enabled, onClick = click).padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null && !narrow) Icon(icon, null, Modifier.size(17.dp), tint = if (enabled) Mint else Muted)
        Column(Modifier.weight(1f)) {
            Label(title, if (!enabled) Muted else if (selected) Mint else Ink, bold = true, size = if (narrow) 13 else 14, lines = 3, center = narrow, modifier = Modifier.fillMaxWidth())
            if (!detail.isNullOrBlank()) Label(detail, Muted, size = 12, lines = 2, center = narrow, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
internal fun Header(title: String, back: () -> Unit) {
    val small = LocalConfiguration.current.screenWidthDp <= 180
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp)
        .clip(RoundedCornerShape(18.dp)).clickable(onClick = back).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar", Modifier.size(18.dp), tint = Mint)
        Label(title, bold = true, size = if (small) 14 else 16, modifier = Modifier.weight(1f))
    }
}

@Composable
internal fun Page(title: String? = null, back: () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    val cfg = LocalConfiguration.current
    val pad = watchInset(cfg.screenWidthDp, cfg.isScreenRound).dp
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(horizontal = pad, vertical = if (cfg.isScreenRound) pad else 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (title != null) Header(title, back)
        content()
    }
}

@Composable
internal fun Entry(text: String, hint: String, secret: Boolean = false,
                   onGo: (() -> Unit)? = null, change: (String) -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    BasicTextField(text, change,
        Modifier.fillMaxWidth().heightIn(min = 46.dp).watchGlass().padding(11.dp),
        singleLine = secret, maxLines = if (secret) 1 else 4,
        textStyle = TextStyle(color = Ink, fontSize = 15.sp, lineHeight = 18.sp),
        cursorBrush = SolidColor(Mint),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (secret) KeyboardType.Password else KeyboardType.Text,
            autoCorrectEnabled = !secret,
            imeAction = if (onGo == null) ImeAction.Done else ImeAction.Send),
        keyboardActions = KeyboardActions(onDone = { keyboard?.hide() }, onSend = {
            keyboard?.hide()
            onGo?.invoke()
        }),
        decorationBox = { field ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (text.isEmpty()) Label(hint, Muted)
                field()
            }
        })
}
