package com.androidworkspace.runtime

import android.content.Context
import android.system.Os
import com.androidworkspace.service.AgySessionService
import com.androidworkspace.service.ChatLogger
import com.androidworkspace.ui.i18n.AppLocalization
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.GZIPInputStream

sealed class PluginAuthPhase {
    data object Idle : PluginAuthPhase()
    data class Preparing(
        val pluginId: String,
        val pluginName: String,
        val statusLabel: String
    ) : PluginAuthPhase()
    data class AwaitingBrowser(
        val pluginId: String,
        val pluginName: String,
        val url: String,
        val deviceCode: String? = null,
        val statusLabel: String,
        val allowsCodePaste: Boolean = true,
        val lastCliLine: String? = null
    ) : PluginAuthPhase()
    data class SubmittingCode(
        val pluginId: String,
        val pluginName: String,
        val statusLabel: String
    ) : PluginAuthPhase()
    data class Completed(
        val pluginId: String,
        val pluginName: String,
        val message: String
    ) : PluginAuthPhase()
    data class Error(
        val pluginId: String,
        val pluginName: String,
        val message: String,
        val canRetry: Boolean = true
    ) : PluginAuthPhase()
}

internal data class McpRowMatch(
    val offsetFromSelected: Int,
    val isAlreadyAuthed: Boolean,
    val needsAuth: Boolean
)

/**
 * Orchestrates headless PTY-backed installation and OAuth / device-code authentication
 * for Antigravity Marketplace plugins (Google Workspace, GitHub, and partner MCP servers).
 */
class PluginAuthPtyManager(context: Context) {

    private val appContext = context.applicationContext
    private val logger = ChatLogger.getInstance(appContext)
    private val bootstrapper = EnvironmentBootstrapper(appContext)
    private val glibcManager = GlibcSymlinkManager(appContext)
    private val processManager = AgyProcessManager(glibcManager, bootstrapper)
    private val homeDir = bootstrapper.homeDir

    private val sessionMutex = Mutex()
    private val generationCounter = AtomicLong(0L)
    private val bufferLock = Any()
    private val outputBuffer = StringBuilder()

    @Volatile
    private var activeSession: PtySession? = null
    private var activePluginId: String = ""
    private var activePluginName: String = ""
    private var launchJob: Job? = null
    private var outputJob: Job? = null
    private var watcherJob: Job? = null
    private var submitJob: Job? = null
    private var automationJob: Job? = null
    private var preparingWatchdogJob: Job? = null

    private val _phase = MutableStateFlow<PluginAuthPhase>(PluginAuthPhase.Idle)
    val phase: StateFlow<PluginAuthPhase> = _phase.asStateFlow()

    @Volatile
    private var lastSubmittedUrl: String? = null

    @Volatile
    private var ghEnterSent = false

    @Volatile
    private var slashCommandSent = false

    @Volatile
    private var pluginFilterTyped = false

    @Volatile
    private var pluginExpanded = false

    @Volatile
    private var signInTriggered = false

    @Volatile
    private var mcpRowSelected = false

    @Volatile
    private var mcpAuthTriggered = false

    @Volatile
    private var activeWatchCheck: (() -> Boolean)? = null

    private val lastStartupConfirmAtMs = AtomicLong(0L)

    fun recheckOnAppResume() {
        val check = activeWatchCheck ?: return
        runCatching { check() }
    }

    fun resetToIdle() {
        terminate()
        _phase.value = PluginAuthPhase.Idle
    }

