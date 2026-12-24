package com.androidworkspace.runtime

import java.io.File
import java.util.Locale

enum class MarketplaceCategory(val labelEn: String, val labelPt: String) {
    ALL("All", "Todos"),
    GOOGLE_WORKSPACE("Google Workspace", "Google Workspace"),
    GOOGLE_DEV("Build with Google", "Google Dev"),
    PARTNERS("Partners", "Parceiros")
}

enum class PluginAuthMode {
    AGY_PLUGIN_OAUTH,
    GITHUB_DEVICE_FLOW,
    AGY_MCP_OAUTH,
    NONE
}

data class MarketplacePluginEntry(
    val id: String,
    val displayName: String,
    val marketplace: String,
    val category: MarketplaceCategory,
    val descriptionEn: String,
    val descriptionPt: String,
    val authMode: PluginAuthMode,
    val mcpServerKey: String? = null,
    val authProviderLabelEn: String = "",
    val authProviderLabelPt: String = "",
    val alpineNotePt: String? = null,
    val alpineNoteEn: String? = null,
    val isFeatured: Boolean = false
) {
    val installTarget: String get() = "$id@$marketplace"
    val requiresAuth: Boolean get() = authMode != PluginAuthMode.NONE

    // A generic server key such as "mcp" (Supabase) is ambiguous in the CLI's server list.
    internal val serverAliases: Set<String> get() = buildSet {
        add(id)
        add(id.removeSuffix("-plugin"))
        mcpServerKey?.let { key ->
            add("${id}_$key")
            if (key !in setOf("mcp", "api")) add(key)
        }
    }
}

object MarketplacePluginCatalog {

    const val OFFICIAL_MARKETPLACE = "antigravity-plugins-official"
    const val PARTNERS_MARKETPLACE = "antigravity-plugins-partners"

    private const val WORKSPACE_NOTE_PT =
        "Conecta via OAuth do Antigravity. Comandos locais da CLI exigem Alpine Linux ativo."
    private const val WORKSPACE_NOTE_EN =
        "Connects via Antigravity OAuth. Running local CLI commands requires Alpine Linux."

