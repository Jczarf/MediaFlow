<div align="center">

<img src="docs/assets/marca/logo.svg" width="88" alt="Logo do MediaFlow">

# MediaFlow

**Gerenciador local de vídeos e áudios para Windows, Linux e Android.**

Gratuito, de código aberto, sem anúncios, contas ou telemetria.

[![CI — Linux](https://github.com/Jczarf/MediaFlow/actions/workflows/testes.yml/badge.svg?branch=main)](https://github.com/Jczarf/MediaFlow/actions/workflows/testes.yml) [![Computador 0.8.2](https://img.shields.io/badge/computador-0.8.2-b4232c)](https://github.com/Jczarf/MediaFlow/releases/tag/computador-v0.8.2) [![Android 0.8.1](https://img.shields.io/badge/Android-0.8.1-b4232c)](https://github.com/Jczarf/MediaFlow/releases/tag/android-v0.8.1) [![Licença MIT](https://img.shields.io/badge/licen%C3%A7a-MIT-5c5c57)](LICENSE)

[**Baixar**](#baixar) · [Recursos](#recursos) · [Como usar](#como-usar) · [Documentação](#documentação)

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/capturas/desktop/principal-escuro.webp">
  <img src="docs/assets/capturas/desktop/principal-claro.webp" width="880" alt="MediaFlow no computador: biblioteca em grade e fila de downloads">
</picture>

<sub>Interface do computador com dados de demonstração, nos temas claro e escuro.</sub>

</div>

## Baixar

As releases indicadas acima incluem os arquivos SHA-256. A branch `main` pode conter [mudanças ainda não distribuídas](CHANGELOG.md#em-desenvolvimento--alterações-ainda-não-publicadas).

| Sistema e requisitos | Arquivo | Instalação |
| --- | --- | --- |
| **Windows**<br><sub>Windows 10 (1809) ou 11, 64 bits</sub> | [Instalador (.exe)](https://github.com/Jczarf/MediaFlow/releases/download/computador-v0.8.2/MediaFlow-0.8.2-windows-x86_64-Setup.exe) | [Guia Windows](docs/usuario/instalar-windows.md) |
| **Fedora**<br><sub>Fedora 36+, x86_64</sub> | [RPM](https://github.com/Jczarf/MediaFlow/releases/download/computador-v0.8.2/mediaflow-0.8.2-1.x86_64.rpm) | [Guia Linux](docs/usuario/instalar-linux.md) |
| **Ubuntu, Debian**<br><sub>Ubuntu 22.04+, Debian 12+, x86_64</sub> | [DEB](https://github.com/Jczarf/MediaFlow/releases/download/computador-v0.8.2/mediaflow_0.8.2-1_amd64.deb) | [Guia Linux](docs/usuario/instalar-linux.md) |
| **Outros Linux**<br><sub>x86_64, glibc 2.35 ou mais recente</sub> | [AppImage](https://github.com/Jczarf/MediaFlow/releases/download/computador-v0.8.2/MediaFlow-0.8.2-linux-x86_64.AppImage) | [Guia Linux](docs/usuario/instalar-linux.md) |
| **Android**<br><sub>Android 8+, ARM64 ou x86_64</sub> | [APK](https://github.com/Jczarf/MediaFlow/releases/download/android-v0.8.1/MediaFlow-0.8.1-android.apk) | [Guia Android](docs/usuario/instalar-android.md) |

Os pacotes incluem o motor de mídia; não é preciso instalar Python, FFmpeg
ou Node.js. Windows 10 e aparelhos Android físicos ainda não foram homologados.
Veja os [requisitos e ambientes testados](docs/usuario/compatibilidade.md).

> [!NOTE]
> O instalador do Windows não tem assinatura digital, e o APK não vem de uma
> loja: o sistema pode mostrar um aviso. O [guia de instalação](docs/usuario/instalacao.md)
> mostra cada tela. Baixe só desta página e confira a integridade do arquivo antes de executá-lo.

## Recursos

- Vídeo em MP4 (H.264/AAC) e áudio em MP3 (320 kbps), conforme a mídia disponível.
- Recorte de vídeos e áudios, seleção de itens de playlists e nova tentativa de tarefas.
- Fila sequencial com progresso e cancelamento; biblioteca local com busca e filtros.
- No Android, miniplayer, fila de reprodução e controles de áudio do sistema.

### Android

<div align="center">

<img src="docs/assets/capturas/android/consulta-player.webp" width="540" alt="MediaFlow no Android: tela de consulta e reprodutor de áudio">

<sub>Telas de consulta e reprodução de áudio no Android.</sub>

</div>

### Origens aceitas

| Origem | Conteúdo |
| --- | --- |
| **YouTube** | Vídeos, Shorts e playlists (até 1.000 vídeos por consulta) |
| **Instagram** | Reels e publicações com um único vídeo |
| **TikTok** | Vídeos individuais |
| **Facebook** | Vídeos públicos e Reels |
| **X** | Publicações com vídeo |
| **Link direto** | Arquivos por HTTPS, só no Android |

A disponibilidade depende da origem. O aplicativo não contorna login ou DRM.

## Como usar

1. Abra o MediaFlow e leia os termos na primeira vez.
2. Cole o link e selecione **Consultar**. A origem é identificada automaticamente na versão em desenvolvimento.
3. Escolha o formato e, se quiser, um trecho; selecione **Adicionar à fila**.
4. Acompanhe a transferência e encontre o arquivo na **Biblioteca**.

Veja a [seleção de formatos e o primeiro download](docs/usuario/uso.md#primeiro-download).

## Privacidade e uso responsável

O processamento, o histórico e o aceite dos termos ficam no dispositivo.
O aplicativo acessa as origens para consultar e baixar mídias e, se
habilitado, o GitHub para verificar atualizações. Consulte os
[termos e a política de privacidade](docs/transparencia/termos-e-privacidade.md).

> [!IMPORTANT]
> Baixe só o que você pode: conteúdo seu, livre ou autorizado pelo titular, pela
> lei e pelas condições da plataforma. O MediaFlow é independente das
> plataformas citadas, e as marcas pertencem aos seus titulares.

## Documentação

- [Guias de uso e instalação](docs/README.md#usuários)
- [Arquitetura, desenvolvimento e distribuição](docs/README.md#engenharia)
- [Políticas, licenças e contribuição](docs/README.md#transparência-e-comunidade)

## Participe

Para relatar um problema, [abra uma issue](https://github.com/Jczarf/MediaFlow/issues/new/choose).
Vulnerabilidades devem ser relatadas de forma privada, conforme a
[política de segurança](SECURITY.md). Antes de enviar código, leia o
[guia de contribuição](CONTRIBUTING.md).

## Licença

Código sob a [licença MIT](LICENSE). O MediaFlow usa yt-dlp, FFmpeg, LAME e
outros componentes, com suas [licenças e atribuições](docs/transparencia/licencas.md).
