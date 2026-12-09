<sub>[Documentação](../README.md) › Projeto</sub>

# Licenças

A licença do MediaFlow e a de cada componente incluído.

> [!NOTE]
> **Em resumo:** o código do MediaFlow é [MIT](../../LICENSE). Cada componente
> incluído mantém a sua licença, e os fontes de FFmpeg e LAME acompanham cada
> versão publicada.

O código próprio do MediaFlow é distribuído sob a [licença MIT](../../LICENSE),
com aviso de copyright de Júlio Cézar. A MIT permite usar, modificar,
redistribuir e comercializar o código com a preservação do aviso e da
licença. Os
[termos da distribuição oficial](termos-e-privacidade.md) preservam essas
permissões.

As licenças das dependências se aplicam a seus respectivos componentes.
O texto da MIT acompanha o pacote Python, os APKs e os instaladores
gerados pelas receitas atuais. Consulte o [texto oficial da MIT](https://opensource.org/license/mit).

## Componentes por artefato

Ferramentas usadas só para compilar (GCC, Clang do NDK, CMake, Gradle,
Android Gradle Plugin, NSIS como compilador, `rpmbuild`, `dpkg-deb`,
pytest, Node.js nos testes) não vão para os usuários, exceto quando
indicado.

### Android (APK)

O índice completo, com versões, está em
`android/app/src/main/assets/licencas/TERCEIROS.txt` e vai dentro do APK,
junto com os textos das licenças. Resumo:

| Componente | Forma no APK | Licença |
| --- | --- | --- |
| FFmpeg 9.1 | Executável nativo próprio (`libmf_ffmpeg.so`), chamado como subprocesso | LGPL 2.1 ou posterior |
| LAME 3.100 | Ligado estaticamente ao executável do FFmpeg | LGPL 2 ou posterior |
| QuickJS-NG 0.12.0 | Executável nativo (`libmf_qjs.so`), chamado pelo yt-dlp | MIT |
| Python 3.15.0, Chaquopy 17.2.0 | Runtime embutido | PSF 2.0; MIT |
| OpenSSL 3.5.9, SQLite | Bibliotecas do runtime Python | Apache 2.0; domínio público |
| `cacert.pem` (Chaquopy) | Certificados CA | MPL 2.0 |
| yt-dlp 2026.11.23, yt-dlp-ejs 0.8.0 | Pacotes Python | Unlicense; Unlicense, MIT (astring) e ISC (meriyah) |
| Kotlin, kotlinx.coroutines, AndroidX, Compose, Media3 1.11.1 (ExoPlayer e Session), Coil 3.3.0, OkHttp 4.12.0, Okio 3.15.0, Guava 33.7.2-android (trazida pelo Media3), Accompanist, JSpecify | Bibliotecas | Apache 2.0 |

Verificado no APK:

- O FFmpeg foi configurado com `--disable-everything` e só os
  componentes necessários. Os binários das duas ABIs declaram
  "LGPL version 2.1 or later" e não contêm `--enable-gpl`,
  `--enable-nonfree` nem `--enable-version3`.
- O APK inclui os textos de FFmpeg, LAME, QuickJS-NG, Python, Chaquopy,
  yt-dlp, yt-dlp-ejs, Apache 2.0 e MPL 2.0. Os avisos de meriyah e astring
  vêm embutidos no JavaScript do yt-dlp-ejs.
- Em **Configurações → Sobre o MediaFlow → Licenças**, a interface mostra
  a MIT do MediaFlow e o índice dos componentes Android. O APK
  preserva os textos de AndroidX em
  `META-INF/androidx`, o aviso de domínios públicos do OkHttp em
  `okhttp3/internal/publicsuffix/NOTICE` e as licenças e metadados de
  yt-dlp e yt-dlp-ejs no pacote Python incorporado.

### Computador (Linux e Windows)

Os registros de terceiros de cada receita estão em
[packaging/linux/terceiros.md](../../packaging/linux/terceiros.md) e
[packaging/windows/terceiros.md](../../packaging/windows/terceiros.md).
Inventário conferido nos pacotes extraídos, com os metadados e avisos dos
pacotes Python distribuídos:

| Componente | Forma | Licença declarada | Texto no pacote |
| --- | --- | --- | --- |
| Python 3.14.10 | Runtime privado | PSF 2.0 (com OpenSSL Apache 2.0, libffi MIT, SQLite domínio público, entre outros) | `LICENSE.txt` do Python; no Windows, `licencas/Python-LICENSE` |
| FastAPI, Pydantic, pydantic-core, annotated-doc, annotated-types, anyio, charset-normalizer, h11, typing-inspection, urllib3, brotli | Pacotes Python | MIT | Em cada `*.dist-info` |
| OpenTelemetry API | Pacote Python | Apache 2.0 | `*.dist-info` |
| pip (Linux) | Pacote Python incluído no runtime | MIT, com licenças dos componentes incorporados | `*.dist-info` |
| Uvicorn, Starlette, click, idna, websockets | Pacotes Python | BSD-3-Clause | Em cada `*.dist-info` |
| requests | Pacote Python | Apache 2.0 (com `NOTICE`) | `*.dist-info` |
| certifi | Certificados CA | MPL 2.0 | `*.dist-info` |
| typing-extensions | Pacote Python | PSF 2.0 | `*.dist-info` |
| pycryptodomex | Pacote Python | BSD e domínio público | `*.dist-info` |
| yt-dlp, yt-dlp-ejs | Pacotes Python | Unlicense; Unlicense, MIT e ISC | `*.dist-info` |
| Node.js 22.23.5 | Executável | MIT, com licenças de dependências no mesmo arquivo | `Node-LICENSE` |
| FFmpeg 9.1, FFprobe | Bibliotecas compartilhadas | LGPL 2.1 ou posterior | `FFmpeg-LGPL-2.1` |
| LAME 3.100 | Biblioteca compartilhada | LGPL 2 ou posterior | `LAME-LGPL` |
| Runtime do AppImage | Executável de partida | MIT | `AppImage-runtime-LICENSE` |
| pywin32, colorama (Windows) | Pacotes Python | PSF; BSD-3-Clause | `*.dist-info` |
| Stub do NSIS (Windows) | Instalador | zlib | — |
| LLVM-MinGW (Windows) | Runtime C do compilador | Apache 2.0 com exceção LLVM | `licencas/LLVM-LICENSE` |

Os binários do FFmpeg nas três plataformas não têm `--enable-gpl`,
`--enable-nonfree` nem `--enable-version3`.

**Sem GPL.** O extra `[default]` do yt-dlp levaria o mutagen (GPL-2.0 ou
posterior), que só serve para embutir capas. As dependências do extra são
listadas uma a uma, sem ele, e nenhum componente redistribuído é GPL.

O python-build-standalone embute bibliotecas próprias (OpenSSL, libffi,
SQLite, ncurses, libedit, Tcl/Tk, entre outras), listadas na documentação
do projeto. O pacote não traz a biblioteca GNU Readline; a lista
completa de componentes do runtime e seus avisos não foi conferida item a
item contra o binário.

### Símbolos das origens

Os símbolos de YouTube, Instagram, TikTok, Facebook e X vêm do Simple
Icons 16.39.0, distribuído sob CC0 1.0 (os caminhos SVG estão em
`desktop/src/mediaflow/static/index.html` e `OrigensVisual.kt`). A licença CC0 cobre
o desenho vetorial do pacote; as marcas continuam pertencendo aos
titulares, e o próprio Simple Icons pede que cada projeto observe as
diretrizes de cada marca. O MediaFlow usa os símbolos só para indicar com
que plataforma um link é compatível, sem alterar as formas e com aviso de
que não é afiliado. Conferir as diretrizes de marca de cada plataforma
cabe a quem redistribuir o projeto.

## FFmpeg e LAME: obrigações

- **Fontes correspondentes.** Cada versão publicada precisa levar o
  arquivo com os fontes exatos de FFmpeg, LAME (e QuickJS-NG no Android),
  a receita de compilação e as licenças. O script confere os hashes dos
  fontes; o arquivo `MediaFlow-<versão>-android-fontes-motor.tar.gz`
  tem esse papel. Não há patches nos fontes do Android; no Windows,
  `packaging/windows/lame-exportacao.patch` é aplicado ao LAME e precisa
  acompanhar os fontes.
- **Ligação estática do LAME no Android.** O MediaFlow chama o executável
  do FFmpeg como subprocesso. Os fontes correspondentes devem permitir
  reconstruir esse executável com uma biblioteca LAME modificada. Com
  NDK r29, os arquivos de fontes fixados por SHA-256 reproduziram o
  FFmpeg byte a byte nas duas ABIs. Para verificar a religação, o LAME foi
  recompilado com outro identificador e ligado de novo em cada ABI. As
  fontes e os avisos acompanham cada release. Referências: texto da
  [LGPL 2.1](https://www.gnu.org/licenses/old-licenses/lgpl-2.1.html) e
  [aviso legal do FFmpeg](https://ffmpeg.org/legal.html).
- **Oferta dos fontes.** Disponibilizar o arquivo de fontes na mesma
  página do binário é a forma mais simples; manter esse arquivo
  disponível enquanto o binário estiver publicado.
- **Caminho de build embutido.** O FFmpeg grava a linha do `configure` no
  executável; as receitas usam caminhos relativos, conferidos a cada build.
- **Patentes.** O app decodifica AAC e Opus e codifica MP3 (as patentes
  conhecidas do MP3 expiraram). Licenciamento de patentes de codecs,
  especialmente AAC, depende do país e de avaliação jurídica; este
  levantamento não cobre isso.

Este levantamento verifica presença de textos, opções de compilação e
correspondência de fontes. Não é aconselhamento jurídico.

## Uso das plataformas e marcas

O MediaFlow é independente das plataformas de origem. Os termos de cada uma
contêm condições para acesso, cópia e uso automatizado, que variam por
região; cada pessoa responde pelo uso que faz.

| Plataforma | Termos de uso |
| --- | --- |
| YouTube | [Termos de Serviço](https://www.youtube.com/t/terms) |
| TikTok | [Termos de Serviço](https://www.tiktok.com/legal/page/row/terms-of-service/pt-BR) |
| X | [Termos de Serviço](https://x.com/pt/tos) |
| Instagram | [Termos de Uso](https://help.instagram.com/581066165581870) |
| Facebook | [Termos de Serviço](https://www.facebook.com/legal/terms) |

Legislação brasileira consultada na redação dos [termos](termos-e-privacidade.md):

| Tema | Lei |
| --- | --- |
| Direitos autorais | [Lei 9.610/1998](https://www.planalto.gov.br/ccivil_03/leis/l9610.htm) |
| Código Civil | [Lei 10.406/2002](https://www.planalto.gov.br/ccivil_03/leis/2002/l10406compilada.htm) |
| Código de Defesa do Consumidor | [Lei 8.078/1990](https://www.planalto.gov.br/ccivil_03/leis/l8078compilado.htm) |
| LGPD | [Lei 13.709/2018](https://www.planalto.gov.br/ccivil_03/_ato2015-2018/2018/lei/l13709.htm) |