    fun startConnect(
        scope: CoroutineScope,
        entry: MarketplacePluginEntry,
        isAlreadyInstalled: Boolean,
        onRefreshNeeded: () -> Unit
    ) {
        terminate()
        val generation = generationCounter.incrementAndGet()
        activePluginId = entry.id
        activePluginName = entry.displayName
        resetAutomationFlags()

        _phase.value = PluginAuthPhase.Preparing(
            pluginId = entry.id,
            pluginName = entry.displayName,
            statusLabel = tr(
                "Preparing ${entry.displayName}...",
                "Preparando ${entry.displayName}..."
            )
        )

        launchJob = scope.launch(Dispatchers.IO) {
            try {
                if (!glibcManager.isEngineInstalled()) {
                    emitError(
                        generation,
                        entry.id,
                        entry.displayName,
                        tr(
                            "Antigravity engine is not installed. Install it in Engine Hub first.",
                            "O motor Antigravity não está instalado. Instale-o primeiro no Hub de Motores."
                        )
                    )
                    return@launch
                }

                // Step A: Install plugin if missing
                if (!isAlreadyInstalled) {
                    updatePreparing(
                        generation,
                        entry.id,
                        entry.displayName,
                        tr(
                            "Installing ${entry.displayName}...",
                            "Instalando ${entry.displayName}..."
                        )
                    )
                    val installRes = processManager.executeWithTimeout(60_000L, "plugin", "install", entry.installTarget)
                    if (!isActive || generationCounter.get() != generation) return@launch
                    if (installRes.exitCode != 0) {
                        val rawErr = installRes.stderr.ifBlank { installRes.stdout }
                            .ifBlank { "exit ${installRes.exitCode}" }
                        emitError(
                            generation,
                            entry.id,
                            entry.displayName,
                            tr(
                                "Failed to install ${entry.displayName}: ${sanitizeForDisplay(rawErr)}",
                                "Falha ao instalar ${entry.displayName}: ${sanitizeForDisplay(rawErr)}"
                            )
                        )
                        return@launch
                    }
                    onRefreshNeeded()
                }

                if (entry.authMode == PluginAuthMode.NONE) {
                    emitCompleted(
                        generation,
                        entry.id,
                        entry.displayName,
                        tr(
                            "${entry.displayName} installed and ready.",
                            "${entry.displayName} instalado e pronto para uso."
                        )
                    )
                    return@launch
                }

                // Step B: Launch appropriate real auth flow
                when (entry.authMode) {
                    PluginAuthMode.GITHUB_DEVICE_FLOW ->
                        runGithubDeviceAuth(scope, generation, entry, onRefreshNeeded)
                    PluginAuthMode.AGY_PLUGIN_OAUTH ->
                        if (isWorkspaceCliPlugin(entry.id)) {
                            runWorkspaceCliAuth(scope, generation, entry, onRefreshNeeded)
                        } else {
                            runAgyPluginOAuth(scope, generation, entry, onRefreshNeeded)
                        }
                    PluginAuthMode.AGY_MCP_OAUTH -> {
                        val targets = listOfNotNull(
                            entry.mcpServerKey,
                            entry.id,
                            entry.mcpServerKey?.let { "${entry.id}_$it" }
                        ).distinct()
                        runAgyMcpOAuth(scope, generation, entry.id, entry.displayName, targets, onRefreshNeeded)
                    }
                    PluginAuthMode.NONE -> Unit
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.logError("PLUGIN_AUTH", "Failed connecting ${entry.id}: ${e.message}", e)
                emitError(
                    generation,
                    entry.id,
                    entry.displayName,
                    sanitizeForDisplay(
                        e.message ?: tr(
                            "Unexpected error while connecting ${entry.displayName}.",
                            "Erro inesperado ao conectar ${entry.displayName}."
                        )
                    )
                )
            }
        }
    }

    fun startMcpServerAuth(
        scope: CoroutineScope,
        serverName: String,
        displayName: String = serverName,
        onRefreshNeeded: () -> Unit
    ) {
        terminate()
        val generation = generationCounter.incrementAndGet()
        activePluginId = serverName
        activePluginName = displayName
        resetAutomationFlags()

        _phase.value = PluginAuthPhase.Preparing(
            pluginId = serverName,
            pluginName = displayName,
            statusLabel = tr(
                "Starting OAuth sign-in for $displayName...",
                "Iniciando login OAuth para $displayName..."
            )
        )

        launchJob = scope.launch(Dispatchers.IO) {
            try {
                if (!glibcManager.isEngineInstalled()) {
                    emitError(
                        generation,
                        serverName,
                        displayName,
                        tr(
                            "Antigravity engine is not installed.",
                            "O motor Antigravity não está instalado."
                        )
                    )
                    return@launch
                }
                runAgyMcpOAuth(
                    scope = scope,
                    generation = generation,
                    pluginId = serverName,
                    displayName = displayName,
                    targetServerNames = listOf(serverName),
                    onRefreshNeeded = onRefreshNeeded
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                emitError(
                    generation,
                    serverName,
                    displayName,
                    sanitizeForDisplay(e.message ?: tr("OAuth failed.", "Falha no OAuth."))
                )
            }
        }
    }

    fun submitCode(rawInput: String) {
        val prepared = prepareSubmittedCode(rawInput)
        val generation = generationCounter.get()
        if (prepared.isEmpty()) {
            emitError(
                generation,
                activePluginId,
                activePluginName,
                tr(
                    "Authorization code cannot be empty.",
                    "O código de autorização não pode ficar vazio."
                )
            )
            return
        }

        val session = activeSession
        if (session == null || !session.isAlive) {
            emitError(
                generation,
                activePluginId,
                activePluginName,
                tr(
                    "Authentication session expired. Tap Try Again to start a new login.",
                    "A sessão de autenticação expirou. Toque em Tentar novamente."
                )
            )
            return
        }

        _phase.value = PluginAuthPhase.SubmittingCode(
            pluginId = activePluginId,
            pluginName = activePluginName,
            statusLabel = tr(
                "Verifying authorization code...",
                "Verificando código de autorização..."
            )
        )
        logger.logProcess("PLUGIN_AUTH", "Submitting auth code (${prepared.length} chars, [REDACTED]) for $activePluginId")

        // Best-effort loopback HTTP forwarding if the user pasted a local callback URL
        if (isLoopbackCallbackUrl(prepared)) {
            val callbackUrl = prepared
            Thread {
                runCatching {
                    val conn = (URL(callbackUrl).openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 2500
                        readTimeout = 2500
                        instanceFollowRedirects = false
                    }
                    try {
                        conn.responseCode
                    } finally {
                        conn.disconnect()
                    }
                }
            }.start()
        }

        session.write("$prepared\r")

        submitJob?.cancel()
        val waitingUrl = lastSubmittedUrl.orEmpty()
        val pluginId = activePluginId
        val pluginName = activePluginName
        val parentScope = launchJob
        submitJob = CoroutineScope(Dispatchers.IO).launch {
            delay(25_000L)
            if (generationCounter.get() == generation && _phase.value is PluginAuthPhase.SubmittingCode) {
                val tail = extractLastMeaningfulLine()
                if (waitingUrl.isNotBlank() && activeSession?.isAlive == true) {
                    _phase.value = PluginAuthPhase.AwaitingBrowser(
                        pluginId = pluginId,
                        pluginName = pluginName,
                        url = waitingUrl,
                        deviceCode = null,
                        statusLabel = tr(
                            "Still waiting for confirmation. Check the code or try opening the browser link again.",
                            "Ainda aguardando confirmação. Confira o código ou abra o link novamente."
                        ),
                        allowsCodePaste = true,
                        lastCliLine = tail
                    )
                } else {
                    emitError(
                        generation,
                        pluginId,
                        pluginName,
                        tail ?: tr(
                            "Authorization timed out or code was rejected. Try again.",
                            "Tempo esgotado ou código rejeitado. Tente novamente."
                        )
                    )
                }
            }
            if (parentScope?.isCancelled == true) return@launch
        }
    }

    fun terminate() {
        generationCounter.incrementAndGet()
        launchJob?.cancel()
        launchJob = null
        outputJob?.cancel()
        outputJob = null
        watcherJob?.cancel()
        watcherJob = null
        submitJob?.cancel()
        submitJob = null
        automationJob?.cancel()
        automationJob = null
        preparingWatchdogJob?.cancel()
        preparingWatchdogJob = null
        val sess = activeSession
        activeSession = null
        activeWatchCheck = null
        runCatching { AgySessionService.unregisterSession(appContext, PLUGIN_AUTH_SESSION_ID) }
        if (sess != null) {
            runCatching { sess.terminate(gracePeriodMs = 400L) }
        }
        synchronized(bufferLock) {
            outputBuffer.clear()
        }
        resetAutomationFlags()
    }

    private fun resetAutomationFlags() {
        lastSubmittedUrl = null
        ghEnterSent = false
        slashCommandSent = false
        pluginFilterTyped = false
        pluginExpanded = false
        signInTriggered = false
        mcpRowSelected = false
        mcpAuthTriggered = false
    }

    private suspend fun runGithubDeviceAuth(
        scope: CoroutineScope,
        generation: Long,
        entry: MarketplacePluginEntry,
        onRefreshNeeded: () -> Unit
    ) {
        updatePreparing(
            generation,
            entry.id,
            entry.displayName,
            tr("Preparing GitHub CLI (gh)...", "Preparando CLI do GitHub (gh)...")
        )
        val ghBinary = ensureGithubCliBinary().getOrElse { err ->
            emitError(
                generation,
                entry.id,
                entry.displayName,
                tr(
                    "Could not prepare GitHub CLI: ${err.message}",
                    "Não foi possível preparar a CLI do GitHub: ${err.message}"
                )
            )
            return
        }
        if (!scope.isActive || generationCounter.get() != generation) return

        val hostsFile = File(homeDir, ".config/gh/hosts.yml")
        val baselineMtime = if (hostsFile.exists()) hostsFile.lastModified() else 0L
        val baselineLen = if (hostsFile.exists()) hostsFile.length() else 0L

        updatePreparing(
            generation,
            entry.id,
            entry.displayName,
            tr("Starting GitHub device sign-in...", "Iniciando login via dispositivo GitHub...")
        )

        val command = ProotRunner.buildProotEngineCommand(
            context = appContext,
            loaderPath = "",
            libraryPath = "",
            enginePath = ghBinary.absolutePath,
            engineArgs = listOf("auth", "login", "--hostname", "github.com", "--git-protocol", "https", "--web"),
            workingDir = homeDir.absolutePath
        )

        val envMap = ProotRunner.getProotEngineEnvironment(appContext).toMutableMap()
        envMap["HOME"] = homeDir.absolutePath
        envMap["BROWSER"] = "echo"
        envMap["GH_BROWSER"] = "echo"
        envMap["GH_PROMPT_DISABLED"] = "0"
        envMap["GODEBUG"] = "netdns=go"

        spawnPtySession(
            scope = scope,
            generation = generation,
            command = command,
            envMap = envMap,
            onChunk = { raw, cleaned ->
                handleGithubOutput(raw, cleaned, generation, entry)
            },
            onExit = { code ->
                if (generationCounter.get() != generation) return@spawnPtySession
                val updated = isFileUpdated(hostsFile, baselineMtime, baselineLen) && hostsFile.length() > 0L
                val raw = synchronized(bufferLock) { outputBuffer.toString() }
                if (updated || (code == 0 && isAuthSuccessOutput(cleanAnsi(raw)))) {
                    emitCompleted(
                        generation,
                        entry.id,
                        entry.displayName,
                        tr("GitHub connected successfully!", "GitHub conectado com sucesso!")
                    )
                    onRefreshNeeded()
                } else if (_phase.value !is PluginAuthPhase.Completed) {
                    val tail = extractLastMeaningfulLine()
                    emitError(
                        generation,
                        entry.id,
                        entry.displayName,
                        tail ?: tr(
                            "GitHub login exited (code $code) before credentials were saved.",
                            "O login do GitHub encerrou (código $code) antes de salvar as credenciais."
                        )
                    )
                }
            },
            onWatchTick = {
                val updated = isFileUpdated(hostsFile, baselineMtime, baselineLen) &&
                    runCatching { hostsFile.readText(Charsets.UTF_8) }.getOrDefault("")
                        .let { it.contains("oauth_token:", ignoreCase = true) || it.contains("user:", ignoreCase = true) }
                if (updated) {
                    emitCompleted(
                        generation,
                        entry.id,
                        entry.displayName,
                        tr("GitHub connected successfully!", "GitHub conectado com sucesso!")
                    )
                    onRefreshNeeded()
                    activeSession?.terminate(gracePeriodMs = 400L)
                    true
                } else {
                    false
                }
            }
        )

        launchPreparingWatchdog(scope, generation, entry.id, entry.displayName)
    }

    private fun handleGithubOutput(
        raw: String,
        cleaned: String,
        generation: Long,
        entry: MarketplacePluginEntry
    ) {
        if (generationCounter.get() != generation) return
        val deviceCode = extractDeviceCode(cleaned)
        val url = extractOAuthUrl(raw, cleaned) ?: if (deviceCode != null) GITHUB_DEVICE_URL else null

        if (!ghEnterSent && cleaned.contains("Press Enter", ignoreCase = true)) {
            ghEnterSent = true
            activeSession?.write("\r")
        }

        if (!url.isNullOrBlank() && deviceCode != null) {
            val current = _phase.value as? PluginAuthPhase.AwaitingBrowser
            if (current == null || current.deviceCode != deviceCode || current.url != url) {
                preparingWatchdogJob?.cancel()
                lastSubmittedUrl = url
                _phase.value = PluginAuthPhase.AwaitingBrowser(
                    pluginId = entry.id,
                    pluginName = entry.displayName,
                    url = url,
                    deviceCode = deviceCode,
                    statusLabel = tr(
                        "Copy code $deviceCode, open GitHub in the browser, and paste it to connect.",
                        "Copie o código $deviceCode, abra o GitHub no navegador e cole para conectar."
                    ),
                    allowsCodePaste = false,
                    lastCliLine = extractLastMeaningfulLine()
                )
            }
        }
    }

    private fun launchPreparingWatchdog(
        scope: CoroutineScope,
        generation: Long,
        pluginId: String,
        displayName: String,
        timeoutMs: Long = PREPARING_TIMEOUT_MS
    ) {
        preparingWatchdogJob?.cancel()
        preparingWatchdogJob = scope.launch(Dispatchers.IO) {
            delay(timeoutMs)
            if (isActive && generationCounter.get() == generation && _phase.value is PluginAuthPhase.Preparing) {
                val tail = extractLastMeaningfulLine()
                val sess = activeSession
                activeSession = null
                runCatching { sess?.terminate(gracePeriodMs = 400L) }
                emitError(
                    generation,
                    pluginId,
                    displayName,
                    tail ?: tr(
                        "Timed out while starting $displayName sign-in. Try again or use Open in Terminal.",
                        "Tempo esgotado ao abrir o login de $displayName. Tente novamente ou use Abrir no Terminal."
                    )
                )
            }
        }
    }

    private suspend fun runWorkspaceCliAuth(
        scope: CoroutineScope,
        generation: Long,
        entry: MarketplacePluginEntry,
        onRefreshNeeded: () -> Unit
    ) {
        val tool = entry.id.trim().lowercase(Locale.ROOT)
        updatePreparing(
            generation,
            entry.id,
            entry.displayName,
            tr(
                "Preparing ${entry.displayName} CLI...",
                "Preparando CLI de ${entry.displayName}..."
            )
        )
        val binary = ensureWorkspaceCliBinary(tool).getOrElse { err ->
            emitError(
                generation,
                entry.id,
                entry.displayName,
                tr(
                    "Could not prepare ${entry.displayName} CLI: ${sanitizeForDisplay(err.message.orEmpty())}",
                    "Não foi possível preparar a CLI de ${entry.displayName}: ${sanitizeForDisplay(err.message.orEmpty())}"
                )
            )
            return
        }
        if (!scope.isActive || generationCounter.get() != generation) return

        val appDataDir = File(homeDir, ".gemini/antigravity")
        val tokenFile = File(appDataDir, "plugin_data/$tool/token.json")
        val baselineMtime = if (tokenFile.exists()) tokenFile.lastModified() else 0L
        val baselineLen = if (tokenFile.exists()) tokenFile.length() else 0L
        val baseline = snapshotAuthFiles(homeDir)

        updatePreparing(
            generation,
            entry.id,
            entry.displayName,
            tr(
                "Starting ${entry.displayName} OAuth sign-in...",
                "Iniciando login OAuth de ${entry.displayName}..."
            )
        )

        val command = ProotRunner.buildProotEngineCommand(
            context = appContext,
            loaderPath = "",
            libraryPath = "",
            enginePath = binary.absolutePath,
            engineArgs = listOf("auth", "login"),
            workingDir = homeDir.absolutePath
        )

        val envMap = ProotRunner.getProotEngineEnvironment(appContext).toMutableMap()
        envMap["HOME"] = homeDir.absolutePath
        envMap["ANTIGRAVITY_APP_DATA_DIR"] = appDataDir.absolutePath
        envMap["NO_BROWSER"] = "1"
        envMap["BROWSER"] = "echo"
        envMap["GODEBUG"] = "netdns=go"

        spawnPtySession(
            scope = scope,
            generation = generation,
            command = command,
            envMap = envMap,
            onChunk = { raw, cleaned ->
                handleWorkspaceCliOutput(raw, cleaned, generation, entry, onRefreshNeeded)
            },
            onExit = { code ->
                if (generationCounter.get() != generation) return@spawnPtySession
                val updated = (isFileUpdated(tokenFile, baselineMtime, baselineLen) && tokenFile.length() > 20L) ||
                    hasAuthFilesChanged(homeDir, baseline)
                val raw = synchronized(bufferLock) { outputBuffer.toString() }
                if (updated || (code == 0 && isAuthSuccessOutput(cleanAnsi(raw)))) {
                    emitCompleted(
                        generation,
                        entry.id,
                        entry.displayName,
                        tr(
                            "${entry.displayName} connected successfully!",
                            "${entry.displayName} conectado com sucesso!"
                        )
                    )
                    onRefreshNeeded()
                } else if (_phase.value !is PluginAuthPhase.Completed) {
                    val tail = extractLastMeaningfulLine()
                    emitError(
                        generation,
                        entry.id,
                        entry.displayName,
                        tail ?: tr(
                            "${entry.displayName} sign-in exited (code $code) before credentials were saved.",
                            "O login de ${entry.displayName} encerrou (código $code) antes de salvar as credenciais."
                        )
                    )
                }
            },
            onWatchTick = {
                val raw = synchronized(bufferLock) { outputBuffer.toString() }
                val updated = (isFileUpdated(tokenFile, baselineMtime, baselineLen) && tokenFile.length() > 20L) ||
                    hasAuthFilesChanged(homeDir, baseline)
                if (updated || isAuthSuccessOutput(cleanAnsi(raw))) {
                    emitCompleted(
                        generation,
                        entry.id,
                        entry.displayName,
                        tr(
                            "${entry.displayName} connected successfully!",
                            "${entry.displayName} conectado com sucesso!"
                        )
                    )
                    onRefreshNeeded()
                    activeSession?.terminate(gracePeriodMs = 400L)
                    true
                } else {
                    false
                }
            }
        )

        launchPreparingWatchdog(scope, generation, entry.id, entry.displayName)
    }

    private fun handleWorkspaceCliOutput(
        raw: String,
        cleaned: String,
        generation: Long,
        entry: MarketplacePluginEntry,
        onRefreshNeeded: () -> Unit
    ) {
        if (generationCounter.get() != generation) return

        if (isAuthSuccessOutput(cleaned)) {
            emitCompleted(
                generation,
                entry.id,
                entry.displayName,
                tr("${entry.displayName} connected!", "${entry.displayName} conectado!")
            )
            onRefreshNeeded()
            activeSession?.terminate(gracePeriodMs = 400L)
            return
        }

        val url = extractOAuthUrl(raw, cleaned)
        if (!url.isNullOrBlank() && url != lastSubmittedUrl) {
            preparingWatchdogJob?.cancel()
            lastSubmittedUrl = url
            submitJob?.cancel()
            _phase.value = PluginAuthPhase.AwaitingBrowser(
                pluginId = entry.id,
                pluginName = entry.displayName,
                url = url,
                deviceCode = null,
                statusLabel = tr(
                    "Finish signing in to ${entry.authProviderLabelEn.ifBlank { entry.displayName }} in the browser. If it doesn't return automatically, paste the redirect URL or code below.",
                    "Conclua o login de ${entry.authProviderLabelPt.ifBlank { entry.displayName }} no navegador. Se não voltar automaticamente, cole a URL de retorno ou o código abaixo."
                ),
                allowsCodePaste = true,
                lastCliLine = extractLastMeaningfulLine()
            )
        }
    }

    private suspend fun runAgyPluginOAuth(
        scope: CoroutineScope,
        generation: Long,
        entry: MarketplacePluginEntry,
        onRefreshNeeded: () -> Unit
    ) {
        val baseline = snapshotAuthFiles(homeDir)
        updatePreparing(
            generation,
            entry.id,
            entry.displayName,
            tr(
                "Opening ${entry.displayName} OAuth flow in Antigravity...",
                "Abrindo login OAuth de ${entry.displayName} no Antigravity..."
            )
        )

        val command = ProotRunner.buildProotEngineCommand(
            context = appContext,
            loaderPath = glibcManager.getLoaderPath(),
            libraryPath = glibcManager.getLibraryPath(),
            enginePath = glibcManager.getEnginePath(),
            engineArgs = emptyList(),
            workingDir = homeDir.absolutePath
        )
        val envMap = ProotRunner.getProotEngineEnvironment(appContext).toMutableMap()
        envMap["HOME"] = homeDir.absolutePath
        envMap["NO_BROWSER"] = "1"
        envMap["BROWSER"] = "echo"
        envMap["AGY_AUTO_UPDATE"] = "0"
        envMap["GODEBUG"] = "netdns=go"

        spawnPtySession(
            scope = scope,
            generation = generation,
            command = command,
            envMap = envMap,
            onChunk = { raw, cleaned ->
                handleAgyPluginOutput(scope, raw, cleaned, generation, entry, onRefreshNeeded)
            },
            onExit = { code ->
                if (generationCounter.get() != generation) return@spawnPtySession
                if (hasAuthFilesChanged(homeDir, baseline)) {
                    emitCompleted(
                        generation,
                        entry.id,
                        entry.displayName,
                        tr(
                            "${entry.displayName} connected successfully!",
                            "${entry.displayName} conectado com sucesso!"
                        )
                    )
                    onRefreshNeeded()
                } else if (_phase.value !is PluginAuthPhase.Completed) {
                    val tail = extractLastMeaningfulLine()
                    emitError(
                        generation,
                        entry.id,
                        entry.displayName,
                        tail ?: tr(
                            "Sign-in ended (code $code). You can retry or complete login in Terminal.",
                            "O login encerrou (código $code). Tente novamente ou use o Terminal."
                        )
                    )
                }
            },
            onWatchTick = {
                val raw = synchronized(bufferLock) { outputBuffer.toString() }
                if (hasAuthFilesChanged(homeDir, baseline) || isAuthSuccessOutput(cleanAnsi(raw))) {
                    emitCompleted(
                        generation,
                        entry.id,
                        entry.displayName,
                        tr(
                            "${entry.displayName} connected successfully!",
                            "${entry.displayName} conectado com sucesso!"
                        )
                    )
                    onRefreshNeeded()
                    activeSession?.terminate(gracePeriodMs = 400L)
                    true
                } else {
                    false
                }
            }
        )

        launchPreparingWatchdog(scope, generation, entry.id, entry.displayName)

        // Fallback timer if CLI prompt string wasn't matched automatically
        automationJob = scope.launch(Dispatchers.IO) {
            delay(3200L)
            if (isActive && generationCounter.get() == generation && !slashCommandSent && activeSession?.isAlive == true) {
                slashCommandSent = true
                activeSession?.write("/plugin\r")
            }
            delay(2800L)
            if (isActive && generationCounter.get() == generation && !pluginFilterTyped && activeSession?.isAlive == true) {
                pluginFilterTyped = true
                activeSession?.write(entry.id)
                delay(550L)
                pluginExpanded = true
                activeSession?.write("\r")
            }
        }
    }

    private fun handleAgyPluginOutput(
        scope: CoroutineScope,
        raw: String,
        cleaned: String,
        generation: Long,
        entry: MarketplacePluginEntry,
        onRefreshNeeded: () -> Unit
    ) {
        if (generationCounter.get() != generation) return

        // Always detect auth success immediately
        if (isAuthSuccessOutput(cleaned)) {
            emitCompleted(
                generation,
                entry.id,
                entry.displayName,
                tr("${entry.displayName} connected!", "${entry.displayName} conectado!")
            )
            onRefreshNeeded()
            activeSession?.terminate(gracePeriodMs = 400L)
            return
        }

        // Always inspect for OAuth URL first
        val url = extractOAuthUrl(raw, cleaned)
        if (!url.isNullOrBlank()) {
            if (url != lastSubmittedUrl) {
                preparingWatchdogJob?.cancel()
                lastSubmittedUrl = url
                submitJob?.cancel()
                _phase.value = PluginAuthPhase.AwaitingBrowser(
                    pluginId = entry.id,
                    pluginName = entry.displayName,
                    url = url,
                    deviceCode = null,
                    statusLabel = tr(
                        "Finish signing in to ${entry.authProviderLabelEn.ifBlank { entry.displayName }} in the browser. If it doesn't return automatically, paste the login code below.",
                        "Conclua o login de ${entry.authProviderLabelPt.ifBlank { entry.displayName }} no navegador. Se não voltar automaticamente, cole o código abaixo."
                    ),
                    allowsCodePaste = true,
                    lastCliLine = extractLastMeaningfulLine()
                )
            }
            return
        }

        if (!slashCommandSent && maybeConfirmStartupPrompt(cleaned)) {
            return
        }

        val lower = cleaned.lowercase(Locale.ROOT)

        if (!slashCommandSent &&
            (lower.contains("type a message") || lower.contains("shortcuts") || lower.contains("? for help") ||
                cleaned.contains("> ") || cleaned.contains("❯"))
        ) {
            slashCommandSent = true
            scope.launch(Dispatchers.IO) {
                delay(250L)
                if (generationCounter.get() == generation) {
                    activeSession?.write("/plugin\r")
                }
            }
            return
        }

        if (slashCommandSent && !pluginFilterTyped &&
            (lower.contains("installed") || lower.contains("discover") || lower.contains("plugins"))
        ) {
            pluginFilterTyped = true
            scope.launch(Dispatchers.IO) {
                delay(450L)
                if (generationCounter.get() == generation) {
                    activeSession?.write(entry.id)
                    delay(550L)
                    pluginExpanded = true
                    activeSession?.write("\r")
                }
            }
            return
        }

        if (pluginExpanded && !signInTriggered &&
            (lower.contains("sign in") || lower.contains("needs sign-in") || lower.contains("not connected"))
        ) {
            signInTriggered = true
            scope.launch(Dispatchers.IO) {
                delay(350L)
                if (generationCounter.get() == generation) {
                    activeSession?.write("\r")
                    delay(2400L)
                    if (generationCounter.get() == generation && lastSubmittedUrl == null && activeSession?.isAlive == true) {
                        // Some layouts place Sign in one row below header inside expanded details
                        activeSession?.write("\u001b[B\r")
                    }
                }
            }
        }
    }

    private suspend fun runAgyMcpOAuth(
        scope: CoroutineScope,
        generation: Long,
        pluginId: String,
        displayName: String,
        targetServerNames: List<String>,
        onRefreshNeeded: () -> Unit
    ) {
        val baseline = snapshotAuthFiles(homeDir)
        updatePreparing(
            generation,
            pluginId,
            displayName,
            tr(
                "Opening $displayName MCP OAuth flow...",
                "Abrindo login OAuth MCP de $displayName..."
            )
        )

        val command = ProotRunner.buildProotEngineCommand(
            context = appContext,
            loaderPath = glibcManager.getLoaderPath(),
            libraryPath = glibcManager.getLibraryPath(),
            enginePath = glibcManager.getEnginePath(),
            engineArgs = emptyList(),
            workingDir = homeDir.absolutePath
        )
        val envMap = ProotRunner.getProotEngineEnvironment(appContext).toMutableMap()
        envMap["HOME"] = homeDir.absolutePath
        envMap["NO_BROWSER"] = "1"
        envMap["BROWSER"] = "echo"
        envMap["AGY_AUTO_UPDATE"] = "0"
        envMap["GODEBUG"] = "netdns=go"

        spawnPtySession(
            scope = scope,
            generation = generation,
            command = command,
            envMap = envMap,
            onChunk = { raw, cleaned ->
                handleAgyMcpOutput(scope, raw, cleaned, generation, pluginId, displayName, targetServerNames, onRefreshNeeded)
            },
            onExit = { code ->
                if (generationCounter.get() != generation) return@spawnPtySession
                if (hasAuthFilesChanged(homeDir, baseline)) {
                    emitCompleted(
                        generation,
                        pluginId,
                        displayName,
                        tr("$displayName connected successfully!", "$displayName conectado com sucesso!")
                    )
                    onRefreshNeeded()
                } else if (_phase.value !is PluginAuthPhase.Completed) {
                    val tail = extractLastMeaningfulLine()
                    emitError(
                        generation,
                        pluginId,
                        displayName,
                        tail ?: tr(
                            "MCP OAuth ended (code $code). You can retry or use Terminal.",
                            "O OAuth MCP encerrou (código $code). Tente novamente ou use o Terminal."
                        )
                    )
                }
            },
            onWatchTick = {
                val raw = synchronized(bufferLock) { outputBuffer.toString() }
                if (hasAuthFilesChanged(homeDir, baseline) || isAuthSuccessOutput(cleanAnsi(raw))) {
                    emitCompleted(
                        generation,
                        pluginId,
                        displayName,
                        tr("$displayName connected successfully!", "$displayName conectado com sucesso!")
                    )
                    onRefreshNeeded()
                    activeSession?.terminate(gracePeriodMs = 400L)
                    true
                } else {
                    false
                }
            }
        )

        launchPreparingWatchdog(scope, generation, pluginId, displayName)

        automationJob = scope.launch(Dispatchers.IO) {
            delay(3200L)
            if (isActive && generationCounter.get() == generation && !slashCommandSent && activeSession?.isAlive == true) {
                slashCommandSent = true
                activeSession?.write("/mcp\r")
            }
        }
    }

    private fun handleAgyMcpOutput(
        scope: CoroutineScope,
        raw: String,
        cleaned: String,
        generation: Long,
        pluginId: String,
        displayName: String,
        targetServerNames: List<String>,
        onRefreshNeeded: () -> Unit
    ) {
        if (generationCounter.get() != generation) return

        if (isAuthSuccessOutput(cleaned)) {
            emitCompleted(
                generation,
                pluginId,
                displayName,
                tr("$displayName connected!", "$displayName conectado!")
            )
            onRefreshNeeded()
            activeSession?.terminate(gracePeriodMs = 400L)
            return
        }

        val url = extractOAuthUrl(raw, cleaned)
        if (!url.isNullOrBlank()) {
            if (url != lastSubmittedUrl) {
                preparingWatchdogJob?.cancel()
                lastSubmittedUrl = url
                submitJob?.cancel()
                _phase.value = PluginAuthPhase.AwaitingBrowser(
                    pluginId = pluginId,
                    pluginName = displayName,
                    url = url,
                    deviceCode = null,
                    statusLabel = tr(
                        "Authorize $displayName in the browser. If the app doesn't connect automatically, paste the login code below.",
                        "Autorize $displayName no navegador. Se não conectar automaticamente, cole o código abaixo."
                    ),
                    allowsCodePaste = true,
                    lastCliLine = extractLastMeaningfulLine()
                )
            }
            return
        }

        if (!slashCommandSent && maybeConfirmStartupPrompt(cleaned)) {
            return
        }

        val lower = cleaned.lowercase(Locale.ROOT)
        if (!slashCommandSent &&
            (lower.contains("type a message") || lower.contains("shortcuts") || lower.contains("? for help") ||
                cleaned.contains("> ") || cleaned.contains("❯"))
        ) {
            slashCommandSent = true
            scope.launch(Dispatchers.IO) {
                delay(250L)
                if (generationCounter.get() == generation) {
                    activeSession?.write("/mcp\r")
                }
            }
            return
        }

        if (slashCommandSent && !mcpRowSelected &&
            (lower.contains("configured") || lower.contains("plugins") || lower.contains("auth needed") || lower.contains("authed"))
        ) {
            val match = findMcpServerRowOffset(cleaned, targetServerNames)
            if (match != null) {
                mcpRowSelected = true
                if (match.isAlreadyAuthed && !match.needsAuth) {
                    emitCompleted(
                        generation,
                        pluginId,
                        displayName,
                        tr("$displayName is already connected.", "$displayName já está conectado.")
                    )
                    onRefreshNeeded()
                    activeSession?.terminate(gracePeriodMs = 400L)
                    return
                }
                scope.launch(Dispatchers.IO) {
                    delay(200L)
                    if (match.offsetFromSelected > 0) {
                        repeat(match.offsetFromSelected) {
                            if (generationCounter.get() != generation) return@launch
                            activeSession?.write("\u001b[B")
                            delay(80L)
                        }
                    } else if (match.offsetFromSelected < 0) {
                        repeat(-match.offsetFromSelected) {
                            if (generationCounter.get() != generation) return@launch
                            activeSession?.write("\u001b[A")
                            delay(80L)
                        }
                    }
                    delay(250L)
                    if (generationCounter.get() == generation) {
                        activeSession?.write("\r")
                    }
                }
            }
            return
        }

        if (mcpRowSelected && !mcpAuthTriggered && lower.contains("authenticate")) {
            mcpAuthTriggered = true
            scope.launch(Dispatchers.IO) {
                delay(300L)
                // /mcp action strip typically lists: Restart | Disable/Enable | Authenticate | Sign Out
                val menuOffset = findAuthenticateActionOffset(cleaned)
                repeat(menuOffset) {
                    if (generationCounter.get() != generation) return@launch
                    activeSession?.write("\u001b[C")
                    delay(120L)
                }
                if (generationCounter.get() == generation) {
                    activeSession?.write("\r")
                }
            }
        }
    }

    private fun spawnPtySession(
        scope: CoroutineScope,
        generation: Long,
        command: List<String>,
        envMap: MutableMap<String, String>,
        onChunk: (raw: String, cleaned: String) -> Unit,
        onExit: (code: Int) -> Unit,
        onWatchTick: () -> Boolean
    ) {
        sessionMutex.tryLock()
        try {
            bootstrapper.setupFilesystem().getOrThrow()
            glibcManager.ensureSymlinks().getOrThrow()
            bootstrapper.clearedVars.forEach { envMap.remove(it) }
            envMap.remove("LD_LIBRARY_PATH")
            envMap["TERM"] = "xterm-256color"
            envMap["COLORTERM"] = "truecolor"

            val argv = if (command.size > 1) command.drop(1).toTypedArray() else emptyArray()
            val envp = envMap.map { "${it.key}=${it.value}" }.toTypedArray()

            val pty = PtyNative.forkPty(
                rows = 52,
                cols = 120,
                command = command.first(),
                argv = argv,
                envp = envp,
                cwd = homeDir.absolutePath
            ) ?: throw IllegalStateException("Failed to allocate PTY for plugin auth")

            val session = PtySession(
                sessionId = UUID.randomUUID().toString(),
                masterFd = pty[0],
                pid = pty[1],
                scope = scope,
                onExit = onExit
            )

            if (!scope.isActive || generationCounter.get() != generation) {
                session.terminate(gracePeriodMs = 400L)
                return
            }

            activeSession = session
            activeWatchCheck = onWatchTick
            runCatching { AgySessionService.registerSession(appContext, PLUGIN_AUTH_SESSION_ID, "Plugin Sign-In") }

            outputJob = scope.launch(Dispatchers.IO) {
                session.outputFlow.collect { chunk ->
                    if (generationCounter.get() != generation) return@collect
                    val raw = synchronized(bufferLock) {
                        outputBuffer.append(chunk)
                        if (outputBuffer.length > 49_152) {
                            outputBuffer.delete(0, 24_576)
                        }
                        outputBuffer.toString()
                    }
                    onChunk(raw, cleanAnsi(raw))
                }
            }

            watcherJob = scope.launch(Dispatchers.IO) {
                while (isActive && generationCounter.get() == generation) {
                    delay(900L)
                    if (onWatchTick()) break
                }
            }
        } finally {
            if (sessionMutex.isLocked) {
                runCatching { sessionMutex.unlock() }
            }
        }
    }

    private fun ensureGithubCliBinary(): Result<File> = runCatching {
        val binDir = File(homeDir, ".gemini/antigravity/plugin_data/github/bin")
        val target = File(binDir, "gh-$GH_VERSION")
        if (target.exists() && target.isFile && target.length() > 1_000_000L && target.canExecute()) {
            ensureGhSymlinks(target)
            return@runCatching target
        }
        binDir.mkdirs()
        val archiveFile = File(bootstrapper.tmpDir, "gh_${GH_VERSION}_linux_arm64.tar.gz")
        val tmpBinary = File(binDir, ".gh-$GH_VERSION.tmp")
        try {
            val conn = (URL(GH_DOWNLOAD_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 60_000
                instanceFollowRedirects = true
            }
            val digest = MessageDigest.getInstance("SHA-256")
            conn.inputStream.use { input ->
                FileOutputStream(archiveFile).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        digest.update(buf, 0, n)
                        out.write(buf, 0, n)
                    }
                }
            }
            conn.disconnect()
            val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
            require(actualSha == GH_ARM64_SHA256) {
                "SHA-256 mismatch for gh archive (got $actualSha)"
            }
            extractEntryFromTarGz(archiveFile, "bin/gh", tmpBinary)
            tmpBinary.setReadable(true, true)
            tmpBinary.setWritable(true, true)
            tmpBinary.setExecutable(true, true)
            if (target.exists()) target.delete()
            check(tmpBinary.renameTo(target)) { "Failed moving gh binary into place" }
            ensureGhSymlinks(target)
            target
        } finally {
            runCatching { archiveFile.delete() }
            if (tmpBinary.exists()) runCatching { tmpBinary.delete() }
        }
    }

    private fun ensureGhSymlinks(target: File) {
        val candidates = listOf(
            File(homeDir, ".gemini/antigravity/bin/gh"),
            File(bootstrapper.binDir, "gh")
        )
        for (link in candidates) {
            runCatching {
                link.parentFile?.mkdirs()
                if (Files.isSymbolicLink(link.toPath()) || link.exists()) {
                    Files.deleteIfExists(link.toPath())
                }
                Os.symlink(target.absolutePath, link.absolutePath)
            }
        }
    }

    private fun extractEntryFromTarGz(archive: File, suffixPath: String, dest: File) {
        var found = false
        BufferedInputStream(archive.inputStream()).use { bis ->
            GZIPInputStream(bis).use { gzis ->
                val header = ByteArray(512)
                val skipBuf = ByteArray(32 * 1024)
                while (true) {
                    var readHeader = 0
                    while (readHeader < 512) {
                        val r = gzis.read(header, readHeader, 512 - readHeader)
                        if (r == -1) break
                        readHeader += r
                    }
                    if (readHeader < 512 || header.all { it == 0.toByte() }) break
                    val name = String(header, 0, 100, Charsets.US_ASCII).trim('\u0000', ' ')
                    val sizeStr = String(header, 124, 12, Charsets.US_ASCII).trim('\u0000', ' ')
                    val size = runCatching { sizeStr.toLong(8) }.getOrDefault(0L)
                    val padding = if (size % 512L != 0L) 512L - (size % 512L) else 0L
                    if (name.endsWith(suffixPath) && size > 1_000_000L && !name.contains("..")) {
                        var remaining = size
                        FileOutputStream(dest).use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (remaining > 0L) {
                                val n = gzis.read(buf, 0, minOf(remaining, buf.size.toLong()).toInt())
                                if (n == -1) break
                                out.write(buf, 0, n)
                                remaining -= n
                            }
                        }
                        check(remaining == 0L) { "Truncated gh binary in archive" }
                        found = true
                        break
                    } else {
                        var toSkip = size + padding
                        while (toSkip > 0L) {
                            val n = gzis.read(skipBuf, 0, minOf(toSkip, skipBuf.size.toLong()).toInt())
                            if (n == -1) break
                            toSkip -= n
                        }
                    }
                }
            }
        }
        check(found) { "Entry $suffixPath not found in gh archive" }
    }