    val entries: List<MarketplacePluginEntry> = listOf(
        // Google Workspace (official, OAuth via Antigravity /plugin)
        MarketplacePluginEntry(
            id = "gdrive",
            displayName = "Google Drive",
            marketplace = OFFICIAL_MARKETPLACE,
            category = MarketplaceCategory.GOOGLE_WORKSPACE,
            descriptionEn = "Search, upload, download, export, and share Drive files and folders.",
            descriptionPt = "Busque, envie, baixe, exporte e compartilhe arquivos e pastas no Drive.",
            authMode = PluginAuthMode.AGY_PLUGIN_OAUTH,
            authProviderLabelEn = "Google",
            authProviderLabelPt = "Google",
            alpineNotePt = WORKSPACE_NOTE_PT,
            alpineNoteEn = WORKSPACE_NOTE_EN,
            isFeatured = true
        ),
        MarketplacePluginEntry(
            id = "gdocs",
            displayName = "Google Docs",
            marketplace = OFFICIAL_MARKETPLACE,
            category = MarketplaceCategory.GOOGLE_WORKSPACE,
            descriptionEn = "Read, draft, edit, and sync Markdown with Google Docs.",
            descriptionPt = "Leia, rascunhe, edite e sincronize documentos no Google Docs.",
            authMode = PluginAuthMode.AGY_PLUGIN_OAUTH,
            authProviderLabelEn = "Google",
            authProviderLabelPt = "Google",
            alpineNotePt = WORKSPACE_NOTE_PT,
            alpineNoteEn = WORKSPACE_NOTE_EN,
            isFeatured = true
        ),
        MarketplacePluginEntry(
            id = "gsheets",
            displayName = "Google Sheets",
            marketplace = OFFICIAL_MARKETPLACE,
            category = MarketplaceCategory.GOOGLE_WORKSPACE,
            descriptionEn = "Read, write, format spreadsheets, and export tabular results.",
            descriptionPt = "Leia, edite, formate planilhas e exporte dados no Google Sheets.",
            authMode = PluginAuthMode.AGY_PLUGIN_OAUTH,
            authProviderLabelEn = "Google",
            authProviderLabelPt = "Google",
            alpineNotePt = WORKSPACE_NOTE_PT,
            alpineNoteEn = WORKSPACE_NOTE_EN,
            isFeatured = true
        ),
        MarketplacePluginEntry(
            id = "gslides",
            displayName = "Google Slides",
            marketplace = OFFICIAL_MARKETPLACE,
            category = MarketplaceCategory.GOOGLE_WORKSPACE,
            descriptionEn = "Inspect, edit, and export Google Slides presentations.",
            descriptionPt = "Inspecione, edite e exporte apresentações no Google Slides.",
            authMode = PluginAuthMode.AGY_PLUGIN_OAUTH,
            authProviderLabelEn = "Google",
            authProviderLabelPt = "Google",
            alpineNotePt = WORKSPACE_NOTE_PT,
            alpineNoteEn = WORKSPACE_NOTE_EN,
            isFeatured = true
        ),
        MarketplacePluginEntry(
            id = "gcalendar",
            displayName = "Google Calendar",
            marketplace = OFFICIAL_MARKETPLACE,
            category = MarketplaceCategory.GOOGLE_WORKSPACE,
            descriptionEn = "Check availability, create or update events, and RSVP.",
            descriptionPt = "Consulte agenda, crie ou edite eventos e responda convites.",
            authMode = PluginAuthMode.AGY_PLUGIN_OAUTH,
            authProviderLabelEn = "Google",
            authProviderLabelPt = "Google",
            alpineNotePt = WORKSPACE_NOTE_PT,
            alpineNoteEn = WORKSPACE_NOTE_EN,
            isFeatured = true
        ),
        MarketplacePluginEntry(
            id = "gmail",
            displayName = "Gmail",
            marketplace = OFFICIAL_MARKETPLACE,
            category = MarketplaceCategory.GOOGLE_WORKSPACE,
            descriptionEn = "Search, read, draft, and send emails in Gmail.",
            descriptionPt = "Busque, leia, rascunhe e envie e-mails no Gmail.",
            authMode = PluginAuthMode.AGY_PLUGIN_OAUTH,
            authProviderLabelEn = "Google",
            authProviderLabelPt = "Google",
            alpineNotePt = WORKSPACE_NOTE_PT,
            alpineNoteEn = WORKSPACE_NOTE_EN,
            isFeatured = true
        ),

        // Build with Google (official)
        MarketplacePluginEntry(
            id = "github",
            displayName = "GitHub",
            marketplace = OFFICIAL_MARKETPLACE,
            category = MarketplaceCategory.GOOGLE_DEV,
            descriptionEn = "Review pull requests, triage issues, debug Actions, and call the GitHub API.",
            descriptionPt = "Gerencie repositórios, pull requests, issues e GitHub Actions.",
            authMode = PluginAuthMode.GITHUB_DEVICE_FLOW,
            authProviderLabelEn = "GitHub",
            authProviderLabelPt = "GitHub",
            isFeatured = true
        ),
        MarketplacePluginEntry(
            id = "firebase",
            displayName = "Firebase",
            marketplace = OFFICIAL_MARKETPLACE,
            category = MarketplaceCategory.GOOGLE_DEV,
            descriptionEn = "Build and operate apps with Firestore, Auth, Hosting, and App Hosting.",
            descriptionPt = "Crie e gerencie apps com Firestore, Auth, Hosting e App Hosting.",
            authMode = PluginAuthMode.NONE,
            isFeatured = true
        ),
        MarketplacePluginEntry(
            id = "google-cloud-developer",
            displayName = "Google Cloud Developer",
            marketplace = OFFICIAL_MARKETPLACE,
            category = MarketplaceCategory.GOOGLE_DEV,
            descriptionEn = "Deploy and manage Google Cloud safely with gcloud CLI guidance and IAM/ADC.",
            descriptionPt = "Implante e gerencie serviços no Google Cloud com guia seguro de gcloud e IAM.",
            authMode = PluginAuthMode.NONE,
            isFeatured = true
        ),
        MarketplacePluginEntry(
            id = "gemini-api",
            displayName = "Gemini API",
            marketplace = OFFICIAL_MARKETPLACE,
            category = MarketplaceCategory.GOOGLE_DEV,
            descriptionEn = "Build apps with the Gemini Interactions, Live, and multimodal APIs plus docs MCP.",
            descriptionPt = "Desenvolva com as APIs do Gemini (texto, imagem, vídeo e Live) e docs MCP.",
            authMode = PluginAuthMode.NONE,
            isFeatured = true
        ),
        MarketplacePluginEntry(
            id = "google-antigravity-sdk",
            displayName = "Google Antigravity SDK",
            marketplace = OFFICIAL_MARKETPLACE,
            category = MarketplaceCategory.GOOGLE_DEV,
            descriptionEn = "Use the Google Antigravity Python SDK to build custom AI agents.",
            descriptionPt = "Use o SDK Python do Google Antigravity para criar agentes de IA.",
            authMode = PluginAuthMode.NONE
        ),
        MarketplacePluginEntry(
            id = "android-cli-plugin",
            displayName = "Android CLI",
            marketplace = OFFICIAL_MARKETPLACE,
            category = MarketplaceCategory.GOOGLE_DEV,
            descriptionEn = "Core tools and workflows for developing and inspecting Android apps.",
            descriptionPt = "Ferramentas e fluxos essenciais para desenvolver e testar apps Android.",
            authMode = PluginAuthMode.NONE
        ),
        MarketplacePluginEntry(
            id = "flutter",
            displayName = "Dart & Flutter",
            marketplace = OFFICIAL_MARKETPLACE,
            category = MarketplaceCategory.GOOGLE_DEV,
            descriptionEn = "Official Dart and Flutter skills, rules, custom agents, and Dart MCP server.",
            descriptionPt = "Skills, regras, agentes e servidor MCP oficiais para Dart e Flutter.",
            authMode = PluginAuthMode.NONE
        ),
        MarketplacePluginEntry(
            id = "chrome-devtools-plugin",
            displayName = "Chrome DevTools",
            marketplace = OFFICIAL_MARKETPLACE,
            category = MarketplaceCategory.GOOGLE_DEV,
            descriptionEn = "Browser automation, debugging, and performance audits via Chrome DevTools.",
            descriptionPt = "Automação web, depuração e auditoria de performance com Chrome DevTools.",
            authMode = PluginAuthMode.NONE
        ),
        MarketplacePluginEntry(
            id = "google_maps_platform",
            displayName = "Google Maps Platform",
            marketplace = OFFICIAL_MARKETPLACE,
            category = MarketplaceCategory.GOOGLE_DEV,
            descriptionEn = "Integration guides and tools for Google Maps, Places, and Routes APIs.",
            descriptionPt = "Guias e ferramentas para integrar APIs do Google Maps, Places e Rotas.",
            authMode = PluginAuthMode.NONE
        ),
        MarketplacePluginEntry(
            id = "google-developer-knowledge",
            displayName = "Google Developer Knowledge",
            marketplace = OFFICIAL_MARKETPLACE,
            category = MarketplaceCategory.GOOGLE_DEV,
            descriptionEn = "Search official documentation for Google Cloud, Gemini, Android, and Firebase.",
            descriptionPt = "Pesquise documentação oficial do Google Cloud, Gemini, Android e Firebase.",
            authMode = PluginAuthMode.NONE
        ),

        // Partners (remote MCP OAuth via /mcp)
        MarketplacePluginEntry(
            id = "canva",
            displayName = "Canva",
            marketplace = PARTNERS_MARKETPLACE,
            category = MarketplaceCategory.PARTNERS,
            descriptionEn = "Create, edit, review, resize, and brand-check Canva designs via MCP.",
            descriptionPt = "Crie, edite, revise e redimensione designs do Canva via MCP.",
            authMode = PluginAuthMode.AGY_MCP_OAUTH,
            mcpServerKey = "canva",
            authProviderLabelEn = "Canva",
            authProviderLabelPt = "Canva",
            isFeatured = true
        ),
        MarketplacePluginEntry(
            id = "vercel-plugin",
            displayName = "Vercel",
            marketplace = PARTNERS_MARKETPLACE,
            category = MarketplaceCategory.PARTNERS,
            descriptionEn = "Build and deploy web apps and AI agents on Vercel with the official MCP server.",
            descriptionPt = "Crie e publique apps web e agentes de IA na Vercel via MCP oficial.",
            authMode = PluginAuthMode.AGY_MCP_OAUTH,
            mcpServerKey = "vercel",
            authProviderLabelEn = "Vercel",
            authProviderLabelPt = "Vercel",
            isFeatured = true
        ),
        MarketplacePluginEntry(
            id = "figma",
            displayName = "Figma",
            marketplace = PARTNERS_MARKETPLACE,
            category = MarketplaceCategory.PARTNERS,
            descriptionEn = "Turn Figma designs into code, map components, and inspect files via MCP.",
            descriptionPt = "Converta designs do Figma em código e inspecione arquivos via MCP.",
            authMode = PluginAuthMode.AGY_MCP_OAUTH,
            mcpServerKey = "figma",
            authProviderLabelEn = "Figma",
            authProviderLabelPt = "Figma",
            isFeatured = true
        ),
        MarketplacePluginEntry(
            id = "notion",
            displayName = "Notion",
            marketplace = PARTNERS_MARKETPLACE,
            category = MarketplaceCategory.PARTNERS,
            descriptionEn = "Connect to your Notion workspace for docs, specs, trackers, and research.",
            descriptionPt = "Conecte seu workspace do Notion para docs, anotações e projetos.",
            authMode = PluginAuthMode.AGY_MCP_OAUTH,
            mcpServerKey = "notion",
            authProviderLabelEn = "Notion",
            authProviderLabelPt = "Notion",
            isFeatured = true
        ),
        MarketplacePluginEntry(
            id = "linear",
            displayName = "Linear",
            marketplace = PARTNERS_MARKETPLACE,
            category = MarketplaceCategory.PARTNERS,
            descriptionEn = "Manage issues, projects, and documents across your Linear workspace.",
            descriptionPt = "Gerencie tarefas, projetos e documentos no seu workspace do Linear.",
            authMode = PluginAuthMode.AGY_MCP_OAUTH,
            mcpServerKey = "linear",
            authProviderLabelEn = "Linear",
            authProviderLabelPt = "Linear",
            isFeatured = true
        ),
        MarketplacePluginEntry(
            id = "stripe",
            displayName = "Stripe",
            marketplace = PARTNERS_MARKETPLACE,
            category = MarketplaceCategory.PARTNERS,
            descriptionEn = "Manage customers, payments, and subscriptions via the Stripe MCP server.",
            descriptionPt = "Gerencie clientes, pagamentos e assinaturas pelo servidor MCP do Stripe.",
            authMode = PluginAuthMode.AGY_MCP_OAUTH,
            mcpServerKey = "stripe",
            authProviderLabelEn = "Stripe",
            authProviderLabelPt = "Stripe"
        ),
        MarketplacePluginEntry(
            id = "supabase",
            displayName = "Supabase",
            marketplace = PARTNERS_MARKETPLACE,
            category = MarketplaceCategory.PARTNERS,
            descriptionEn = "Manage Supabase projects, Postgres schemas, and Edge Functions via MCP.",
            descriptionPt = "Gerencie projetos Supabase, bancos Postgres e Edge Functions via MCP.",
            authMode = PluginAuthMode.AGY_MCP_OAUTH,
            mcpServerKey = "mcp",
            authProviderLabelEn = "Supabase",
            authProviderLabelPt = "Supabase"
        ),
        MarketplacePluginEntry(
            id = "dropbox",
            displayName = "Dropbox",
            marketplace = PARTNERS_MARKETPLACE,
            category = MarketplaceCategory.PARTNERS,
            descriptionEn = "Search, inspect, summarize, and organize files in Dropbox.",
            descriptionPt = "Busque, inspecione, resuma e organize arquivos no Dropbox.",
            authMode = PluginAuthMode.AGY_MCP_OAUTH,
            mcpServerKey = "dropbox",
            authProviderLabelEn = "Dropbox",
            authProviderLabelPt = "Dropbox"
        ),
        MarketplacePluginEntry(
            id = "sentry",
            displayName = "Sentry",
            marketplace = PARTNERS_MARKETPLACE,
            category = MarketplaceCategory.PARTNERS,
            descriptionEn = "Investigate production errors, alerts, and releases in Sentry.",
            descriptionPt = "Investigue erros em produção, alertas e releases no Sentry.",
            authMode = PluginAuthMode.AGY_MCP_OAUTH,
            mcpServerKey = "sentry",
            authProviderLabelEn = "Sentry",
            authProviderLabelPt = "Sentry"
        ),
        MarketplacePluginEntry(
            id = "trello",
            displayName = "Trello",
            marketplace = PARTNERS_MARKETPLACE,
            category = MarketplaceCategory.PARTNERS,
            descriptionEn = "Work with Trello boards, lists, cards, and checklists via MCP.",
            descriptionPt = "Gerencie quadros, listas, cartões e checklists no Trello via MCP.",
            authMode = PluginAuthMode.AGY_MCP_OAUTH,
            mcpServerKey = "trello",
            authProviderLabelEn = "Trello",
            authProviderLabelPt = "Trello"
        ),
        MarketplacePluginEntry(
            id = "zapier",
            displayName = "Zapier",
            marketplace = PARTNERS_MARKETPLACE,
            category = MarketplaceCategory.PARTNERS,
            descriptionEn = "Automate workflows across thousands of apps via Zapier MCP.",
            descriptionPt = "Automatize fluxos entre milhares de apps via Zapier MCP.",
            authMode = PluginAuthMode.AGY_MCP_OAUTH,
            mcpServerKey = "zapier",
            authProviderLabelEn = "Zapier",
            authProviderLabelPt = "Zapier"
        ),
        MarketplacePluginEntry(
            id = "netlify",
            displayName = "Netlify",
            marketplace = PARTNERS_MARKETPLACE,
            category = MarketplaceCategory.PARTNERS,
            descriptionEn = "Build and deploy sites, functions, and databases on Netlify.",
            descriptionPt = "Crie e publique sites, funções e bancos de dados na Netlify.",
            authMode = PluginAuthMode.AGY_MCP_OAUTH,
            mcpServerKey = "netlify",
            authProviderLabelEn = "Netlify",
            authProviderLabelPt = "Netlify"
        ),
        MarketplacePluginEntry(
            id = "firecrawl",
            displayName = "Firecrawl",
            marketplace = PARTNERS_MARKETPLACE,
            category = MarketplaceCategory.PARTNERS,
            descriptionEn = "Search the web and scrape pages into clean Markdown or structured data.",
            descriptionPt = "Pesquise na web e extraia páginas em Markdown ou dados estruturados.",
            authMode = PluginAuthMode.AGY_MCP_OAUTH,
            mcpServerKey = "firecrawl",
            authProviderLabelEn = "Firecrawl",
            authProviderLabelPt = "Firecrawl"
        ),
        MarketplacePluginEntry(
            id = "superpowers",
            displayName = "Superpowers",
            marketplace = PARTNERS_MARKETPLACE,
            category = MarketplaceCategory.PARTNERS,
            descriptionEn = "Structured engineering workflows for planning, execution, and reviews.",
            descriptionPt = "Fluxos estruturados de engenharia para planejamento e revisão de código.",
            authMode = PluginAuthMode.NONE
        )
    )

