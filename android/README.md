<sub>[Documentação](../docs/README.md) › Engenharia</sub>

# MediaFlow para Android

App Android do MediaFlow, em Kotlin com Jetpack Compose e Material 3. O motor usa
o yt-dlp em Python, pelo Chaquopy, e dois executáveis nativos próprios (FFmpeg com
LAME e QuickJS-NG), chamados como subprocessos.

Versão 1.0.1 (`versionCode 22`), Android 8.0 (API 26) como mínimo e SDK alvo 36,
com código para `arm64-v8a` e `x86_64`.

## Estrutura

| Caminho | Conteúdo |
| --- | --- |
| `app/src/main/java/com/mediaflow/android/` | `MediaFlowApp`, `MainActivity`, `ServicoFila` e `ServicoMusica`, os componentes declarados no manifesto. Os nomes completos dessas classes não mudam entre versões |
| `ui/` | Navegação, telas gerais, estilo e apresentação |
| `biblioteca/` | Registros, biblioteca e execução da fila, agrupamentos, backup e recuperação |
| `transferencias/` | Telas de consulta, downloads, playlists e trechos; política de mídia |
| `reproducao/` | Sessão de música (`Musica.kt`) e player (`MusicaTela.kt`) |
| `armazenamento/` | Pasta de downloads, MediaStore e autorizações |
| `motor/` | Ponte com o Python, validação de mídia, rede, origens e links compartilhados |
| `sistema/` | Permissões, aceite dos termos, atualização, diagnóstico e desempenho |
| `app/src/main/python/motor_android.py` | Adaptador do yt-dlp |
| `app/src/test/`, `app/src/androidTest/` | Testes JVM e instrumentados |
| `tests/` | Testes do adaptador Python, executados com o pytest do computador |

## Compilar e testar

O build precisa do motor nativo compilado e de duas variáveis de ambiente:
`MEDIAFLOW_ANDROID_MOTOR`, com a pasta `nativos/` gerada por
`packaging/android/compilar-midias.sh`, e `MEDIAFLOW_BUILD_PYTHON`, com um Python
3.15 para o Chaquopy. O Gradle recusa o build se faltar um executável do motor.

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
./gradlew :app:connectedDebugAndroidTest   # emulador ou aparelho dedicado
python -m pytest -q tests                  # a partir de android/
```

O ambiente completo está em [Compilação](../docs/engenharia/compilacao.md#android-apk), e as
decisões do app, em [Arquitetura](../docs/engenharia/arquitetura.md#android).
