package moe.n4tsu.agyremote.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.androidworkspace.ui.theme.AntigravityLogo
import moe.n4tsu.agyremote.BuildConfig
import moe.n4tsu.agyremote.R
import moe.n4tsu.agyremote.ui.components.glass
import moe.n4tsu.agyremote.ui.theme.AppType
import moe.n4tsu.agyremote.ui.theme.LocalAppColors

@Composable
internal fun AboutAgyPage(onBack: () -> Unit) {
    val c = LocalAppColors.current
    val links = LocalUriHandler.current
    fun open(repo: String) { runCatching { links.openUri(repo) } }
    SheetBar(stringResource(R.string.about), onBack = onBack)
    Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(vertical = 16.dp)) {
        val hero = RoundedCornerShape(30.dp)
        Column(
            Modifier.padding(horizontal = 20.dp).fillMaxWidth().glass(hero).clip(hero)
                .background(Brush.linearGradient(listOf(c.connectedGreen.copy(alpha = 0.20f),
                    c.connectedGreen.copy(alpha = 0.015f), c.connectedGreen.copy(alpha = 0.10f))))
                .padding(horizontal = 18.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AntigravityLogo(size = 68.dp)
            Text("AGY", style = AppType.sans(34f, FontWeight.Bold, c.onSurface).copy(letterSpacing = (-1).sp))
            Text("v${BuildConfig.VERSION_NAME}  ·  ${BuildConfig.VERSION_CODE}",
                style = AppType.mono(13f, color = c.connectedGreen))
            Text(stringResource(R.string.about_tagline), style = AppType.sans(16f, FontWeight.Medium, c.onSurface),
                textAlign = TextAlign.Center)
        }
        SectionHeader(stringResource(R.string.about_origin))
        Text(stringResource(R.string.about_story), Modifier.padding(horizontal = 28.dp),
            style = AppType.sans(16f, color = c.onSurface).copy(lineHeight = 23.sp))
        SectionHeader(stringResource(R.string.about_projects))
        Group(listOf(
            { SheetRow("AGY", ImageVector.vectorResource(R.drawable.ic_github_mark),
                chevron = true, onClick = { open(REPO_URL) }) },
            { SheetRow("Android Workspace", ImageVector.vectorResource(R.drawable.ic_github_mark),
                chevron = true, onClick = { open("https://github.com/theandroidlord/Android-Workspace") }) },
            { SheetRow("Antigravity AGY Remote", ImageVector.vectorResource(R.drawable.ic_github_mark),
                chevron = true, onClick = { open("https://github.com/NarYuki/agy-remote") }) },
        ))
        SectionFooter(stringResource(R.string.app_credits))
    }
}
