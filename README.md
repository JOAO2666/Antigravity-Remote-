# AGY Remote

<div align="center">

**Cliente mobile dual-mode para Google Antigravity (`agy`), OpenCode e Codex — execução local on-device no Android e controle remoto P2P criptografado ponta a ponta via `iroh` QUIC.**

![Release](https://img.shields.io/badge/release-v1.3.6-15803D?style=flat-square)
![Platform](https://img.shields.io/badge/Android-12%2B%20(ARM64)-3DDC84?style=flat-square&logo=android&logoColor=white)
![iOS](https://img.shields.io/badge/iOS%20%2F%20watchOS-26-000000?style=flat-square&logo=apple&logoColor=white)
![Stack](https://img.shields.io/badge/Kotlin%20%7C%20Compose%20%7C%20Rust-1B2023?style=flat-square)
![Transport](https://img.shields.io/badge/Transport-iroh%20QUIC%20E2EE-0F766E?style=flat-square)
![License](https://img.shields.io/badge/License-AGPL--3.0-2E7D32?style=flat-square)

</div>

---

## Visão Geral

O **AGY Remote** unifica dois fluxos de engenharia de software em uma única interface **Liquid Glass** nativa (Jetpack Compose no Android e SwiftUI no iOS/watchOS):

1. **Execução Local On-Device (Android ARM64)** — embute um runtime Linux completo (**Alpine Linux musl + PRoot**), o binário Bionic oficial do **Antigravity CLI (`libagy_engine.so`)**, suporte ao **OpenCode** e **Codex**, terminal PTY nativo, gerenciamento de projetos, diffs, busca de código, tarefas com IA e marketplace completo de plugins (Google Workspace, GitHub e servidores MCP). Tudo roda diretamente no smartphone, sem depender de um computador ligado.
2. **Controle Remoto P2P (`iroh` QUIC)** — conecta o celular diretamente ao seu computador (macOS, Linux ou Windows) executando o daemon `agy-connector`, sem servidores centrais intermediando conversas, arquivos ou aprovações. O push relay vê apenas payloads cifrados de tamanho fixo.

---

## Interface

Capturas reais executadas em um **Samsung Galaxy S20 FE (Android 13, `pt-BR`)**:

| Tela Inicial (Liquid Glass) | Modelos — Antigravity CLI | Modelos — OpenCode |
| :---: | :---: | :---: |
| <img src="docs/screenshots/01-home.png" alt="Tela inicial do AGY Remote com tema verde Liquid Glass" width="250" /> | <img src="docs/screenshots/02-modelos-antigravity.png" alt="Seletor de modelos do Antigravity CLI" width="250" /> | <img src="docs/screenshots/03-modelos-opencode.png" alt="Seletor de modelos do OpenCode" width="250" /> |
| *Saudação dinâmica personalizada, seletor de modo (`Padrão`, `Aceitar edições`, `Automático`, `Plano`, `Turbo`), cota no topo e botão de Live Voice.* | *Catálogo atualizado em segundo plano com seleção direta por modelo e tier.* | *Catálogo vivo via `models.dev` (incluindo modelos gratuitos) e suporte a esforço `#variant` na v1.3.6.* |

| Plugins & Marketplace | Ecossistema | Ajustes |
| :---: | :---: | :---: |
| <img src="docs/screenshots/04-plugins-marketplace.png" alt="Marketplace de plugins com GitHub conectado e Google Workspace" width="250" /> | <img src="docs/screenshots/05-ecossistema.png" alt="Central de Ecossistema" width="250" /> | <img src="docs/screenshots/06-ajustes.png" alt="Ajustes do AGY Remote em modo local" width="250" /> |
| *Instalação e autenticação OAuth / Device Flow direto no app para Google Workspace, GitHub e parceiros MCP.* | *Acesso unificado a servidores MCP, plugins, skills/regras/hooks e motores de IA.* | *Conexão local `Online · 0 ms`, aparência, ambiente local, voz/áudio e diagnóstico.* |

---

## Recursos Principais

### Motores de IA (Multi-Engine)
- **Antigravity CLI (`agy`)** — motor Bionic ARM64 integrado, com streaming NDJSON bidirecional, raciocínio, uso de ferramentas, cotas e detecção automática de perfil da conta Google.
- **OpenCode** — executado dentro do rootfs Alpine Linux via PRoot com catálogo atualizado de `models.dev` (modelos gratuitos e pagos), streaming JSON e controle de **esforço de raciocínio** (`Padrão`, `Low`, `Medium`, `High`, `XHigh`, `Max`) enviado diretamente como `--model provider/model#variant` (OpenCode v2).
- **Codex** — integração com `codex exec --json` dentro do ambiente local com seleção de modelos e níveis de esforço.

### Ecossistema, Plugins & Autenticação Real
- **Google Workspace (6 plugins oficiais)** — `Google Drive`, `Google Docs`, `Google Sheets`, `Google Slides`, `Google Calendar` e `Gmail` com OAuth 2.0 via Chrome Custom Tabs, servidor loopback e fallback de colagem de código. Todos os binários `linux_arm64` são fixados/validados no build estático (`1015343799`) sem dependência de glibc (`PT_INTERP`), garantindo execução confiável dentro do Alpine musl/PRoot.
- **GitHub (`gh` v2.103.3)** — autenticação via Device Flow com detecção automática de código e verificação de integridade SHA-256 no download.
- **13 Parceiros MCP** — Canva, Vercel, Figma, Notion, Linear, Stripe, Supabase, Dropbox, Sentry, Trello, Zapier, Netlify e Firecrawl via OAuth MCP.
- **Skills, Regras e Hooks** — inspeção, edição e sincronização automática entre o workspace mobile e o ambiente Alpine.

### Voz em Tempo Real & Ferramentas de Engenharia
- **Live Voice (Full-Duplex)** — pipeline de voz PCM16 com VAD (detecção de atividade de voz), leitura contínua opcional, narração de passos de ferramentas e taxa de fala ajustável.
- **Ferramentas integradas no composer e no menu lateral** — Terminal Linux PTY completo, visualizador de `git diff`, busca de código, gerenciador de projetos/arquivos, lista de tarefas com runner de IA (To-Do), artefatos, inspeção de Swarm e logs estruturados.
- **Métricas por turno e cotas** — duração real do turno, contagem compacta de tokens (`entrada`, `saída`, `raciocínio` e `total`), créditos de IA e janelas de renovação do plano.

### Experiência Remota P2P
- **Zero servidores centrais no plano de dados** — tráfego direto entre celular e computador via **`iroh` QUIC** com criptografia ponta a ponta.
- **Pareamento zero-trust** — código QR ou texto de uso único (expira em 10 minutos) com confirmação de 6 dígitos derivados das chaves de ambos os dispositivos; o computador nunca exibe o número.
- **Notificações acionáveis** — aprovações `Allow / Deny` direto da notificação através de um push relay open-source que transporta apenas envelopes cifrados de tamanho fixo.

---

## Arquitetura

```mermaid
flowchart TB
    subgraph UI["Camada de Apresentação (Jetpack Compose • Liquid Glass)"]
        Home["ZeroState / Chat / Live Voice"]
        Sheets["ModelPicker • Usage • Plugins • Settings"]
        Tools["Terminal PTY • Diff • Code Search • To-Do"]
    end

    subgraph State["Estado & Contrato de Transporte"]
        VM["WorkspaceViewModel"]
        T["Transport Abstraction"]
    end

    subgraph Local["Modo Local (On-Device ARM64)"]
        LWT["LocalWorkspaceTransport"]
        SJM["StreamJsonManager / Adapters"]
        PRoot["PRoot + Alpine Linux (musl)"]
        Bionic["libagy_engine.so (Bionic)"]
        Static["Static ELF64 CLIs (gh, Workspace 1015343799)"]
        OC["OpenCode v2 (--model id#variant) & Codex"]
    end

    subgraph Remote["Modo Remoto (P2P E2EE)"]
        JNI["Rust JNI (agy-p2p-jni)"]
        QUIC["iroh QUIC Direct / Relay Fallback"]
        Conn["agy-connector (macOS / Linux / Windows)"]
        Push["Cloudflare Worker Push Relay (E2EE)"]
    end

    UI --> VM --> T
    T -->|local| LWT --> SJM
    SJM --> PRoot
    PRoot --> Bionic
    PRoot --> Static
    PRoot --> OC
    T -->|remote| JNI --> QUIC --> Conn
    Conn --> Push
```

### Decisões de Engenharia Relevantes
- **Compatibilidade ELF64 estática no Android (`musl` vs `glibc`)**: o rootfs embarcado usa Alpine Linux (musl) sem runtime glibc. Na v1.3.6, `PluginAuthPtyManager` inspeciona os program headers ELF64 (`PT_INTERP == 3`) antes de executar ou reutilizar qualquer CLI do Google Workspace; binários dinâmicos antigos (`986250228` / `1013145354`) são automaticamente descartados, o script launcher é promovido para `1015343799` e os symlinks apontam direto para o binário estático verificado.
- **Abstração de esforço por motor**: modelos Antigravity CLI que já codificam o esforço no próprio ID (ex.: `gemini-neon-high`) permanecem sem linha redundante de esforço; já o OpenCode mantém preferência própria (`openCodeEffort`) e aplica `#variant` na CLI v2 sem interferir nos demais motores.
- **Extração de causa-raiz em falhas PRoot**: erros como `fatal error: see 'libproot.so --help'.` são filtrados em favor da linha diagnóstica real (`proot error: ...`), evitando mensagens opacas para o usuário.
- **Layout de cabeçalhos resiliente**: `SheetBar` utiliza `Row` com `weight(1f)` em vez de padding horizontal fixo, eliminando sobreposição entre títulos longos em português (`"Adicionar ao Agy"`, `"Selecionar modelo"`) e o botão `"Concluído"`.

---

## Segurança e Privacidade

- **Criptografia de ponta a ponta**: todo tráfego remoto passa por `iroh` QUIC autenticado pelas chaves públicas dos dispositivos pareados.
- **Proteção de tela em fluxos sensíveis**: janelas de autenticação de plugins/OAuth aplicam `FLAG_SECURE` e marcam códigos copiados com `EXTRA_IS_SENSITIVE` no Android 13+.
- **Redação automática de segredos**: logs e mensagens de erro sanitizam `code`, `state`, `client_secret`, `access_token`, `refresh_token`, `id_token`, tokens `Bearer`, `ya29.*` e tokens do GitHub (`gh*_*`, `github_pat_*`).
- **Verificação de integridade**: o instalador do `agy-connector` valida assinatura Ed25519 + SHA-256 do manifesto; o download da CLI `gh` valida hash SHA-256 fixado em código.
- **Controle explícito de permissões**: o modo `Turbo` pode ser bloqueado no computador (`agy-connector set-turbo off`), e pastas sensíveis (`/` ou `~`) não são expostas para anexos sem liberação explícita (`agy-connector add-workspace`).

---

## Estrutura do Repositório

| Diretório | Responsabilidade |
| :--- | :--- |
| `mobile/android/` | Aplicativo Android (Kotlin, Jetpack Compose, `libproot.so`, ponte PTY C, JNI Rust). |
| `mobile/ios/` | Aplicativo iOS 26 / watchOS 26 (SwiftUI, `NotificationService`, `Shared`, `project.yml`). |
| `server/` | Workspace Rust: `agy-connector`, `agy-p2p-common`, `agy-p2p-ffi` (iOS), `agy-p2p-jni` (Android) e `vendor/`. |
| `relay/` | Push relay open-source (Cloudflare Worker, AGPL-3.0). |
| `docs/` | Protocolo, requisitos da ponte, localização, push Android e capturas de tela (`docs/screenshots/`). |

---

## Instalação do Conector (Modo Remoto)

Execute no computador onde o `agy` está instalado:

### macOS e Linux (`x86_64` / `arm64`)
```sh
curl -fsSL https://n4t.su/agy/ | sh
agy-connector up      # inicia em segundo plano
agy-connector pair    # gera QR Code + código de uso único (10 min)
agy-connector down    # encerra o daemon
```

Para iniciar automaticamente no login (`LaunchAgent` no macOS / `systemd --user` no Linux):
```sh
curl -fsSL https://n4t.su/agy/ | sh -s -- --service
```

### Windows (PowerShell)
```powershell
irm https://raw.githubusercontent.com/NarYuki/agy-remote/main/server/scripts/install.ps1 | iex
```

### Comandos úteis
```sh
agy-connector devices             # lista dispositivos pareados
agy-connector unpair <id>         # remove um dispositivo
agy-connector reset-pairing       # revoga todos os pareamentos
agy-connector set-turbo off       # bloqueia execução sem aprovação
agy-connector add-workspace <dir> # libera pasta para anexos
agy-connector check               # testa a comunicação com o agy
agy-connector update              # atualiza o conector (verifica Ed25519 + SHA-256)
```

---

## Compilando a partir do Código-Fonte

**Pré-requisitos:** JDK 17, Android SDK/NDK, Rust (stable via `rustup`), Node.js 20+ (para o relay) e Xcode 26 + `xcodegen` (para iOS).

```sh
# 1. Conector (macOS / Linux)
server/scripts/build_connector.sh
(cd server && cargo test)

# 2. Android (ARM64)
cd mobile/android
./native/build-rust.sh                          # compila agy-p2p-jni -> app/src/main/jniLibs
./gradlew :app:testDebugUnitTest                # executa toda a suíte de testes unitários
./gradlew :app:assembleRelease                  # gera APK release

# 3. iOS
mobile/ios/scripts/build_xcframework.sh
cd mobile/ios
cp Config/Signing.local.xcconfig.example Config/Signing.local.xcconfig
xcodegen generate
open AntigravityRemote.xcodeproj

# 4. Push Relay
cd relay && npm install && npm test
```

> **Assinatura de release:** o Gradle lê keystore e senhas apenas de propriedades/variáveis de ambiente (`AGY_UPLOAD_STORE_FILE`, `AGY_UPLOAD_STORE_PASSWORD`, `AGY_UPLOAD_KEY_ALIAS`, `AGY_UPLOAD_KEY_PASSWORD`). Nunca comite arquivos `.jks`, `google-services.json` ou `.apk` no repositório.

---

## Status Atual

- **Android (Local + Remoto P2P):** `v1.3.6` (`versionCode 11`, `arm64-v8a`)
- **Conector:** `agy-connector` `0.2.7`

### Novidades da `v1.3.6`
- Correção de **todos os 6 plugins do Google Workspace** (`gdrive`, `gdocs`, `gsheets`, `gslides`, `gcalendar`, `gmail`) eliminando o erro `libproot.so --help` com binários ARM64 estáticos (`1015343799`), checagem ELF64 `PT_INTERP` e atualização automática de scripts launcher antigos.
- Melhoria no diagnóstico de falhas do PRoot (exibe a causa real em vez do trailer genérico `--help`).
- Seletor de **Esforço** (`Padrão`, `Low`, `Medium`, `High`, `XHigh`, `Max`) integrado ao **OpenCode v2** via `--model provider/model#variant`, mantendo o Antigravity CLI limpo sem linha redundante.
- Correção definitiva da sobreposição de títulos no `SheetBar` (`"Adicionar ao Agy"`, `"Selecionar modelo"` x `"Concluído"`).
- Remoção do bloco de conversas anteriores da tela inicial e formatação curta do nome na saudação (ex.: `"João Emanuel"`).
- Nova documentação completa em português (`pt-BR`) com capturas reais do app.

---

## Documentação Complementar

- [`docs/protocol.md`](docs/protocol.md) — especificação do protocolo app ↔ conector
- [`docs/bridge.md`](docs/bridge.md) — requisitos da ponte com o CLI
- [`docs/releasing-connector.md`](docs/releasing-connector.md) — empacotamento e assinatura de releases do conector
- [`docs/LOCALIZATION.md`](docs/LOCALIZATION.md) — guia de localização e manutenção de idiomas
- [`docs/push-android.md`](docs/push-android.md) — configuração de push (FCM) no Android
- [`relay/README.md`](relay/README.md) — deploy do push relay próprio
- [`docs/privacy.html`](docs/privacy.html) — política de privacidade

---

## Licença

Distribuído sob a licença **AGPL-3.0** — consulte [`LICENSE`](LICENSE).
