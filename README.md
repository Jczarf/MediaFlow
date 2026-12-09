<img src="docs/assets/marca/logo.svg" width="64" alt="">

# MediaFlow

Baixe, recorte e organize vídeos e áudios no seu computador ou celular.
Gratuito, de código aberto, sem anúncios, contas ou telemetria.

## Baixar

Versão 1.0.1 em preparação para lançamento. Os links abaixo ficarão disponíveis
quando as releases forem publicadas, com seus checksums SHA-256.

[![Baixar para Windows (instalador EXE, 64 bits)](docs/assets/marca/botoes/windows.svg)](https://github.com/Jczarf/MediaFlow/releases/download/computador-v1.0.1/MediaFlow-1.0.1-windows-x86_64-Setup.exe)
[![Baixar para Fedora (pacote RPM, x86_64)](docs/assets/marca/botoes/fedora.svg)](https://github.com/Jczarf/MediaFlow/releases/download/computador-v1.0.1/mediaflow-1.0.1-1.x86_64.rpm)
[![Baixar para Ubuntu e Debian (pacote DEB, x86_64)](docs/assets/marca/botoes/ubuntu-debian.svg)](https://github.com/Jczarf/MediaFlow/releases/download/computador-v1.0.1/mediaflow_1.0.1-1_amd64.deb)
[![Baixar para Linux (AppImage, x86_64)](docs/assets/marca/botoes/appimage.svg)](https://github.com/Jczarf/MediaFlow/releases/download/computador-v1.0.1/MediaFlow-1.0.1-linux-x86_64.AppImage)
[![Baixar para Android (APK, Android 8 ou superior)](docs/assets/marca/botoes/android.svg)](https://github.com/Jczarf/MediaFlow/releases/download/android-v1.0.1/MediaFlow-1.0.1-android.apk)

[![Guias de instalação](docs/assets/marca/botoes/instalacao.svg)](docs/README.md#instalação)
[![Computador 1.0.1](docs/assets/marca/botoes/notas-computador.svg)](https://github.com/Jczarf/MediaFlow/releases/tag/computador-v1.0.1)
[![Android 1.0.1](docs/assets/marca/botoes/notas-android.svg)](https://github.com/Jczarf/MediaFlow/releases/tag/android-v1.0.1)

> [!NOTE]
> O instalador do Windows não tem assinatura digital e o APK não vem de uma loja, por
> isso o sistema pode mostrar um aviso. Baixe somente desta página, compare o SHA-256
> com o publicado e não desative o antivírus. Os pacotes já trazem o motor de mídia.

## Conheça o MediaFlow

### No computador

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/capturas/desktop/principal-escuro.webp">
  <img src="docs/assets/capturas/desktop/principal-claro.webp" width="820" alt="MediaFlow no computador: campo de consulta, biblioteca em grade e fila de downloads">
</picture>

<sub>Consulta, biblioteca e fila de downloads, com mídias de demonstração. A imagem segue o tema claro ou escuro do GitHub.</sub>

### No Android

<img src="docs/assets/capturas/android/consulta-player.webp" width="400" alt="MediaFlow no Android: tela de consulta e reprodutor de áudio">

<sub>Tela de consulta e reprodutor de áudio.</sub>

## Recursos

- Vídeo em MP4 (H.264/AAC) e áudio em MP3 de 320 kbps, conforme a mídia disponível.
- Recorte de um trecho, seleção de itens de playlists e nova tentativa de tarefas.
- Fila sequencial com progresso e cancelamento; biblioteca local com busca e filtros.
- No computador, agrupamentos de playlists, coleções e reprodução contínua de áudio.
- No Android, miniplayer, fila de reprodução e controles de áudio do sistema.

## Plataformas e origens

| Sistema | Requisitos |
| --- | --- |
| Windows | Windows 10 (1809 ou mais recente) ou 11, 64 bits |
| Linux | x86_64 com glibc 2.35 ou mais recente (Fedora 36+, Ubuntu 22.04+, Debian 12+) |
| Android | Android 8 ou mais recente, ARM64 ou x86_64 |

Aceita links do YouTube (vídeos, Shorts e playlists), Instagram, TikTok, Facebook e X;
no Android, também arquivos por HTTPS. A disponibilidade depende de cada origem, e o
aplicativo não contorna login nem DRM. Veja os [ambientes testados](docs/usuario/compatibilidade.md).

## Como usar

1. Abra o MediaFlow e leia os termos na primeira vez.
2. Cole o link e selecione **Consultar**.
3. Escolha o formato e, se quiser, um trecho; selecione **Adicionar à fila**.
4. Acompanhe o download e encontre o arquivo na **Biblioteca**.

## Documentação

[![Guia de uso](docs/assets/marca/botoes/uso.svg)](docs/usuario/uso.md)
[![Documentação técnica](docs/assets/marca/botoes/engenharia.svg)](docs/README.md#engenharia)

## Privacidade e uso responsável

O histórico, os arquivos e o aceite dos termos ficam no seu dispositivo. O aplicativo só
se conecta às origens que você consulta e, se habilitado, ao GitHub para verificar versões
novas. Detalhes nos [termos e na política de privacidade](docs/transparencia/termos-e-privacidade.md).

> [!IMPORTANT]
> Baixe apenas o que você tem direito de baixar: conteúdo seu, livre ou autorizado pelo
> titular, pela lei e pelas condições da plataforma. O MediaFlow é independente das
> plataformas citadas, e as marcas pertencem aos seus titulares.

## Contribuir

Relatos e correções são bem-vindos; veja o [guia de contribuição](CONTRIBUTING.md).
Vulnerabilidades devem ser relatadas em particular, conforme a [política de segurança](SECURITY.md).

Código sob a [licença MIT](LICENSE). O MediaFlow usa yt-dlp, FFmpeg, LAME e outros
componentes, cada um com sua [licença](docs/transparencia/licencas.md).