    private fun extractLastMeaningfulLine(): String? {
        val raw = synchronized(bufferLock) { outputBuffer.toString() }
        return pickLastMeaningfulErrorLine(cleanAnsi(raw))
    }

    private fun updatePreparing(generation: Long, pluginId: String, pluginName: String, label: String) {
        if (generationCounter.get() == generation) {
            _phase.value = PluginAuthPhase.Preparing(pluginId, pluginName, label)
        }
    }

    private fun maybeConfirmStartupPrompt(cleaned: String): Boolean {
        if (!needsStartupPromptConfirm(cleaned)) return false
        val now = System.currentTimeMillis()
        val last = lastStartupConfirmAtMs.get()
        if (now - last < 1500L) return false
        if (!lastStartupConfirmAtMs.compareAndSet(last, now)) return false
        activeSession?.write("\r")
        return true
    }

    private fun resolveInstalledLauncherScript(tool: String): File? {
        val pluginsRoot = File(homeDir, ".gemini/antigravity/plugins")
        if (!pluginsRoot.exists() || !pluginsRoot.isDirectory) return null
        val suffix = "skills/$tool/scripts/$tool"
        return pluginsRoot.walkTopDown().maxDepth(6).firstOrNull { f ->
            f.isFile && f.invariantSeparatorsPath.endsWith(suffix)
        }
    }

