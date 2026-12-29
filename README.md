# AGY

**Converse com um agente de programação, revise mudanças e use o terminal no Android.** O AGY executa o Antigravity CLI, o OpenCode ou o Codex no próprio aparelho. Para trabalhar em um projeto do computador, conecte o celular ao `agy-connector` por uma sessão P2P criptografada.

![Android 12 ou superior](https://img.shields.io/badge/Android-12%2B%20%C2%B7%20ARM64-15803D?style=flat-square)
![Versão Android](https://img.shields.io/badge/Android-v1.3.13%20%C2%B7%2020-15803D?style=flat-square)
![Tecnologias](https://img.shields.io/badge/Kotlin-Compose%20%C2%B7%20Rust-163829?style=flat-square)
![Licença](https://img.shields.io/badge/Licen%C3%A7a-AGPL--3.0-163829?style=flat-square)

## Primeiros passos

| Onde está o projeto? | Como começar |
| --- | --- |
| No celular | Selecione **Este Dispositivo**, abra **Ajustes → Ambiente Local** e instale o motor desejado. Para OpenCode e Codex, conclua também a configuração do Alpine Linux. |
| No computador | Inicie o [conector](#pareamento-com-o-computador), gere o código de pareamento e confirme a conexão. Escolha a pasta do projeto no menu lateral. |

O modo local dispensa um computador ligado. Downloads, login e chamadas a modelos hospedados por terceiros ainda dependem de internet. O provedor escolhido define os custos, os limites de uso e as variantes de cada modelo.

## O que mudou no Android 1.3.13

- **Gmail OAuth com diagnóstico imediato:** validação tipada de JSON Desktop vs Web no diálogo de login do Gmail (com checklist de configuração no Google Cloud Console), detecção antecipada de erros fatais (`403 restricted_client`, `Unregistered scope(s)`, `invalid_client`, `redirect_uri_mismatch`, `access_denied` e API desativada) sem travar em loop.
- **Bolha verde Liquid Glass refinada:** mensagens enviadas pelo usuário no chat principal, no **Dots**, no renderer legado e na prévia de configuração agora usam gradiente esmeralda translúcido, borda especular sutil e contraste calibrado nos temas claro e escuro.
- **Empilhamento automático de perguntas (fila FIFO):** envie novas mensagens mesmo enquanto o agente responde, tanto no chat principal quanto no **Dots**. Os itens empilhados exibem numeração, remoção individual, **Limpar** e disparo automático na sequência.
- **Dots em Liquid Glass, nova copy e identidade Ultron:** eliminação da borda preta no composer inferior, fundo aurora luminoso em repouso (animando apenas durante o raciocínio), botões iniciais translúcidos, descrição natural sem nomes de arquivos crus, cabeçalho sem cortes e identidade padrão **Ultron** com avatar circular sem alterar a conta Google/Antigravity.
- **Instalação isolada do OpenCode:** o progresso de preparação do Micro Linux e download agora aparece exclusivamente no cartão do motor selecionado (`activeInstallEngine`), evitando exibir progresso simultâneo no cartão do Antigravity.
- **Geração de imagem ponta a ponta:** suporte a `MdKind.Image` no chat principal e no **Dots** (`![alt](src)`, `data:image/...;base64,...`, linhas `Generated image is saved at:` e caminhos locais seguros), decodificação com correção EXIF, zoom em tela cheia, **Salvar** em `Pictures/AGY` e **Compartilhar** via `FileProvider` (também aplicado ao `ImageCard` legado).

## O que mudou no Android 1.3.12

- **Liquid Glass real no composer e nos controles do Dots:** a barra inferior, a pílula de modos e os botões do cabeçalho do **Dots** agora refratam o fundo aurora e as mensagens com o mesmo `HazeState` + `LayerBackdrop` do chat principal, eliminando o fundo preto opaco.
- **Identidade da conta corrigida (sem slugs de plugins):** `AccountProfileResolver` exclui diretórios de plugins/marketplaces/skills/MCP, rejeita identificadores técnicos (como `antigravity-plugins-official`) e limpa automaticamente valores inválidos já salvos para exibir apenas o nome real da conta ou do dispositivo.
- **Ícone limpo de dispositivo em Ajustes, Conectores, barra lateral e topo:** enquanto não houver foto real da conta Google em cache, o app exibe novamente o ícone circular clássico do dispositivo em vez do círculo com iniciais.

## O que mudou no Android 1.3.11

- **Transições da direita para a esquerda e revelação do avatar no Dots:** abrir o **Dots**, tocar na foto para entrar no painel central e abrir **SOUL.md**, **MEMORY.md**, **IDENTITY.md** ou a **Tela do PC** usam transições horizontais completas da direita para a esquerda com animação elástica do avatar.
- **Fundo aurora completo no Dots:** o **Dots** agora compartilha as mesmas cortinas AGSL, curvas luminosas verdes (`AuroraRibbons`) e brilho superior (`HeaderGlow`) do chat principal — movendo-se continuamente enquanto o agente pensa e congelando por completo assim que entrega a resposta.
- **Menu `+` completo e seletor de modelos no Dots:** o cabeçalho do **Dots** traz o seletor Liquid Glass de modelo/esforço, e o botão **+** abre todos os recursos do chat normal (Câmera, Fotos, Arquivos, Colar, contexto `@`, comandos `/`, Voz ao Vivo, Diff, Busca, Terminal, Tarefas, Artefatos, Projetos, Swarm, Logs e agendamento 24h).
- **Páginas completas `SOUL.md`, `MEMORY.md`, `IDENTITY.md` e compartilhamento de avatar:** leitura Markdown e editor monoespaçado em tela cheia com menu `⋯` (Compartilhar, Copiar, Colar, Salvar no Google Drive, Baixar como PDF, Baixar e Excluir), cartão **Compartilhar meu avatar** e aprendizado contínuo de memórias em dispositivo durante o uso do chat.
- **Resolução de conta Google e orientação EXIF de fotos:** varredura ampliada de credenciais locais com renovação OAuth, consulta às APIs Google UserInfo/People/Drive, exibição da foto no anel superior e normalização automática de rotação/espelhamento EXIF ao escolher fotos da galeria ou câmera.

## O que mudou no Android 1.3.10

- **Dots (agente pessoal contínuo 24h):** acessível em **Ferramentas → Dots** e no menu **+**, com chat infinito em JSONL, identidade independente da conta principal e execução agendada em segundo plano via WorkManager.
- **Terminal local ou Tela do PC:** no modo local, a aba de controle abre o terminal PTY. No modo pareado com o computador, abre o painel remoto P2P com atalho opcional para VNC/RDP externo.
- **Enxame em Liquid Glass (pt-BR):** o painel **Swarm** e as notificações de sessão foram padronizados com o visual verde Liquid Glass e o nome **AGY**.

## O que mudou no Android 1.3.9

- Em **Ajustes → Notificações**, permita que o Android avise quando o agente terminar, falhar ou precisar da sua resposta. Sem Firebase, os avisos funcionam enquanto o AGY acompanha o turno, inclusive em segundo plano enquanto o processo continua ativo. Com o app encerrado, o envio remoto exige [Firebase e relay](docs/push-android.md).
- Em **Ajustes → Modelo → Esforço**, o Codex oferece os níveis disponíveis no modelo escolhido. A preferência continua nas próximas mensagens, inclusive ao retomar uma conversa. O OpenCode mantém a própria seleção.
- Para ver o saldo em **Uso**, entre no Codex pelo ChatGPT. O app consulta as janelas que a conta informa e destaca o menor saldo restante. Chaves de API usam cobrança separada. O consumo de tokens da conversa e os limites do plano são métricas distintas.
- O chat usa o MathJax incluído no APK para exibir fórmulas em parágrafos, listas, citações e tabelas. Use `\(x^2\)` no texto e `\[\frac{1}{2}\]` para um bloco. Deslize sobre uma fórmula longa para ler o restante e toque no ícone de cópia para obter o LaTeX.
- **Citar** exibe uma prévia de até duas linhas acima do rascunho. O **×** remove a citação. Ao enviar, o agente recebe o trecho completo junto com a pergunta.
- **Voltar** retorna à página anterior em Ambiente Local, Conectores e no seletor de modelos. A tela inicial tem novas curvas de luz e tipografia. **Ajustes → Sobre → Versão** apresenta a história do AGY e os projetos que o inspiraram.

## Recursos do app

- **Troca de motor.** Em **Conectores → Este Dispositivo (Local)**, escolha Antigravity, OpenCode ou Codex. O AGY mostra o catálogo salvo e o atualiza em segundo plano. Conclua a configuração se o motor ainda não estiver instalado.
- **Câmera e fotos.** O app solicita permissão e abre a câmera com um destino privado. Redimensiona a foto para até 1.600 pixels no lado maior e remove os metadados EXIF. OpenCode e Codex recebem o anexo pela opção nativa da CLI. No Antigravity local, o app solicita a leitura da cópia temporária com a ferramenta `view_file`. A análise depende dos recursos do motor e do modelo.
- **Modos de execução.** Toque ou deslize entre os cinco modos. A escolha entra em vigor ao soltar o dedo. A conversa completa continua disponível para exportação em Markdown.
- **Cotas.** O indicador usa o menor saldo entre as janelas da família selecionada. Por exemplo, se o Sonnet tiver 38% no limite semanal e 94% em cinco horas, o topo mostrará 38%, mesmo com o Gemini em 0%.
- **Interface.** A frase inicial e o nome ficam em linhas separadas. O histórico sem projeto se chama **Chat principal** e a conexão local mostra **Ao vivo**. Ecossistema usa a navegação lateral de Ajustes. A configuração local e a Voz ao Vivo usam o ícone do AGY.
- **Gmail.** O login aceita um cliente OAuth próprio. Veja [como configurar as permissões](#gmail-e-erro-403-restricted_client).

## Interface

| Início | Menu `+` | Histórico no menu lateral |
| :---: | :---: | :---: |
| <img src="docs/screenshots/01-home.png" width="250" alt="Tela inicial do AGY com saudação curta, modelo e esforço" /> | <img src="docs/screenshots/02-adicionar.png" width="250" alt="Menu Adicionar ao AGY com atalhos de ferramentas em duas fileiras alinhadas" /> | <img src="docs/screenshots/06-historico.png" width="250" alt="Conversa do OpenCode em Chat principal com o título da primeira pergunta" /> |

| Antigravity CLI | OpenCode | Esforço do OpenCode |
| :---: | :---: | :---: |
| <img src="docs/screenshots/03-modelos-antigravity.png" width="250" alt="Modelos do Antigravity com níveis integrados ao nome" /> | <img src="docs/screenshots/04-modelos-opencode.png" width="250" alt="Seleção de modelo gratuito do OpenCode com esforço Alto" /> | <img src="docs/screenshots/05-esforco-opencode.png" width="250" alt="Seleção de esforço com sete opções, incluindo Padrão e Máximo" /> |

| Ajustes | Ecossistema | Plugins |
| :---: | :---: | :---: |
| <img src="docs/screenshots/07-ajustes.png" width="250" alt="Ajustes do dispositivo local" /> | <img src="docs/screenshots/08-ecossistema.png" width="250" alt="Acesso a servidores MCP, plugins, regras e motores" /> | <img src="docs/screenshots/09-plugins-marketplace.png" width="250" alt="Marketplace com os plugins do Google Drive e Google Docs" /> |

<img src="docs/screenshots/10-conectores.png" width="250" alt="Conectores com o seletor local de Antigravity, OpenCode e Codex" />

| Citação no chat | Esforço do Codex | Sobre o AGY |
| :---: | :---: | :---: |
| <img src="docs/screenshots/12-citacao.png" width="250" alt="Citação removível sobre o rascunho" /> | <img src="docs/screenshots/13-esforco-codex.png" width="250" alt="Níveis de esforço do Codex no modelo selecionado" /> | <img src="docs/screenshots/11-sobre.png" width="250" alt="Motivação do AGY e links para os projetos" /> |

As treze imagens mostram os componentes Compose do app em português do Brasil, com tema escuro Liquid Glass, a 360 × 800 dp. Os [testes de interface](mobile/android/README.md#capturas-de-tela) renderizam as janelas com Robolectric e gráficos nativos do Android 15. Os nomes, o catálogo e as conversas são dados de demonstração. Os PNGs completos têm 1080 × 2400 pixels.

## Motores e histórico local

| Motor | Execução | Retomada |
| --- | --- | --- |
| Antigravity CLI | Binário Android ARM64 e fluxo JSON | Transcrição e identificador do próprio Antigravity |
| OpenCode | Alpine Linux com PRoot e `opencode run --format json` | `--session ses_…` e preferência de esforço preservada |
| Codex | Alpine Linux com PRoot e `codex exec --json` | `codex exec resume` com o identificador da conversa |

Ao escolher **Alto** no OpenCode, por exemplo, o app envia `--model provedor/modelo#high`. **Padrão** omite o sufixo. O catálogo pode incluir modelos gratuitos e pagos. A disponibilidade de cada variante depende do provedor.

A tela inicial reserva o espaço para a saudação e a mensagem. O histórico fica no menu lateral. Na primeira leitura, o AGY tenta importar as sessões principais do banco compatível do OpenCode, testado com a versão 2.5.1. A importação ignora sessões arquivadas, sessões filhas e pastas sem cadastro. Uma transcrição já existente tem prioridade.

**Privacidade do histórico.** As transcrições podem conter trechos de código, perguntas e saídas de ferramentas. A exclusão pelo menu remove os dados da conversa no histórico do AGY. O banco interno do OpenCode, os registros do Codex e as cópias Markdown exportadas têm ciclos de vida próprios. Revise os arquivos antes de compartilhá-los.

## Ferramentas e integrações

O menu `+` reúne anexos, contexto de arquivos, comandos, voz em tempo real, diff, busca, terminal PTY, tarefas, artefatos, projetos, Swarm e logs. O AGY também apresenta duração, tokens de entrada, saída e raciocínio por turno, além de cotas e janelas de renovação quando disponíveis.

Em **Ajustes → Ecossistema**, configure os servidores MCP, os plugins, as regras, os hooks e os motores.

| Integração | Autenticação e diagnóstico |
| --- | --- |
| Google Drive, Docs, Sheets, Slides, Calendar e Gmail | OAuth no navegador. As seis CLIs de referência usam o build estático ARM64 `1015343799`. |
| GitHub | O `gh` 2.103.3 solicita um código de dispositivo. Confirme o código em [github.com/login/device](https://github.com/login/device). |
| Canva, Vercel, Figma, Notion, Linear, Stripe, Supabase, Dropbox, Sentry, Trello, Zapier, Netlify e Firecrawl | Autorização MCP de cada servidor no Antigravity. Uma credencial de outro servidor não confirma a conexão do plugin escolhido. |

Se a autorização expirar sem possibilidade de renovação, reconecte o plugin. Se o Android negar a execução, confira o ambiente local e repare o PRoot. A linha final `libproot.so --help` costuma aparecer depois da causa do erro. O app prioriza o diagnóstico anterior a ela.

### Gmail e erro 403 restricted_client

Se a página do Google listar permissões não registradas, o cliente usado no login não está autorizado a pedi-las. Reinstalar o Alpine ou o PRoot não resolve esse bloqueio.

1. No seu projeto do Google Cloud, [ative a API Gmail](https://console.cloud.google.com/apis/library/gmail.googleapis.com). Configure a tela de consentimento e os escopos em **Acesso a dados**. Se o projeto estiver em teste, inclua sua conta em **Público-alvo → Usuários de teste**.
2. Em [Clientes](https://console.cloud.google.com/auth/clients), crie um cliente OAuth do tipo **Aplicativo para computador** e baixe o JSON.
3. Em **Ajustes → Ecossistema → Plugins e Marketplaces → Gmail → Conectar**, toque em **Importar JSON**. O padrão pede apenas `gmail.readonly`. Para ler, enviar e alterar mensagens, marque a opção adicional antes de importar. Nesse caso a CLI pede `gmail.modify`.
4. Confira a conta e as permissões no navegador. A autorização depende das regras do Google e da sua organização. Use o cliente padrão somente se ele já tiver acesso aos escopos necessários.

Mantenha o JSON privado. O AGY o lê para iniciar o login e a CLI gerencia a sessão no ambiente local. Nunca anexe esse arquivo, códigos de autorização ou tokens a uma issue. Consulte a [referência de escopos do Gmail](https://developers.google.com/workspace/gmail/api/auth/scopes).

## Pareamento com o computador

Com o Antigravity CLI instalado no computador, revise o instalador do seu sistema antes de executá-lo a partir da raiz do repositório.

**macOS ou Linux**

```sh
sh server/scripts/install.sh
agy-connector up
agy-connector pair
```

**Windows com PowerShell**

```powershell
.\server\scripts\install.ps1
agy-connector up
agy-connector pair
```

Leia o QR code ou cole o código de uso único no app. Ele vale por dez minutos. Confira os seis dígitos mostrados no celular e digite-os no computador. O tráfego entre os dispositivos usa `iroh` sobre QUIC com criptografia de ponta a ponta, inclusive quando precisa de relay.

```sh
agy-connector check                  # testa a comunicação com o CLI
agy-connector devices                # lista os dispositivos pareados
agy-connector set-turbo off          # bloqueia o modo Turbo
agy-connector add-workspace ./repo   # libera a pasta para anexos
agy-connector unpair ID              # revoga um dispositivo
agy-connector down                   # encerra o conector
```

Use apenas pastas que deseja disponibilizar ao agente. A configuração de [push no Android](docs/push-android.md) é opcional e requer um projeto Firebase. O [serviço de notificações](relay/README.md) transporta envelopes cifrados.

## Compilação do Android

Use JDK 17 ou superior, Android SDK 37, NDK, CMake e Rust estável com `rustup`. Os passos completos, a assinatura e a validação do APK estão no [guia do módulo Android](mobile/android/README.md).

```sh
cd mobile/android
rustup target add aarch64-linux-android
./native/prepare-runtime.sh
ABIS=arm64-v8a ./native/build-rust.sh
./gradlew :app:testDebugUnitTest :app:assembleRelease
```

**Atualização sem perda de dados.** Para instalar por cima da versão anterior, o Android exige uma assinatura compatível com a do APK instalado. Sem a chave configurada, o Gradle usa a assinatura de depuração para testes. Mantenha o app instalado se houver divergência de certificado. Desinstalá-lo pode apagar os dados locais.

## Arquitetura

```mermaid
flowchart LR
    UI[Compose] --> VM[WorkspaceViewModel]
    VM --> L[LocalWorkspaceTransport]
    VM --> P[JNI Rust e iroh]
    P --> C[agy-connector]
    L --> S[StreamJsonManager]
    S --> A[Antigravity CLI]
    S --> O[OpenCode e Codex no Alpine]
    S --> H[Histórico JSONL]
    H --> L
```

## Código e documentação

| Diretório | Conteúdo |
| --- | --- |
| [mobile/android](mobile/android/) | Kotlin, Compose, serviços locais, PRoot, terminal e ponte JNI. |
| [mobile/ios](mobile/ios/) | Projeto SwiftUI para iOS e watchOS, gerado com XcodeGen. |
| [server](server/) | Conector Rust, protocolo comum e bibliotecas para Android e iOS. |
| [relay](relay/) | Serviço de notificações para Cloudflare Workers. |
| [docs](docs/) | [Protocolo](docs/protocol.md), [ponte com o CLI](docs/bridge.md), [publicação do conector](docs/releasing-connector.md), [localização](docs/LOCALIZATION.md) e [privacidade](docs/privacy.html). |

<details>
<summary>Compilar os demais componentes a partir da raiz do repositório</summary>

```sh
# Conector local com Rust e Zsh
server/scripts/build_connector.sh
(cd server && cargo test)

# iOS com Xcode 26 e XcodeGen
mobile/ios/scripts/build_xcframework.sh
(cd mobile/ios && cp -n Config/Signing.local.xcconfig.example Config/Signing.local.xcconfig && xcodegen generate)
open mobile/ios/AntigravityRemote.xcodeproj

# Relay com Node.js 20 ou mais recente
(cd relay && npm install && npm test)
```

</details>

## Créditos

O AGY foi inspirado no [Android Workspace](https://github.com/theandroidlord/Android-Workspace) e no [Antigravity AGY Remote](https://github.com/NarYuki/agy-remote). As referências para os gestos e as transições são o [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass/blob/kmp/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/components/LiquidBottomTabs.kt) e o [Jetsnack](https://github.com/android/compose-samples/blob/main/Jetsnack/app/src/main/java/com/example/jetsnack/ui/home/Home.kt), ambos de código aberto.

O código do AGY é distribuído sob a [AGPL-3.0](LICENSE). Os componentes de terceiros mantêm as respectivas licenças.
