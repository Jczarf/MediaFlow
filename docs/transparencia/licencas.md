<a href="../../README.md#projeto"><picture>
  <source media="(max-width: 600px)" srcset="../assets/marca/faixas/projeto-celular.svg">
  <img src="../assets/marca/faixas/projeto.svg" width="840" alt="Documentação: Projeto. Voltar ao índice">
</picture></a>

# Licenças

A [licença MIT](../../LICENSE) permite usar, modificar, redistribuir e
comercializar o código próprio, preservando a licença e o aviso de copyright.
O texto acompanha o pacote Python, o APK e os instaladores.
Cada componente incluído mantém sua licença.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Componentes por artefato

Ferramentas usadas só para compilar (GCC, Clang do NDK, CMake, Gradle,
Android Gradle Plugin, NSIS como compilador, `rpmbuild`, `dpkg-deb`,
pytest, Node.js nos testes) não vão para os usuários, exceto quando
indicado.

### Android (APK)

O [inventário embarcado](../../android/app/src/main/assets/licencas/TERCEIROS.txt)
lista as versões e os avisos que acompanham o APK. Consulte o
[Gradle do app](../../android/app/build.gradle.kts) para as dependências
Java, Kotlin e Python definidas no build.

| Componente | Forma no APK | Licença |
| --- | --- | --- |
| FFmpeg 9.1 | Executável nativo próprio (`libmf_ffmpeg.so`), chamado como subprocesso | LGPL 2.1 ou posterior |
| LAME 3.100 | Ligado estaticamente ao executável do FFmpeg | LGPL 2 ou posterior |
| QuickJS-NG 0.12.0 | Executável nativo (`libmf_qjs.so`), chamado pelo yt-dlp | MIT |
| Python 3.15.0, Chaquopy 17.2.0 | Runtime embutido | PSF 2.0; MIT |
| OpenSSL 3.5.9, SQLite | Bibliotecas do runtime Python | Apache 2.0; domínio público |
| `cacert.pem` (Chaquopy) | Certificados CA | MPL 2.0 |
| yt-dlp 2026.12.12, yt-dlp-ejs 0.9.0 | Pacotes Python | Unlicense; Unlicense, MIT (astring) e ISC (meriyah) |
| Kotlin, kotlinx.coroutines, AndroidX, Compose, Media3 1.11.2 (ExoPlayer e Session), Coil 3.4.0, OkHttp 4.12.0, Okio 3.15.0, Guava 33.7.2-android (trazida pelo Media3), Accompanist, JSpecify | Bibliotecas | Apache 2.0 |
| Roboto 3.015 (seis pesos) | Fonte da interface | SIL OFL 1.1 |

Conferido no APK da 1.4.1:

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

O [verificador do pacote](../../packaging/android/conferir-pacote.py) compara os
avisos, as fontes, as receitas e os quatro binários do motor a cada versão.

### Computador (Linux e Windows)

Os registros de terceiros de cada receita estão em
[packaging/linux/terceiros.md](../../packaging/linux/terceiros.md) e
[packaging/windows/terceiros.md](../../packaging/windows/terceiros.md).
Inventário conferido nos pacotes extraídos, com os metadados e avisos dos
pacotes Python distribuídos. A receita atual remove pip e ensurepip do runtime Linux.

| Componente | Forma | Licença declarada | Texto no pacote |
| --- | --- | --- | --- |
| Python 3.14.10 | Runtime privado | PSF 2.0 (com OpenSSL Apache 2.0, libffi MIT, SQLite domínio público, entre outros) | `LICENSE.txt` do Python; no Windows, `licencas/Python-LICENSE` |
| FastAPI, Pydantic, pydantic-core, annotated-doc, annotated-types, anyio, charset-normalizer, h11, typing-inspection, urllib3, brotli | Pacotes Python | MIT | Em cada `*.dist-info` |
| OpenTelemetry API | Pacote Python | Apache 2.0 | `*.dist-info` |
| Uvicorn, Starlette, click, idna, websockets | Pacotes Python | BSD-3-Clause | Em cada `*.dist-info` |
| requests | Pacote Python | Apache 2.0 (com `NOTICE`) | `*.dist-info` |
| certifi | Certificados CA | MPL 2.0 | `*.dist-info` |
| typing-extensions | Pacote Python | PSF 2.0 | `*.dist-info` |
| pycryptodomex | Pacote Python | BSD e domínio público | `*.dist-info` |
| yt-dlp, yt-dlp-ejs | Pacotes Python | Unlicense; Unlicense, MIT e ISC | `*.dist-info` |
| Node.js 22.23.5 | Executável | MIT, com licenças de dependências no mesmo arquivo | `Node-LICENSE` |
| Roboto 3.015 (normal, média e condensada) | Fonte da interface | SIL OFL 1.1 | `mediaflow/documentos/Roboto-OFL-1.1.txt` |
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

- **Origem.** Os símbolos de YouTube, Instagram, TikTok, Facebook e X
  são do Simple Icons 16.39.0 (CC0 1.0). Os caminhos SVG ficam no
  [`index.html` do desktop](../../desktop/src/mediaflow/static/index.html)
  e em [`OrigensVisual.kt`](../../android/app/src/main/java/com/mediaflow/android/ui/OrigensVisual.kt).
