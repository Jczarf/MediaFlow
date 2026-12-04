# MediaFlow para Android

App Android do MediaFlow, em Kotlin com Jetpack Compose e Material 3. O
motor usa o yt-dlp em Python (via Chaquopy) e dois executáveis nativos
próprios, FFmpeg com LAME e QuickJS-NG, chamados como subprocessos.

Versão 0.8.1 (`versionCode 20`), com Android 8.0 como mínimo e SDK alvo 36.
O APK publicado inclui código para arm64-v8a e x86_64. A branch `main` pode
conter mudanças posteriores à versão distribuída; consulte o [changelog](../CHANGELOG.md).

## Guias

- Instalação: [docs/usuario/instalar-android.md](../docs/usuario/instalar-android.md)
- Uso: [docs/usuario/uso.md](../docs/usuario/uso.md)
- Compilação do APK e do motor nativo: [docs/engenharia/compilacao.md](../docs/engenharia/compilacao.md#android-apk)
- Testes: [docs/engenharia/desenvolvimento.md](../docs/engenharia/desenvolvimento.md#testes-do-android)
- Arquitetura: [docs/engenharia/arquitetura.md](../docs/engenharia/arquitetura.md#android)
- Assinatura e publicação: [docs/engenharia/distribuicao.md](../docs/engenharia/distribuicao.md#assinatura-do-android)
- Termos e privacidade: [docs/transparencia/termos-e-privacidade.md](../docs/transparencia/termos-e-privacidade.md)