    private val byId: Map<String, MarketplacePluginEntry> = entries.associateBy { it.id.lowercase(Locale.ROOT) }

    fun findById(id: String): MarketplacePluginEntry? {
        return byId[id.trim().lowercase(Locale.ROOT)]
    }

    fun filter(query: String, category: MarketplaceCategory): List<MarketplacePluginEntry> {
        val normalizedQuery = query.trim().lowercase(Locale.ROOT)
        return entries.filter { entry ->
            val categoryMatch = category == MarketplaceCategory.ALL || entry.category == category
            if (!categoryMatch) return@filter false
            if (normalizedQuery.isEmpty()) return@filter true
            entry.id.lowercase(Locale.ROOT).contains(normalizedQuery) ||
                entry.displayName.lowercase(Locale.ROOT).contains(normalizedQuery) ||
                entry.descriptionEn.lowercase(Locale.ROOT).contains(normalizedQuery) ||
                entry.descriptionPt.lowercase(Locale.ROOT).contains(normalizedQuery) ||
                entry.marketplace.lowercase(Locale.ROOT).contains(normalizedQuery)
        }
    }

    /**
     * Checks local disk token stores without ever logging or returning secret values.
     */
    fun detectConnectedPlugins(
        homeDir: File,
        installedPluginIds: Set<String>
    ): Map<String, Boolean> {
        val credentials = PluginCredentials(homeDir)
        val installed = installedPluginIds.mapTo(mutableSetOf()) { it.trim().lowercase(Locale.ROOT) }
        return entries.filter { it.requiresAuth && it.id in installed && credentials.stamp(it.id) != null }
            .associate { it.id to true }
    }
}
