# AGY para Android

O app usa Kotlin, Jetpack Compose e uma ponte JNI para o transporte P2P do [conector Rust](../../server/agy-p2p-jni). A compilação padrão deste ramo usa `versionCode = 15`, `applicationId = "moe.n4tsu.agyremote"`, `minSdk = 31`, `targetSdk = 36` e `compileSdk = 37`. O APK é destinado a dispositivos `arm64-v8a`.

## AGY Watch 1.4.0 para Android 8.1

Esta edição destina-se a relógios com Android completo a partir da API 27, processador ARM e permissão para instalar APKs. A versão do Android anunciada para o celular que sincroniza com o relógio não identifica o sistema do próprio relógio. Um firmware fechado sem instalador Android não executa o APK.

O mesmo APK contém duas versões do transporte P2P. O Android seleciona a arquitetura ao instalar. Em `armeabi-v7a`, use **Parear PC** com `agy-connector pair`. Em `arm64-v8a`, a opção **Usar no relógio** também oferece o ambiente Linux. Ele precisa de armazenamento para o Alpine e os motores, RAM disponível e um kernel que permita o PRoot. A arquitetura do processo Android é o que importa, mesmo em um processador de 64 bits.

A tela inicial oferece uma demonstração sem conta. A barra inferior abre o menu, a escrita e o ditado. Durante a geração, o terceiro botão interrompe a resposta. Deslize para cima para ver todas as opções. A edição compacta usa texto selecionável e o ditado do sistema. A interface completa, as fórmulas em WebView e o Live Voice flutuante continuam na edição para celular. Câmera, galeria e ditado dependem dos aplicativos do fabricante.

### Compilar e validar o relógio

```sh
rustup target add aarch64-linux-android armv7-linux-androideabi
AGY_WATCH=true bash native/prepare-runtime.sh
AGY_WATCH=true bash native/build-rust.sh
./gradlew -PAGY_WATCH=true :app:testDebugUnitTest :app:assembleRelease
python3 tools/test_release.py
python3 tools/verify_release.py --watch app/build/outputs/apk/release/app-release.apk
```

As bibliotecas do relógio ficam em `watch/src/main/jniLibs/`. O APK de saída usa o mesmo caminho, identificador e certificado da compilação normal quando recebe a mesma configuração de assinatura. Guarde cada APK separadamente. No celular, instale apenas a edição de celular.

A suíte `WatchTest` executa o `MainActivity` no Robolectric com API 27, em 180 × 212 dp e 160 × 160 dp com tela redonda. Ela cobre navegação, histórico, modelo, envio e parada em modo de demonstração, formulário de pareamento, preparo do Linux, vibração e leitura de JPEG. Para gerar capturas, defina `AGY_SCREENSHOT_DIR` no ambiente de testes. Verifique no aparelho o pareamento com o PC, o retorno após apagar a tela, o teclado, a câmera e o consumo de bateria. Em ARM64, verifique também a instalação do Alpine e a resposta de um motor local.

## Preparar o ambiente do celular

Execute os comandos a partir de `mobile/android/`. Use um JDK 17 ou superior, o SDK Android 37, o NDK 28, CMake 3.22.1, Rust estável via `rustup`, Bash, `curl` e `tar`. Defina `ANDROID_HOME` e, se houver várias versões do NDK, `ANDROID_NDK_HOME`. A compilação de referência usou o JDK 21 e o NDK 28.2.13676358.

```sh
rustup target add aarch64-linux-android
./native/prepare-runtime.sh
ABIS=arm64-v8a ./native/build-rust.sh
./gradlew :app:testDebugUnitTest :app:assembleRelease
```

