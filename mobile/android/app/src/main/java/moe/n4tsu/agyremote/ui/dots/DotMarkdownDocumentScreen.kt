package moe.n4tsu.agyremote.ui.dots

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.n4tsu.agyremote.ui.chat.MarkdownView
import moe.n4tsu.agyremote.ui.components.AppMenu
import moe.n4tsu.agyremote.ui.components.AppMenuAlign
import moe.n4tsu.agyremote.ui.components.AppMenuHost
import moe.n4tsu.agyremote.ui.components.GlassCircleButton
import moe.n4tsu.agyremote.ui.components.ProvideGlass
import moe.n4tsu.agyremote.ui.components.glass
import moe.n4tsu.agyremote.ui.components.glassSource
import moe.n4tsu.agyremote.ui.components.plainClickable
import moe.n4tsu.agyremote.ui.sheets.SheetColors
import moe.n4tsu.agyremote.ui.theme.AppType
import moe.n4tsu.agyremote.ui.theme.LocalAppColors
import java.io.ByteArrayOutputStream
import java.io.File

enum class DotDocumentKind(val fileName: String) {
    MEMORY("MEMORY.md"),
    SOUL("SOUL.md"),
    IDENTITY("IDENTITY.md");

    fun aboutBody(isPt: Boolean): String = when (this) {
        MEMORY -> if (isPt) {
            "Esta é a memória de longo prazo do seu Dot. Ela guarda os fatos e preferências duradouros sobre você, seus projetos e sua rotina, aprendidos continuamente nas suas conversas. O Dot lê este arquivo no início de cada conversa. Você pode editar qualquer coisa aqui, colar sua memória ou pedir ao Dot para esquecer algo. Esta nota não faz parte do arquivo."
        } else {
            "This is your Dot's long-term memory. It holds lasting facts and preferences learned over time from your conversations. Your Dot reads it at the start of each turn. You can edit anything here, paste your memory, or ask your Dot to forget something. This note is not part of the file."
        }
        SOUL -> if (isPt) {
            "Esta é a persona do seu Dot. Ela define os valores e hábitos que ele mantém em todas as conversas e tarefas 24h. Começa a partir de um modelo padrão, pode evoluir com o tempo e avisa você quando muda. Você pode editá-la a qualquer momento. Esta nota não faz parte do arquivo."
        } else {
            "This is your Dot's persona. It sets out the values and habits it holds in every conversation and 24h task. It starts from a template, may refine over time, and tells you when it changes. You can edit it at any time. This note is not part of the file."
        }
        IDENTITY -> if (isPt) {
            "Este é o cartão de identidade do seu Dot (nome, caráter, vibe e emoji). Ele é independente da sua conta Google/Antigravity principal, então personalizar aqui não altera sua conta. Esta nota não faz parte do arquivo."
        } else {
            "This is your Dot's identity card (name, character, vibe, and emoji). It is independent of your primary Google/Antigravity account. This note is not part of the file."
        }
    }
}

/**
 * Full-screen Muse-inspired Markdown reader & monospace editor for `MEMORY.md`, `SOUL.md`, and `IDENTITY.md`,
 * with right-to-left slide navigation, "Sobre este arquivo" header note, and `⋯` actions
 * (Compartilhar, Copiar, Colar, Salvar no Google Drive, Baixar como PDF, Baixar, Excluir).
 */