- **Marcas.** Os titulares preservam seus direitos sobre as marcas.
  O MediaFlow usa as formas originais para indicar compatibilidade.
  Os símbolos do Windows, do Linux e do Android na documentação foram desenhados
  para o projeto e só indicam o sistema de cada pacote.
  A declaração de independência está nos [termos](termos-e-privacidade.md#serviços-externos-e-marcas).
- **Redistribuição.** Consulte as diretrizes de cada marca, como orienta
  o Simple Icons. A CC0 se aplica aos desenhos vetoriais do pacote.

### Mídias das capturas

As capturas do computador e do Android usam estes filmes e músicas. As imagens
foram reduzidas ou recortadas, e alguns títulos foram encurtados no app.

| Obra | Autoria | Licença |
| --- | --- | --- |
| [Spring](https://www.youtube.com/watch?v=WhWc3b3KhnY) | Blender Foundation, Blender Studio | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) |
| [Cosmos Laundromat](https://www.youtube.com/watch?v=Y-rmzh0PI3c) | Blender Foundation | CC BY, declarada no vídeo |
| [Caminandes 3: Llamigos](https://www.youtube.com/watch?v=SkVqJ1SGeL0) | Blender Foundation | CC BY, declarada no vídeo |
| [Big Buck Bunny](https://www.youtube.com/watch?v=aqz-KE-bpKQ) | Blender Foundation | [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/) |
| [Sintel](https://www.youtube.com/watch?v=eRsGyueVLvQ) | Blender Foundation | [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/) |
| [Tears of Steel](https://www.youtube.com/watch?v=R6MlUcmOul8) | Blender Foundation | [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/) |
| [HERO](https://www.youtube.com/watch?v=pKmSdY56VtY) | Blender, filme de Daniel M. Lara | CC BY, declarada no vídeo |
| [Opening](https://www.youtube.com/watch?v=-EvJV-rngi8), do álbum "It's time for adventure! vol. 4" | Komiku. Capa com gravura de Hokusai, em domínio público | [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/) |
| [Show Me](https://www.youtube.com/watch?v=CB4ci1d8BLQ), música e letra | Josh Woodward | CC BY, declarada no vídeo |
| [Legionnaire](https://www.youtube.com/watch?v=7uIYYEM45b4), [Artemis](https://www.youtube.com/watch?v=vqb0XsZ04Og) e a playlist [CC-BY Library: Ambient, Thoughtful & Simple](https://www.youtube.com/playlist?list=PL4EJWCM_RXBGRYCfIqvxalwvNUJhgIqu1) | Scott Buckley | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) |
| [Castle Theme](https://www.youtube.com/watch?v=2J-lwdr4UTU), do álbum "Songs from an Unmade World" | Visager | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) |

Licenças conferidas em 24 de dezembro de 2026. O logotipo do Blender é marca da
Blender Foundation. Os autores não têm relação com o MediaFlow.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## FFmpeg e LAME: obrigações

- **Fontes correspondentes.** Cada versão publicada precisa levar o
  arquivo com os fontes exatos de FFmpeg, LAME (e QuickJS-NG no Android),
  a receita de compilação e as licenças. O script confere os hashes dos
  fontes; o arquivo `MediaFlow-<versão>-android-fontes-motor.tar.gz`
  tem esse papel. Não há patches nos fontes do Android; no Windows,
  `packaging/windows/lame-exportacao.patch` é aplicado ao LAME e precisa
  acompanhar os fontes.
- **Ligação estática do LAME no Android.** O MediaFlow chama o executável do FFmpeg como subprocesso.
  Os fontes correspondentes devem permitir reconstruir esse executável com uma biblioteca LAME
  modificada.
  - Com NDK r29, os arquivos de fontes fixados por SHA-256 reproduziram o FFmpeg byte a byte nas duas
    ABIs.
  - Para verificar a religação, o LAME foi recompilado com outro identificador e ligado de novo em cada
    ABI.
  - As fontes e os avisos acompanham cada release.
  - Referências: texto da [LGPL 2.1](https://www.gnu.org/licenses/old-licenses/lgpl-2.1.html) e
    [aviso legal do FFmpeg](https://ffmpeg.org/legal.html).
- **Oferta dos fontes.** Disponibilizar o arquivo de fontes na mesma
  página do binário é a forma mais simples; manter esse arquivo
  disponível enquanto o binário estiver publicado.
- **Patentes.** O app decodifica AAC e Opus e codifica MP3 (as patentes
  conhecidas do MP3 expiraram). Licenciamento de patentes de codecs,
  especialmente AAC, depende do país e de avaliação jurídica; este
  levantamento não cobre isso.

Este levantamento verifica presença de textos, opções de compilação e
correspondência de fontes. Não é aconselhamento jurídico.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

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

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

**Veja também**

[![Termos e privacidade: uso autorizado e dados locais](../assets/marca/cartoes/termos.svg)](../transparencia/termos-e-privacidade.md)
[![Segurança: proteções e relato privado](../assets/marca/cartoes/seguranca.svg)](../../SECURITY.md)
[![Contribuição: relatos e envio de código](../assets/marca/cartoes/contribuicao.svg)](../../CONTRIBUTING.md)
