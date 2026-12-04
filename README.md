<div align="center">

<img src="docs/marca/logo.svg" width="112" alt="Logo do MediaFlow">

# MediaFlow

**Baixe, recorte e organize vídeos e áudios no Windows, no Linux e no Android.**<br>
Gratuito, de código aberto, sem anúncios, contas ou telemetria.

[![Testes](https://github.com/Jczarf/MediaFlow/actions/workflows/testes.yml/badge.svg?branch=main)](https://github.com/Jczarf/MediaFlow/actions/workflows/testes.yml)
[![Computador 0.8.2](https://img.shields.io/badge/computador-0.8.2-b4232c)](https://github.com/Jczarf/MediaFlow/releases/tag/computador-v0.8.2)
[![Android 0.8.1](https://img.shields.io/badge/Android-0.8.1-b4232c)](https://github.com/Jczarf/MediaFlow/releases/tag/android-v0.8.1)
[![Licença MIT](https://img.shields.io/badge/licen%C3%A7a-MIT-5c5c57)](LICENSE)

[**Baixar**](#baixar) ·
[**Instalar**](docs/instalacao.md) ·
[Recursos](#recursos) ·
[Como usar](#como-usar) ·
[Documentação](docs/README.md) ·
[Relatar problema](https://github.com/Jczarf/MediaFlow/issues/new/choose)

<br>

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/capturas/desktop/principal-escuro.webp">
  <img src="docs/capturas/desktop/principal-claro.webp" width="880" alt="MediaFlow no computador: campo para colar o link, biblioteca em grade e fila de downloads">
</picture>

</div>

## Baixar

| Sistema | Arquivo | Requisito | Passo a passo |
| --- | --- | --- | --- |
| **Windows** | [Instalador (.exe)](https://github.com/Jczarf/MediaFlow/releases/download/computador-v0.8.2/MediaFlow-0.8.2-windows-x86_64-Setup.exe) | Windows 10 (1809) ou 11, 64 bits | [Ver](docs/instalar-windows.md) |
| **Fedora** | [RPM](https://github.com/Jczarf/MediaFlow/releases/download/computador-v0.8.2/mediaflow-0.8.2-1.x86_64.rpm) | x86_64 | [Ver](docs/instalar-linux.md) |
| **Ubuntu, Debian** | [DEB](https://github.com/Jczarf/MediaFlow/releases/download/computador-v0.8.2/mediaflow_0.8.2-1_amd64.deb) | Ubuntu 22.04, Debian 12 ou mais recente | [Ver](docs/instalar-linux.md) |
| **Outros Linux** | [AppImage](https://github.com/Jczarf/MediaFlow/releases/download/computador-v0.8.2/MediaFlow-0.8.2-linux-x86_64.AppImage) | x86_64, glibc 2.35 ou mais recente | [Ver](docs/instalar-linux.md) |
| **Android** | [APK](https://github.com/Jczarf/MediaFlow/releases/download/android-v0.8.1/MediaFlow-0.8.1-android.apk) | Android 8.0 ou mais recente | [**Por marca**](docs/instalar-android.md) |

Tudo vem incluído: não é preciso instalar Python, FFmpeg nem Node.js. Na dúvida,
veja se [roda no seu aparelho](docs/compatibilidade.md).

> [!NOTE]
> O instalador do Windows não tem assinatura digital, e o APK não vem de uma
> loja: o sistema pode mostrar um aviso. O [guia de instalação](docs/instalacao.md)
> mostra cada tela. Baixe só desta página.

## Recursos

<table>
<tr>
<td width="50%" valign="top">

### Cole, escolha e baixe

YouTube, Instagram, TikTok, Facebook e X, em MP4 ou MP3 de 320 kbps, na
qualidade que você escolher.

</td>
<td width="50%" valign="top">

### Só o trecho que interessa

Informe o início e o fim. O recorte é feito no seu dispositivo.

</td>
</tr>
<tr>
<td valign="top">

### Playlists inteiras

Escolha os vídeos e a qualidade máxima do YouTube. Se alguns falharem, repita
só eles.

</td>
<td valign="top">

### Fila que se organiza

O que termina vai para a biblioteca. O que falha diz por quê e o que fazer.

</td>
</tr>
<tr>
<td valign="top">

### Biblioteca de verdade

Busca, filtros, lista ou grade, player e **Desfazer** ao excluir.

</td>
<td valign="top">

### Música no Android

Fila, miniplayer e controles na notificação e na tela de bloqueio.

</td>
</tr>
</table>

<div align="center">
  <img src="docs/capturas/android/apresentacao.webp" width="760" alt="MediaFlow no Android: consulta, biblioteca e reprodutor de áudio">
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

O acesso depende de cada plataforma. O MediaFlow é voltado a conteúdo acessível
sem conta e sem DRM.

## Como usar

<div align="center">
  <img src="docs/ilustracoes/como-usar.svg" width="860" alt="Cole o link, escolha o formato, adicione à fila e aproveite na Biblioteca">
</div>

1. Abra o MediaFlow e leia os termos na primeira vez.
2. Escolha a origem (YouTube, Instagram, TikTok, Facebook ou X), cole o link e
   clique em **Consultar**.
3. Escolha o formato e, se quiser, um trecho.
4. Clique em **Adicionar à fila**. O arquivo pronto aparece na **Biblioteca**.

O [guia de uso](docs/uso.md) explica o restante.

## Privacidade e uso responsável

O processamento, o histórico e o aceite dos termos ficam no seu dispositivo. A
consulta e os downloads se conectam às plataformas de origem.
[Termos e privacidade](docs/termos-e-privacidade.md)

> [!IMPORTANT]
> Baixe só o que você pode: conteúdo seu, livre ou autorizado pelo titular, pela
> lei e pelas condições da plataforma. O MediaFlow é independente das
> plataformas citadas, e as marcas pertencem aos seus titulares.

## Documentação

Todos os guias estão no [índice da documentação](docs/README.md), agrupados pelo
que você quer fazer.

| Se você… | Leia primeiro | Depois veja |
| --- | --- | --- |
| vai instalar | [Instalar](docs/instalacao.md) | [Onde roda](docs/compatibilidade.md) |
| já instalou | [Como usar](docs/uso.md) | [O que acontece quando eu fecho](docs/segundo-plano.md) |
| viu uma mensagem de erro | [Solução de problemas](docs/solucao-de-problemas.md) | [Relatar um problema](docs/solucao-de-problemas.md#relatar-um-problema) |
| quer saber o que foi testado | [Testes e desempenho](docs/testes.md) | [Histórico de mudanças](CHANGELOG.md) |
| vai mexer no código | [Desenvolvimento](docs/desenvolvimento.md) | [Arquitetura](docs/arquitetura.md) e [Compilação](docs/compilacao.md) |

## Participe

- **Algo não funciona?** [Abra uma issue](https://github.com/Jczarf/MediaFlow/issues/new/choose).
- **Falha de segurança?** Siga a [política de segurança](SECURITY.md).
- **Quer contribuir?** Leia o [guia de contribuição](CONTRIBUTING.md).
- **Gostou?** Deixe uma estrela e acompanhe [@Jczarf](https://github.com/Jczarf).

## Licença

Código sob a [licença MIT](LICENSE). O MediaFlow usa yt-dlp, FFmpeg, LAME e
outros componentes, com suas [licenças e atribuições](docs/licencas.md).