@Composable
fun DotMarkdownDocumentScreen(
    kind: DotDocumentKind,
    initialText: String,
    isPt: Boolean,
    isThinking: Boolean,
    onSave: (String) -> Unit,
    onResetOrClear: () -> String,
    onToast: (String) -> Unit,
    onBack: () -> Unit,
) {
    val c = LocalAppColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var content by remember(kind, initialText) { mutableStateOf(initialText) }
    var isEditing by remember { mutableStateOf(false) }
    var editDraft by remember { mutableStateOf(initialText) }
    var menuOpen by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    BackHandler {
        if (isEditing) {
            isEditing = false
        } else {
            onBack()
        }
    }

    val mdSaver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(content.toByteArray(Charsets.UTF_8))
                    } != null
                }.getOrDefault(false)
            }
            onToast(
                if (ok) (if (isPt) "${kind.fileName} salvo" else "Saved ${kind.fileName}")
                else (if (isPt) "Falha ao salvar arquivo" else "Failed to save file"),
            )
        }
    }

    val pdfSaver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val pdfBytes = renderMarkdownToPdfBytes(kind.fileName, content)
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(pdfBytes)
                    } != null
                }.getOrDefault(false)
            }
            onToast(
                if (ok) (if (isPt) "PDF baixado com sucesso" else "PDF downloaded")
                else (if (isPt) "Falha ao gerar PDF" else "Failed to export PDF"),
            )
        }
    }

    fun shareDocument(targetPackage: String? = null) {
        scope.launch {
            val uri = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                    val f = File(dir, kind.fileName)
                    f.writeText(content, Charsets.UTF_8)
                    FileProvider.getUriForFile(context, context.packageName + ".fileprovider", f)
                }.getOrNull()
            }
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/markdown"
                putExtra(Intent.EXTRA_SUBJECT, kind.fileName)
                putExtra(Intent.EXTRA_TEXT, content)
                if (uri != null) {
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                if (targetPackage != null) setPackage(targetPackage)
            }
            runCatching {
                if (targetPackage != null && intent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(intent)
                } else {
                    intent.setPackage(null)
                    context.startActivity(Intent.createChooser(intent, kind.fileName))
                }
            }.onFailure {
                onToast(if (isPt) "Não foi possível abrir o compartilhamento" else "Could not share file")
            }
        }
    }

    fun copyToClipboard() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(kind.fileName, content))
        onToast(if (isPt) "Copiado para a área de transferência" else "Copied to clipboard")
    }

    fun pasteFromClipboard() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val pasted = cm?.primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)
            ?.coerceToText(context)
            ?.toString()
            ?.trim()
            .orEmpty()
        if (pasted.isEmpty()) {
            onToast(if (isPt) "A área de transferência está vazia" else "Clipboard is empty")
            return
        }
        content = pasted
        editDraft = pasted
        onSave(pasted)
        onToast(if (isPt) "${kind.fileName} atualizado da área de transferência" else "Imported from clipboard")
    }

    ProvideGlass(null) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.matchParentSize().glassSource().background(c.surface))
            DotsBackdrop(
                isThinking = isThinking,
                hasMessages = true,
                modifier = Modifier.matchParentSize(),
            )

            AppMenuHost(Modifier.fillMaxSize(), base = c.surface) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .imePadding()
                        .navigationBarsPadding(),
                ) {
                    // Header Bar
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        GlassCircleButton(
                            size = 44.dp,
                            onClick = { if (isEditing) isEditing = false else onBack() },
                            contentDescription = if (isPt) "Voltar" else "Back",
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, null, Modifier.size(21.dp), tint = c.onSurface)
                        }

                        Text(
                            text = kind.fileName,
                            style = AppType.sans(18f, FontWeight.Bold, c.onSurface),
                        )

                        if (isEditing) {
                            GlassCircleButton(
                                size = 44.dp,
                                onClick = {
                                    val clean = editDraft.trim()
                                    content = clean
                                    onSave(clean)
                                    isEditing = false
                                    onToast(if (isPt) "${kind.fileName} salvo" else "Saved ${kind.fileName}")
                                },
                                contentDescription = if (isPt) "Salvar" else "Save",
                            ) {
                                Icon(Icons.Outlined.Check, null, Modifier.size(22.dp), tint = c.connectedGreen)
                            }
                        } else {
                            Box {
                                Row(
                                    Modifier
                                        .height(44.dp)
                                        .glass(CircleShape)
                                        .padding(horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .plainClickable {
                                                editDraft = content
                                                isEditing = true
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(Icons.Outlined.Edit, if (isPt) "Editar" else "Edit", Modifier.size(19.dp), tint = c.onSurface)
                                    }
                                    Box(
                                        Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .plainClickable { menuOpen = true },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(Icons.Outlined.MoreHoriz, if (isPt) "Mais opções" else "More", Modifier.size(20.dp), tint = c.onSurface)
                                    }
                                }

                                AppMenu(
                                    expanded = menuOpen,
                                    onDismiss = { menuOpen = false },
                                    align = AppMenuAlign.END,
                                    width = 246.dp,
                                ) {
                                    item(if (isPt) "Compartilhar" else "Share", Icons.Outlined.IosShare) {
                                        shareDocument(null)
                                    }
                                    item(if (isPt) "Copiar" else "Copy", Icons.Outlined.ContentCopy) {
                                        copyToClipboard()
                                    }
                                    item(if (isPt) "Colar da área de transferência" else "Paste from clipboard", Icons.Outlined.ContentPaste) {
                                        pasteFromClipboard()
                                    }
                                    item(if (isPt) "Salvar no Google Drive" else "Save to Google Drive", Icons.Outlined.CloudUpload) {
                                        shareDocument("com.google.android.apps.docs")
                                    }
                                    item(if (isPt) "Baixar como PDF" else "Download as PDF", Icons.Outlined.PictureAsPdf) {
                                        val base = kind.fileName.removeSuffix(".md") + ".pdf"
                                        runCatching { pdfSaver.launch(base) }
                                    }
                                    item(if (isPt) "Baixar" else "Download", Icons.Outlined.Download) {
                                        runCatching { mdSaver.launch(kind.fileName) }
                                    }
                                    section()
                                    item(
                                        title = if (isPt) "Excluir" else "Delete",
                                        icon = Icons.Outlined.Delete,
                                        destructive = true,
                                    ) {
                                        confirmClear = true
                                    }
                                }
                            }
                        }
                    }

                    if (isEditing) {
                        Column(
                            Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                        ) {
                            BasicTextField(
                                value = editDraft,
                                onValueChange = { editDraft = it },
                                textStyle = AppType.mono(14.5f, color = c.onSurface).copy(lineHeight = 22.sp),
                                cursorBrush = SolidColor(c.connectedGreen),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 36.dp),
                            )
                        }
                    } else {
                        Column(
                            Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 20.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                        ) {
                            // Muse-style italic blockquote callout ("Sobre este arquivo. ...")
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    Modifier
                                        .width(3.dp)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(c.onSurfaceVariant.copy(alpha = 0.45f)),
                                )
                                val aboutTitle = if (isPt) "Sobre este arquivo. " else "About this file. "
                                val annotated = remember(kind, isPt, c.onSurfaceVariant) {
                                    buildAnnotatedString {
                                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic)) {
                                            append(aboutTitle)
                                        }
                                        withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                                            append(kind.aboutBody(isPt))
                                        }
                                    }
                                }
                                Text(
                                    text = annotated,
                                    style = AppType.sans(14.5f, color = c.onSurfaceVariant).copy(lineHeight = 21.sp),
                                    modifier = Modifier.weight(1f),
                                )
                            }

                            MarkdownView(
                                text = content.ifBlank { "# ${kind.fileName}" },
                                modifier = Modifier.fillMaxWidth(),
                            )

                            Spacer(Modifier.height(32.dp))
                        }
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = SheetColors.background,
            title = {
                Text(
                    if (isPt) "Redefinir ${kind.fileName}?" else "Reset ${kind.fileName}?",
                    style = AppType.sans(17f, FontWeight.SemiBold, c.onSurface),
                )
            },
            text = {
                Text(
                    if (isPt) "Isso removerá as anotações atuais deste arquivo e restaurará o modelo inicial."
                    else "This clears current entries in this file and restores the clean template.",
                    style = AppType.sans(14f, color = c.onSurfaceVariant),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val fresh = onResetOrClear()
                        content = fresh
                        editDraft = fresh
                        confirmClear = false
                        onToast(if (isPt) "${kind.fileName} redefinido" else "${kind.fileName} reset")
                    },
                ) {
                    Text(if (isPt) "Excluir" else "Delete", color = c.errorRed, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text(if (isPt) "Cancelar" else "Cancel", color = c.onSurfaceVariant)
                }
            },
        )
    }
}

