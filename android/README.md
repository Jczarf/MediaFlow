<a href="../README.md#engenharia"><picture>
  <source media="(max-width: 600px)" srcset="../docs/assets/marca/faixas/engenharia-celular.svg">
  <img src="../docs/assets/marca/faixas/engenharia.svg" width="840" alt="Documentação: Engenharia. Voltar ao índice">
</picture></a>

# MediaFlow para Android

Aplicativo em Kotlin com Jetpack Compose e Material 3. O motor combina
Chaquopy, yt-dlp, FFmpeg com LAME e QuickJS-NG.
Veja o [fluxo da fila e da reprodução](../docs/engenharia/arquitetura.md#android).

O [Gradle do aplicativo](app/build.gradle.kts) define a versão do código
**1.4.1 (27)**, Android 8.0 como mínimo (API 26), SDK alvo 36 e
as ABIs `arm64-v8a` e `x86_64`.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../docs/assets/marca/faixas/divisor-celular.svg"><img src="../docs/assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Estrutura

| Caminho | Conteúdo |
| --- | --- |
| `app/src/main/java/com/mediaflow/android/` | Componentes declarados no manifesto: `MediaFlowApp`, `MainActivity`, `VideoActivity`, `ReceberLink` (Compartilhar e voz), `ServicoFila`, `ServicoMusica`, `BlocoColar` e `WidgetMusica`. Não renomeie essas classes: atalhos e widgets já instalados dependem dos nomes |
| `ui/` | Navegação, telas gerais, estilo e apresentação |
| `biblioteca/` | Registros, biblioteca e execução da fila, coleções, capas, favoritas, artistas, importação e exportação |
| `transferencias/` | Telas de consulta, downloads, playlists e trechos; regras da fila e política de mídia |
| `reproducao/` | Players de música e vídeo, fila guardada, letras, volume igual e listas do Android Auto |
| `armazenamento/` | Pasta de downloads, MediaStore e autorizações |
| `motor/` | Ponte com o Python, validação de mídia, rede, origens e links compartilhados |
| `sistema/` | Permissões, aceite dos termos, atualização, novidades, diagnóstico e desempenho |
| `app/src/main/python/motor_android.py` | Adaptador do yt-dlp |
| `app/src/test/`, `app/src/androidTest/` | Testes JVM e instrumentados |
| `tests/` | Testes do adaptador Python, executados com o pytest do computador |

<p align="center"><picture><source media="(max-width: 600px)" srcset="../docs/assets/marca/faixas/divisor-celular.svg"><img src="../docs/assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Compilar e testar

Compile primeiro o [motor nativo](../packaging/android/compilar-midias.sh).
O Gradle procura o resultado em `android/build/motor/nativos/`. Defina
`MEDIAFLOW_ANDROID_MOTOR` para apontar para outra pasta `nativos/`. O build
confere os dois executáveis por ABI e as três licenças no diretório irmão
`licencas/`.

O Chaquopy usa Python 3.15. Defina `MEDIAFLOW_BUILD_PYTHON` para indicar
explicitamente o executável de build.

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
./gradlew :app:connectedDebugAndroidTest   # emulador ou aparelho dedicado
python -m pytest -q tests                  # a partir de android/
```

Para preparar o SDK e compilar o motor, use [Ambiente e build do APK](../docs/engenharia/distribuicao.md#android-apk).
Veja o [roteiro de testes](../docs/engenharia/desenvolvimento.md#testes-do-android)
para executar os instrumentados em ambiente descartável.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../docs/assets/marca/faixas/divisor-celular.svg"><img src="../docs/assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

**Veja também**

[![Arquitetura: componentes e contratos](../docs/assets/marca/cartoes/arquitetura.svg)](../docs/engenharia/arquitetura.md)
[![Desenvolvimento: desktop com Python e FastAPI](../docs/assets/marca/cartoes/desenvolvimento.svg)](../docs/engenharia/desenvolvimento.md)
[![Testes e homologação: resultados por versão](../docs/assets/marca/cartoes/testes.svg)](../docs/engenharia/testes.md)