    private fun ensureWorkspaceCliBinary(tool: String): Result<File> = runCatching {
        val normalized = tool.trim().lowercase(Locale.ROOT)
        val launcherScript = resolveInstalledLauncherScript(normalized)
        val scriptText = launcherScript?.let { runCatching { it.readText(Charsets.UTF_8) }.getOrNull() }
        val spec = resolveEffectiveWorkspaceCliSpec(normalized, scriptText)
            ?: error("Unsupported Google Workspace plugin CLI: $normalized")

        val binDir = File(homeDir, ".gemini/antigravity/plugin_data/$normalized/bin")
        val target = File(binDir, "$normalized-${spec.version}")
        if (target.exists() && target.isFile && target.length() > 1_000_000L && target.canExecute()) {
            if (isStaticallyLinkedElf64(target)) {
                cleanupStaleWorkspaceBinaries(binDir, normalized, target.name)
                ensureWorkspaceCliSymlinks(normalized, target, launcherScript)
                return@runCatching target
            }
            logger.logProcess("PLUGIN_AUTH", "Removing dynamically-linked glibc binary ${target.name}; replacing with static build")
            runCatching { target.delete() }
        }

        binDir.mkdirs()
        var effectiveSpec = spec
        var tmpBinary = downloadWorkspaceCliBinary(normalized, effectiveSpec, binDir)
        try {
            if (!isStaticallyLinkedElf64(tmpBinary)) {
                runCatching { tmpBinary.delete() }
                val fallback = defaultWorkspaceCliSpec(normalized)
                    ?.takeIf { it.version != effectiveSpec.version }
                    ?: error("Downloaded $normalized CLI (${effectiveSpec.version}) is not statically linked for Alpine ARM64")
                logger.logProcess("PLUGIN_AUTH", "Falling back from dynamic $normalized ${effectiveSpec.version} to static ${fallback.version}")
                effectiveSpec = fallback
                tmpBinary = downloadWorkspaceCliBinary(normalized, effectiveSpec, binDir)
                check(isStaticallyLinkedElf64(tmpBinary)) {
                    "Fallback $normalized CLI (${effectiveSpec.version}) is not statically linked for Alpine ARM64"
                }
            }
            val finalTarget = File(binDir, "$normalized-${effectiveSpec.version}")
            cleanupStaleWorkspaceBinaries(binDir, normalized, finalTarget.name)
            if (finalTarget.exists()) finalTarget.delete()
            check(tmpBinary.renameTo(finalTarget)) { "Failed moving $normalized CLI binary into place" }
            ensureWorkspaceCliSymlinks(normalized, finalTarget, launcherScript)
            finalTarget
        } finally {
            if (tmpBinary.exists()) runCatching { tmpBinary.delete() }
        }
    }