private fun renderMarkdownToPdfBytes(title: String, markdown: String): ByteArray {
    val doc = PdfDocument()
    val pageWidth = 595 // A4 @ 72 DPI
    val pageHeight = 842
    val margin = 46
    val contentWidth = pageWidth - margin * 2

    val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.rgb(24, 28, 32)
        textSize = 11.5f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }
    val headerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.rgb(16, 122, 87)
        textSize = 9.5f
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }

    val fullText = markdown.ifBlank { "# $title" }
    val layout = StaticLayout.Builder
        .obtain(fullText, 0, fullText.length, bodyPaint, contentWidth)
        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .setLineSpacing(3f, 1.15f)
        .setIncludePad(false)
        .build()

    val usableHeight = pageHeight - margin * 2 - 20
    var lineIndex = 0
    var pageNumber = 1

    try {
        while (lineIndex < layout.lineCount) {
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
            val page = doc.startPage(pageInfo)
            val canvas = page.canvas

            canvas.drawText("AGY Dot · $title (p. $pageNumber)", margin.toFloat(), (margin - 12).toFloat(), headerPaint)

            val startTop = layout.getLineTop(lineIndex)
            var endLine = lineIndex
            while (endLine + 1 < layout.lineCount &&
                layout.getLineBottom(endLine + 1) - startTop <= usableHeight
            ) {
                endLine++
            }
            val sliceBottom = layout.getLineBottom(endLine)

            canvas.save()
            canvas.translate(margin.toFloat(), (margin + 8).toFloat())
            canvas.clipRect(0, 0, contentWidth, sliceBottom - startTop)
            canvas.translate(0f, -startTop.toFloat())
            layout.draw(canvas)
            canvas.restore()

            doc.finishPage(page)
            lineIndex = endLine + 1
            pageNumber++
        }
        val out = ByteArrayOutputStream()
        doc.writeTo(out)
        return out.toByteArray()
    } finally {
        doc.close()
    }
}