1. `prepare-runtime.sh` confere o SHA-256 do pacote de PRoot do repositório e do [código C do Termux v0.118.0](https://github.com/termux/termux-app/blob/6e2689f55295fa444be8ac8592c527c2c5ef3253/terminal-emulator/src/main/jni/termux.c). Recompila a mesma interface JNI com alinhamento de 16 KiB. Para usar uma cópia local desse fonte, defina `TERMUX_C_SOURCE`. A verificação de integridade é mantida.
2. `build-rust.sh` usa o Clang do NDK para compilar `agy-p2p-jni`. Sem a biblioteca, o transporte remoto fica indisponível. Os arquivos gerados ficam em `app/src/main/jniLibs/arm64-v8a/`, fora do Git.
3. O Gradle compila a ponte PTY e o executável auxiliar do PRoot, executa os testes e gera `app/build/outputs/apk/release/app-release.apk`. Os relatórios ficam em `app/build/reports/tests/testDebugUnitTest/`.

Instale os motores locais pelo assistente do Android. Um clone comum não inclui o binário do Antigravity, os dados do Alpine, credenciais ou configurações de conta. Para receber avisos de um computador pareado com o app fechado, siga a [configuração do Firebase](../../docs/push-android.md). Sem `app/google-services.json` o APK exibe notificações locais do Android para turnos que acompanha em execução. O app respeita as preferências por evento e omite alertas do chat em primeiro plano.

Para conferir o pacote gerado, execute os testes auxiliares e o verificador com Python 3. Ele valida os rótulos, a versão, a assinatura, as bibliotecas do terminal, do PRoot e do transporte P2P, além do alinhamento dos segmentos ELF em páginas de 16 KiB.

```sh
python3 tools/test_release.py
python3 tools/verify_release.py app/build/outputs/apk/release/app-release.apk
```

Use `--unsigned` no verificador somente para um APK preparado para assinatura externa.

## Assinatura e instalação

Para uma atualização direta, use o certificado do APK anterior. O Gradle aceita as propriedades abaixo em `~/.gradle/gradle.properties` ou como variáveis de ambiente.

| Propriedade | Valor esperado |
| --- | --- |
| `AGY_UPLOAD_STORE_FILE` | Caminho absoluto do keystore privado |
| `AGY_UPLOAD_STORE_PASSWORD` | Senha do keystore |
| `AGY_UPLOAD_KEY_ALIAS` | Alias da chave de assinatura |
| `AGY_UPLOAD_KEY_PASSWORD` | Senha da chave |

Sem o keystore, o projeto usa a chave de depuração local até no build `release`. Esse APK serve para testes. Para assinar em outra máquina, gere um arquivo sem assinatura e leve somente o APK para o ambiente que guarda a chave.

```sh
./gradlew :app:assembleRelease -PAGY_UNSIGNED_RELEASE=true
cd app/build/outputs/apk/release
apksigner sign --ks "$AGY_UPLOAD_STORE_FILE" --ks-key-alias "$AGY_UPLOAD_KEY_ALIAS" \
  --out AGY-assinado.apk app-release-unsigned.apk
apksigner verify --verbose --print-certs AGY-assinado.apk
apksigner verify --print-certs /caminho/para/apk-anterior.apk
```

Compare os certificados antes de usar `adb install -r AGY-assinado.apk`. Em instalações com Play App Signing, use o canal de distribuição que assina a instalação existente. **Não desinstale o aplicativo para contornar uma divergência de certificado.** Isso pode apagar conversas, projetos e sessões locais.

## Onde cada mudança acontece

- `WorkspaceViewModel` mantém as listas por dispositivo e atualiza o menu lateral ao receber `chats.changed`. `LocalWorkspaceTransport` oferece o mesmo [contrato de transporte](../../docs/protocol.md) usado pelo cliente remoto.
- `StreamJsonManager` fixa a sessão principal, reúne a resposta e o uso das etapas e grava o turno antes de indicar que o motor está ocioso. `OpenCodeStreamAdapter` usa `--session` e acrescenta `#variant` ao ID do modelo quando há uma escolha explícita. A preferência é `AppSettings.openCodeEffort`.
- `ConversationManager` usa `$HOME/.gemini/antigravity-cli/brain/<id>/.system_generated/logs/transcript_full.jsonl`. `ExternalTranscript.kt` grava `USER_INPUT` e `PLANNER_RESPONSE` com origem, motor, pasta, modelo, duração, tokens e ferramentas. O arquivo temporário é sincronizado e renomeado no mesmo diretório.
- `OpenCodeHistoryImport` faz uma leitura inicial do banco `/root/.local/share/opencode/opencode.db` no Alpine. A leitura usa as tabelas `session_v2`, `session_message` e `session_part`. O banco continua sob controle do OpenCode. Uma versão de esquema desconhecida ou um banco bloqueado não impede a leitura dos JSONL. O app tenta novamente na próxima inicialização se a leitura falhar.
- `PluginCliCache` verifica ELF64, arquitetura AArch64, segmentos, ausência de `PT_INTERP` e SHA-256. Uma versão posterior de um launcher oficial precisa passar pela validação antes de substituir o build de referência. `PluginCredentials` separa os registros OAuth por plugin.
- `SheetKit.kt` e `GlassSurfaceKit.kt` reservam espaço para os títulos e as ações. `Sheets.kt` adapta a grade do menu `+` à largura e à escala da fonte. `ZeroState.kt` e `HomePrompts.kt` mantêm a saudação na região acima do teclado.

- `CodexUsage` usa `codex app-server` pelo PRoot e consulta `account/rateLimits/read` com a sessão do próprio Codex. O AGY converte `usedPercent` em saldo, preserva a data de renovação e ignora respostas de motores que já não estão selecionados. A consulta dispensa um turno de inferência.
- `MathProse` identifica fórmulas e encaminha o TeX ao MathJax local em `assets/mathjax`. Uma WebView compartilhada, sem acesso à rede, renderiza as fórmulas. O texto continua legível enquanto o resultado não chega.
- `LocalToolPages` mantém a sequência de telas da sessão em Ajustes e Conectores. Uma ação explícita para conversar com o agente encerra o painel.
- `LocalPrompt` mantém cópias temporárias no diretório privado visível ao PRoot e as remove no fim do turno. OpenCode recebe `--file` e Codex recebe `--image`, inclusive na retomada da sessão. No Antigravity, `PhotoPrompt` inclui a referência apenas no texto enviado à CLI.
- `GmailOAuthClient` lê o JSON de um cliente OAuth para computador e limita o pedido de acesso à opção selecionada. As credenciais não são gravadas nas preferências do AGY. A CLI é responsável pela sessão OAuth.

## Capturas de tela

Os testes de interface usam o renderizador nativo do Robolectric e `PixelCopy` nas janelas do Android, com recursos em `pt-BR` e dados locais de exemplo. Gere as treze imagens em uma pasta de revisão antes de atualizar [docs/screenshots](../../docs/screenshots).

```sh
AGY_SCREENSHOT_DIR="$PWD/build/screenshots" \
  ./gradlew :app:testDebugUnitTest --tests '*GlassScreensTest' --rerun
```

A suíte usa cenários locais por padrão. Para verificar os executáveis oficiais, `AGY_TEST_CLI_DIR` pode apontar para um diretório de teste com `gh`, `gdrive`, `gdocs`, `gsheets`, `gslides`, `gcalendar` e `gmail`. `AGY_TEST_OC_DATABASE` aceita uma cópia de teste do banco OpenCode 2.5.1 com uma sessão em `/root/workspace`, dois turnos e 22 tokens. Use apenas dados fictícios. Os testes dispensam contas reais.

Para regenerar os 20 catálogos de texto depois de alterar as traduções do iOS, execute o comando abaixo. O conversor mantém a marca AGY no Android.

```sh
python3 tools/convert_xcstrings.py ../ios/Sources/Resources app/src/main/res
```

Os XMLs específicos do Android ficam em `app/src/main/res/values*/`. Não inclua APKs, keystores, tokens, bancos locais nem credenciais do Firebase no repositório.