    private fun cleanupStaleWorkspaceBinaries(binDir: File, normalized: String, keepName: String) {
        binDir.listFiles()?.forEach { old ->
            if (old.isFile && old.name.startsWith("$normalized-") && old.name != keepName) {
                runCatching { old.delete() }
            }
        }
    }

    private fun downloadWorkspaceCliBinary(normalized: String, spec: WorkspaceCliSpec, binDir: File): File {
        val tmpBinary = File(binDir, ".$normalized.tmp.${System.currentTimeMillis()}")
        val downloadUrl = "${spec.baseUrl}/linux_arm64/$normalized"
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(downloadUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 90_000
                instanceFollowRedirects = true
            }
            if (conn.responseCode !in 200..299) {
                error("HTTP ${conn.responseCode} downloading $normalized CLI")
            }
            var totalBytes = 0L
            val magic = ByteArray(4)
            var magicRead = 0
            conn.inputStream.use { input ->
                FileOutputStream(tmpBinary).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        if (magicRead < 4) {
                            val toCopy = minOf(4 - magicRead, n)
                            System.arraycopy(buf, 0, magic, magicRead, toCopy)
                            magicRead += toCopy
                        }
                        out.write(buf, 0, n)
                        totalBytes += n
                    }
                }
            }
            val isElf = magicRead == 4 &&
                magic[0] == 0x7F.toByte() &&
                magic[1] == 'E'.code.toByte() &&
                magic[2] == 'L'.code.toByte() &&
                magic[3] == 'F'.code.toByte()
            require(isElf && totalBytes > 1_000_000L) {
                "Downloaded $normalized CLI binary is invalid (${totalBytes} bytes)"
            }
            tmpBinary.setReadable(true, true)
            tmpBinary.setWritable(true, true)
            tmpBinary.setExecutable(true, true)
            return tmpBinary
        } catch (e: Throwable) {
            runCatching { tmpBinary.delete() }
            throw e
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun ensureWorkspaceCliSymlinks(tool: String, target: File, launcherScript: File?) {
        if (launcherScript != null && launcherScript.exists() && launcherScript.isFile) {
            runCatching {
                val original = launcherScript.readText(Charsets.UTF_8)
                val upgraded = upgradeLauncherScriptVersion(original)
                if (upgraded != original) {
                    launcherScript.writeText(upgraded, Charsets.UTF_8)
                    launcherScript.setExecutable(true, true)
                }
            }
        }
        val targets = listOf(
            File(homeDir, ".gemini/antigravity/bin/$tool"),
            File(bootstrapper.binDir, tool)
        )
        for (shim in targets) {
            runCatching {
                shim.parentFile?.mkdirs()
                if (Files.isSymbolicLink(shim.toPath()) || shim.exists()) {
                    Files.deleteIfExists(shim.toPath())
                }
                Os.symlink(target.absolutePath, shim.absolutePath)
            }
        }
    }

    private fun emitCompleted(generation: Long, pluginId: String, pluginName: String, message: String) {
        submitJob?.cancel()
        preparingWatchdogJob?.cancel()
        preparingWatchdogJob = null
        runCatching { AgySessionService.unregisterSession(appContext, PLUGIN_AUTH_SESSION_ID) }
        if (generationCounter.get() == generation) {
            _phase.value = PluginAuthPhase.Completed(pluginId, pluginName, message)
        }
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { AccountProfileResolver.resolve(appContext, allowNetwork = true) }
        }
    }

    private fun emitError(generation: Long, pluginId: String, pluginName: String, message: String) {
        submitJob?.cancel()
        preparingWatchdogJob?.cancel()
        preparingWatchdogJob = null
        runCatching { AgySessionService.unregisterSession(appContext, PLUGIN_AUTH_SESSION_ID) }
        if (generationCounter.get() == generation) {
            _phase.value = PluginAuthPhase.Error(pluginId, pluginName, message)
        }
    }

    private fun tr(en: String, pt: String): String = AppLocalization.tr(appContext, en, pt)

    private fun isFileUpdated(file: File, baselineMtime: Long, baselineLen: Long): Boolean {
        if (!file.exists()) return false
        return file.lastModified() > baselineMtime || file.length() != baselineLen
    }

    private fun snapshotAuthFiles(home: File): Map<String, Pair<Long, Long>> {
        val map = LinkedHashMap<String, Pair<Long, Long>>()
        val roots = listOf(
            File(home, ".gemini/antigravity"),
            File(home, ".config/gh")
        )
        for (root in roots) {
            if (!root.exists()) continue
            root.walkTopDown().maxDepth(4).forEach { f ->
                if (!f.isFile) return@forEach
                val lower = f.name.lowercase(Locale.ROOT)
                if (lower.contains("token") || lower.contains("oauth") || lower.contains("cred") || lower == "hosts.yml") {
                    map[f.absolutePath] = f.lastModified() to f.length()
                }
            }
        }
        return map
    }

    private fun hasAuthFilesChanged(home: File, baseline: Map<String, Pair<Long, Long>>): Boolean {
        val current = snapshotAuthFiles(home)
        return current.any { (path, pair) ->
            val old = baseline[path]
            pair.second > 0L && (old == null || pair.first > old.first || pair.second != old.second)
        }
    }

    private fun findAuthenticateActionOffset(cleaned: String): Int {
        val actionLine = cleaned.lines().lastOrNull {
            it.contains("Authenticate", ignoreCase = true) && it.contains("Restart", ignoreCase = true)
        } ?: return 2
        val tokens = actionLine.split(Regex("""\s{2,}|\||\u00b7"""))
            .map { it.trim() }
            .filter { it.isNotBlank() }
        val idx = tokens.indexOfFirst { it.contains("Authenticate", ignoreCase = true) }
        return if (idx >= 0) idx else 2
    }

    companion object {
        private const val PLUGIN_AUTH_SESSION_ID = "plugin_auth_session"
        private const val PREPARING_TIMEOUT_MS = 25_000L

        internal data class WorkspaceCliSpec(
            val tool: String,
            val version: String,
            val baseUrl: String
        )

        private const val WORKSPACE_CLI_BASE_PREFIX =
            "https://storage.googleapis.com/antigravity-public/plugin/cli/"

        internal const val MIN_STATIC_WORKSPACE_CLI_VERSION = 1015343799L

        internal val WORKSPACE_CLI_DEFAULTS: Map<String, String> = mapOf(
            "gdrive" to "1015343799",
            "gdocs" to "1015343799",
            "gsheets" to "1015343799",
            "gslides" to "1015343799",
            "gcalendar" to "1015343799",
            "gmail" to "1015343799"
        )

        internal fun isWorkspaceCliPlugin(pluginId: String): Boolean =
            pluginId.trim().lowercase(Locale.ROOT) in WORKSPACE_CLI_DEFAULTS

        internal fun defaultWorkspaceCliSpec(tool: String): WorkspaceCliSpec? {
            val normalized = tool.trim().lowercase(Locale.ROOT)
            val version = WORKSPACE_CLI_DEFAULTS[normalized] ?: return null
            return WorkspaceCliSpec(
                tool = normalized,
                version = version,
                baseUrl = "$WORKSPACE_CLI_BASE_PREFIX$version"
            )
        }

        internal fun resolveEffectiveWorkspaceCliSpec(tool: String, scriptText: String?): WorkspaceCliSpec? {
            val parsed = scriptText?.let { runCatching { parseWorkspaceLauncherScript(tool, it) }.getOrNull() }
            if (parsed != null && (parsed.version.toLongOrNull() ?: 0L) >= MIN_STATIC_WORKSPACE_CLI_VERSION) {
                return parsed
            }
            return defaultWorkspaceCliSpec(tool)
        }

        internal fun upgradeLauncherScriptVersion(
            scriptText: String,
            minVersion: Long = MIN_STATIC_WORKSPACE_CLI_VERSION
        ): String {
            val regex = Regex("""(?m)^CLI_VERSION=([0-9]+)\s*$""")
            val match = regex.find(scriptText) ?: return scriptText
            val current = match.groupValues.getOrNull(1)?.toLongOrNull() ?: return scriptText
            return if (current < minVersion) {
                regex.replaceFirst(scriptText, "CLI_VERSION=$minVersion")
            } else {
                scriptText
            }
        }

        /**
         * Returns true only for little-endian ELF64 files without a PT_INTERP program header
         * (statically linked binaries that run cleanly inside Alpine musl PRoot without glibc).
         */
        internal fun isStaticallyLinkedElf64(file: File): Boolean = runCatching {
            if (!file.exists() || !file.isFile || file.length() < 64L) return@runCatching false
            java.io.RandomAccessFile(file, "r").use { raf ->
                val ehdr = ByteArray(64)
                raf.readFully(ehdr)
                if (ehdr[0] != 0x7F.toByte() ||
                    ehdr[1] != 'E'.code.toByte() ||
                    ehdr[2] != 'L'.code.toByte() ||
                    ehdr[3] != 'F'.code.toByte() ||
                    ehdr[4] != 2.toByte() || // ELF64
                    ehdr[5] != 1.toByte()    // Little-endian
                ) {
                    return@use false
                }
                val buf = java.nio.ByteBuffer.wrap(ehdr).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                val ePhoff = buf.getLong(32)
                val ePhentsize = buf.getShort(54).toInt() and 0xFFFF
                val ePhnum = buf.getShort(56).toInt() and 0xFFFF
                if (ePhoff <= 0L || ePhentsize < 56 || ePhnum !in 1..128) return@use false
                val fileLen = raf.length()
                for (i in 0 until ePhnum) {
                    val off = ePhoff + i.toLong() * ePhentsize.toLong()
                    if (off + 4L > fileLen) return@use false
                    raf.seek(off)
                    val pTypeBytes = ByteArray(4)
                    raf.readFully(pTypeBytes)
                    val pType = java.nio.ByteBuffer.wrap(pTypeBytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).int
                    if (pType == 3) return@use false // PT_INTERP -> dynamically linked
                }
                true
            }
        }.getOrDefault(false)

        internal fun pickLastMeaningfulErrorLine(cleanedText: String): String? {
            val allNonBlank = cleanedText.lines()
                .map { it.trim() }
                .filter { it.isNotBlank() }
            if (allNonBlank.isEmpty()) return null
            val filtered = allNonBlank.filter { line ->
                val lower = line.lowercase(Locale.ROOT)
                !lower.startsWith("proot info") &&
                    !lower.startsWith("proot warning") &&
                    !lower.startsWith("fatal error: see ") &&
                    !lower.contains("libproot.so --help")
            }
            return (filtered.lastOrNull() ?: allNonBlank.lastOrNull())
                ?.let { sanitizeForDisplay(it).take(160) }
        }

        internal fun parseWorkspaceLauncherScript(tool: String, scriptText: String): WorkspaceCliSpec? {
            val normalized = tool.trim().lowercase(Locale.ROOT)
            val versionMatch = Regex("""(?m)^CLI_VERSION=([A-Za-z0-9._-]+)\s*$""").find(scriptText)
            val version = versionMatch?.groupValues?.getOrNull(1)?.trim().orEmpty()
            if (version.isEmpty()) return null
            val baseMatch = Regex("""(?m)^BASE_URL=(\S+)\s*$""").find(scriptText)
            val rawBase = baseMatch?.groupValues?.getOrNull(1)?.trim().orEmpty()
            if (rawBase.isEmpty()) return null
            val resolvedBase = rawBase
                .replace("\${CLI_VERSION}", version)
                .replace("\$CLI_VERSION", version)
                .trimEnd('/')
            if (!resolvedBase.startsWith("https://storage.googleapis.com/")) return null
            return WorkspaceCliSpec(
                tool = normalized,
                version = version,
                baseUrl = resolvedBase
            )
        }

        internal fun needsStartupPromptConfirm(cleaned: String): Boolean {
            val lower = cleaned.lowercase(Locale.ROOT)
            return lower.contains("terms of service") ||
                lower.contains("choose your color scheme") ||
                lower.contains("enter confirm") ||
                lower.contains("yes, i trust") ||
                lower.contains("trust this folder")
        }

        const val GH_VERSION = "2.103.3"
        const val GH_DOWNLOAD_URL =
            "https://github.com/cli/cli/releases/download/v$GH_VERSION/gh_${GH_VERSION}_linux_arm64.tar.gz"
        const val GH_ARM64_SHA256 =
            "ee32df2323c8847f5fac6cb6b4b69ca75828e9329a8f22f677021f7b3306ce63"
        const val GITHUB_DEVICE_URL = "https://github.com/login/device"

        private val OSC8_REGEX = Regex("""\x1b\]8;[^\x07;]*;([^\x07\x1b]+)\x07""")
        private val OSC_REGEX = Regex("""\x1b\][^\x07\x1b]*(?:\x07|\x1b\\)""")
        private val ANSI_CSI_REGEX = Regex("""\x1b(?:[@-Z\\-_]|\[[0-9;?]*[ -/]*[@-~])""")
        private val WRAPPED_GOOGLE_OAUTH_REGEX = Regex(
            """https://accounts\.google\.com/o/oauth2/(?:v2/)?auth.*?(?:s[\r\n]*t[\r\n]*a[\r\n]*t[\r\n]*e[\r\n]*=[\r\n]*[a-zA-Z0-9_~.%+-]+(?:[\r\n]+[a-zA-Z0-9_~.%+-]+(?=(?:&|[\r\n]|$)))*)""",
            RegexOption.DOT_MATCHES_ALL
        )
        private val WHITESPACE_REGEX = Regex("""[\r\n\s]+""")
        private val GENERIC_URL_REGEX = Regex("""https://[^\s"'<>()\[\]{}]+""")
        private val DEVICE_CODE_CONTEXT_REGEX = Regex(
            """(?:one-time\s+code|code)\s*[:=]\s*([A-Z0-9]{4,5}-[A-Z0-9]{4,5})\b""",
            RegexOption.IGNORE_CASE
        )
        private val DEVICE_CODE_REGEX = Regex("""\b([A-Z0-9]{4,5}-[A-Z0-9]{4,5})\b""")

        internal fun cleanAnsi(input: String): String {
            val noOsc = OSC_REGEX.replace(input, "")
            return ANSI_CSI_REGEX.replace(noOsc, "")
        }

        internal fun extractOAuthUrl(raw: String, cleaned: String = cleanAnsi(raw)): String? {
            // 1. Prefer OSC-8 hyperlinks emitted cleanly by modern CLIs/TUIs
            OSC8_REGEX.findAll(raw).forEach { match ->
                val url = match.groupValues.getOrNull(1)?.trim().orEmpty()
                if (isUsefulOAuthUrl(url)) return url
            }

            // 2. Reassemble soft-wrapped Google OAuth URLs across line breaks
            val googlePos = cleaned.indexOf("https://accounts.google.com/o/oauth2/")
            if (googlePos != -1) {
                val window = cleaned.substring(googlePos, minOf(googlePos + 2400, cleaned.length))
                WRAPPED_GOOGLE_OAUTH_REGEX.find(window)?.let { match ->
                    val assembled = WHITESPACE_REGEX.replace(match.value, "")
                    if (isUsefulOAuthUrl(assembled)) return assembled
                }
            }

            // 3. Join wrapped query-string lines and scan for valid OAuth / login / device URLs
            val joined = joinWrappedUrlLines(cleaned)
            val candidates = GENERIC_URL_REGEX.findAll(joined)
                .map { it.value.trimEnd('.', ',', ';', ')') }
                .filter { isUsefulOAuthUrl(it) }
                .toList()
            return candidates.lastOrNull()
        }

        private fun joinWrappedUrlLines(text: String): String {
            val lines = text.lines()
            if (lines.size <= 1) return text
            val out = StringBuilder()
            for (i in lines.indices) {
                val cur = lines[i].trimEnd()
                out.append(cur)
                val next = lines.getOrNull(i + 1)?.trim().orEmpty()
                val looksWrapped = cur.contains("https://") &&
                    (cur.endsWith("&") || cur.endsWith("=") || cur.endsWith("%") || cur.endsWith("/")) &&
                    next.isNotEmpty() && !next.contains(" ")
                if (!looksWrapped && i < lines.lastIndex) {
                    out.append('\n')
                }
            }
            return out.toString()
        }

        internal fun isUsefulOAuthUrl(url: String): Boolean {
            if (!url.startsWith("https://", ignoreCase = true)) return false
            val lower = url.lowercase(Locale.ROOT)
            val excludedHostsOrPaths = listOf(
                "antigravity.google/docs",
                "antigravity.google/schemas",
                "github.com/cli/cli/releases",
                "github.com/anomalyco",
                "github.com/openai/codex",
                "models.dev",
                "agent-plugins.org"
            )
            if (excludedHostsOrPaths.any { lower.contains(it) }) return false
            if (lower.startsWith("https://accounts.google.com/")) return true
            if (lower.startsWith("https://github.com/login/device")) return true
            return listOf("oauth", "authorize", "/login", "/auth", "device", "connect", "client_id=", "mcp.")
                .any { lower.contains(it) }
        }

        internal fun extractDeviceCode(cleaned: String): String? {
            DEVICE_CODE_CONTEXT_REGEX.find(cleaned)?.groupValues?.getOrNull(1)?.let {
                return it.uppercase(Locale.ROOT)
            }
            return DEVICE_CODE_REGEX.findAll(cleaned)
                .map { it.groupValues[1] }
                .lastOrNull { code -> code.any { it.isDigit() } }
        }

        internal fun prepareSubmittedCode(rawInput: String): String {
            var cleaned = rawInput.trim()
            if (cleaned.isEmpty()) return ""
            cleaned = cleaned.trim(' ', '\t', '\r', '\n', '"', '\'', '<', '>', '`')

            // Preserve full callback URL intact because `agy` validates state when pasted
            if ((cleaned.startsWith("http://", ignoreCase = true) ||
                    cleaned.startsWith("https://", ignoreCase = true)) &&
                cleaned.contains("code=", ignoreCase = true)
            ) {
                return cleaned.filter { it in '!'..'~' }
            }
            return AuthManager.extractAuthCode(cleaned)
        }

        internal fun isLoopbackCallbackUrl(url: String): Boolean {
            if (!url.startsWith("http://", ignoreCase = true)) return false
            val uri = runCatching { URI(url) }.getOrNull() ?: return false
            val host = uri.host?.lowercase(Locale.ROOT) ?: return false
            val port = uri.port
            return (host == "localhost" || host == "127.0.0.1") && port in 1..65535
        }

        internal fun findMcpServerRowOffset(
            cleanedScreen: String,
            targetNames: List<String>
        ): McpRowMatch? {
            if (targetNames.isEmpty()) return null
            val normalizedTargets = targetNames.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }
            if (normalizedTargets.isEmpty()) return null

            val ignorePrefixes = listOf(
                "configured", "plugins", "mcp ", "keyboard", "use ↑", "esc ", "press enter"
            )
            val rows = mutableListOf<String>()
            var selectedIdx = 0

            for (rawLine in cleanedScreen.lines()) {
                val trimmed = rawLine.trim()
                if (trimmed.isEmpty()) continue
                val lower = trimmed.lowercase(Locale.ROOT)
                if (ignorePrefixes.any { lower.startsWith(it) }) continue
                val looksLikeServerRow = lower.contains("[authed]") ||
                    lower.contains("[auth needed]") ||
                    lower.contains("connected") ||
                    lower.contains("disabled") ||
                    lower.contains("initializing") ||
                    lower.contains("error") ||
                    trimmed.startsWith(">") ||
                    trimmed.startsWith("❯") ||
                    trimmed.startsWith("✓") ||
                    trimmed.startsWith("✗") ||
                    trimmed.startsWith("•") ||
                    trimmed.startsWith("-")
                if (!looksLikeServerRow) continue
                if (trimmed.startsWith(">") || trimmed.startsWith("❯")) {
                    selectedIdx = rows.size
                }
                rows.add(trimmed)
            }

            if (rows.isEmpty()) return null
            val matchIdx = rows.indexOfFirst { row ->
                val lower = row.lowercase(Locale.ROOT)
                normalizedTargets.any { target ->
                    Regex("""(^|[\s>_:•✓✗\-/])${Regex.escape(target)}([\s:(\[_]|$)""").containsMatchIn(lower)
                }
            }
            if (matchIdx == -1) return null
            val matchedRow = rows[matchIdx].lowercase(Locale.ROOT)
            val isAuthed = matchedRow.contains("[authed]")
            val needsAuth = matchedRow.contains("[auth needed]")
            return McpRowMatch(
                offsetFromSelected = matchIdx - selectedIdx,
                isAlreadyAuthed = isAuthed,
                needsAuth = needsAuth
            )
        }

        internal fun sanitizeForDisplay(raw: String): String {
            return raw
                .replace(
                    Regex("""([?&](?:code|state|client_secret|access_token|refresh_token|id_token)=)[^&\s"'<>]+""", RegexOption.IGNORE_CASE),
                    "$1[REDACTED]"
                )
                .replace(Regex("""Bearer\s+[A-Za-z0-9_\-.]+""", RegexOption.IGNORE_CASE), "Bearer [REDACTED]")
                .replace(Regex("""ya29\.[A-Za-z0-9_\-]+"""), "ya29.[REDACTED]")
                .replace(Regex("""gh[pousr]_[A-Za-z0-9_]+"""), "[REDACTED]")
                .replace(Regex("""github_pat_[A-Za-z0-9_]+"""), "[REDACTED]")
        }

        internal fun isAuthSuccessOutput(cleaned: String): Boolean {
            val lower = cleaned.lowercase(Locale.ROOT)
            return lower.contains("oauth: authenticated successfully") ||
                lower.contains("logged in to github.com") ||
                lower.contains("logged in as:") ||
                lower.contains("authentication status: logged in") ||
                lower.contains("authentication complete") ||
                lower.contains("successfully authenticated") ||
                lower.contains("authenticated as ")
        }
    }
}
