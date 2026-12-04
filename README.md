<div align="center">

<img src="docs/assets/marca/logo.svg" width="112" alt="Logo do MediaFlow">

# MediaFlow

**Baixe, recorte e organize vídeos e áudios no Windows, Linux e Android.**<br>
Gratuito, de código aberto, sem anúncios, contas ou telemetria.

[![CI — Linux](https://github.com/Jczarf/MediaFlow/actions/workflows/testes.yml/badge.svg?branch=main)](https://github.com/Jczarf/MediaFlow/actions/workflows/testes.yml)
[![Computador 0.8.2](https://img.shields.io/badge/computador-0.8.2-b4232c)](https://github.com/Jczarf/MediaFlow/releases/tag/computador-v0.8.2)
[![Android 0.8.1](https://img.shields.io/badge/Android-0.8.1-b4232c)](https://github.com/Jczarf/MediaFlow/releases/tag/android-v0.8.1)
[![Licença MIT](https://img.shields.io/badge/licen%C3%A7a-MIT-5c5c57)](LICENSE)

[**Baixar**](#baixar) ·
[**Instalar**](docs/usuario/instalacao.md) ·
[Recursos](#recursos) ·
[Como usar](#como-usar) ·
[Documentação](docs/README.md) ·
[Relatar problema](https://github.com/Jczarf/MediaFlow/issues/new/choose)

<br>

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/capturas/desktop/principal-escuro.webp">
  <img src="docs/assets/capturas/desktop/principal-claro.webp" width="880" alt="MediaFlow no computador: campo para colar o link, biblioteca em grade e fila de downloads">
</picture>

</div>

## Baixar

Pacotes disponíveis nas releases publicadas. Cada release inclui os arquivos de verificação SHA-256.

| Sistema | Arquivo | Requisito | Passo a passo |
| --- | --- | --- | --- |
| **Windows** | [Instalador (.exe)](https://github.com/Jczarf/MediaFlow/releases/download/computador-v0.8.2/MediaFlow-0.8.2-windows-x86_64-Setup.exe) | Windows 10 (1809) ou 11, 64 bits | [Ver](docs/usuario/instalar-windows.md) |
| **Fedora** | [RPM](https://github.com/Jczarf/MediaFlow/releases/download/computador-v0.8.2/mediaflow-0.8.2-1.x86_64.rpm) | Fedora 36+, x86_64 | [Ver](docs/usuario/instalar-linux.md) |
| **Ubuntu, Debian** | [DEB](https://github.com/Jczarf/MediaFlow/releases/download/computador-v0.8.2/mediaflow_0.8.2-1_amd64.deb) | Ubuntu 22.04, Debian 12 ou mais recente | [Ver](docs/usuario/instalar-linux.md) |
| **Outros Linux** | [AppImage](https://github.com/Jczarf/MediaFlow/releases/download/computador-v0.8.2/MediaFlow-0.8.2-linux-x86_64.AppImage) | x86_64, glibc 2.35 ou mais recente | [Ver](docs/usuario/instalar-linux.md) |
| **Android** | [APK](https://github.com/Jczarf/MediaFlow/releases/download/android-v0.8.1/MediaFlow-0.8.1-android.apk) | Android 8.0+, 64 bits | [**Por marca**](docs/usuario/instalar-android.md) |

Os pacotes incluem o motor de mídia; não é preciso instalar Python, FFmpeg ou Node.js. Confira a [compatibilidade](docs/usuario/compatibilidade.md).

> [!NOTE]
> O instalador do Windows não tem assinatura digital, e o APK não vem de uma
> loja: o sistema pode mostrar um aviso. O [guia de instalação](docs/usuario/instalacao.md)
> mostra cada tela. Baixe só desta página e confira a integridade do arquivo antes de executá-lo.

## Recursos

<table>
<tr>
<td width="50%" valign="top">

### Vídeos e áudios

YouTube, Instagram, TikTok, Facebook e X, em MP4 ou MP3 de 320 kbps, na
qualidade que você escolher.

</td>
<td width="50%" valign="top">

### Recorte de mídia

Informe o início e o fim. O recorte é feito no seu dispositivo.

</td>
</tr>
<tr>
<td valign="top">

### Playlists

Escolha os vídeos e a qualidade máxima do YouTube. Se alguns falharem, repita
só eles.

</td>
<td valign="top">

### Fila de downloads

Downloads concluídos vão para a biblioteca. Falhas exibem o motivo e a ação sugerida.

</td>
</tr>
<tr>
<td valign="top">

### Biblioteca multimídia

Busca, filtros, lista ou grade, player e **Desfazer** ao excluir.

</td>
<td valign="top">

### Reprodução no Android

Fila, miniplayer e controles na notificação e na tela de bloqueio.

</td>
</tr>
</table>

<div align="center">
  <img src="docs/assets/capturas/android/apresentacao.webp" width="760" alt="MediaFlow no Android: consulta, biblioteca e reprodutor de áudio">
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
  <img src="docs/assets/ilustracoes/como-usar.svg" width="860" alt="Cole o link, escolha o formato, adicione à fila e aproveite na Biblioteca">
</div>

1. Abra o MediaFlow e leia os termos na primeira vez.
2. Escolha a origem (YouTube, Instagram, TikTok, Facebook ou X), cole o link e
   clique em **Consultar**.
3. Escolha o formato e, se quiser, um trecho.
4. Clique em **Adicionar à fila**. O arquivo pronto aparece na **Biblioteca**.

O [guia de uso](docs/usuario/uso.md) explica o restante.

## Privacidade e uso responsável

O processamento, o histórico e o aceite dos termos ficam no seu dispositivo. A
consulta e os downloads se conectam às plataformas de origem.
[Termos e privacidade](docs/transparencia/termos-e-privacidade.md)

> [!IMPORTANT]
> Baixe só o que você pode: conteúdo seu, livre ou autorizado pelo titular, pela
> lei e pelas condições da plataforma. O MediaFlow é independente das
> plataformas citadas, e as marcas pertencem aos seus titulares.

## Documentação

| Usuários | Desenvolvimento | Transparência |
| --- | --- | --- |
| [Instalação](docs/usuario/instalacao.md) | [Ambiente de desenvolvimento](docs/engenharia/desenvolvimento.md) | [Compatibilidade](docs/usuario/compatibilidade.md) |
| [Guia de uso](docs/usuario/uso.md) | [Arquitetura](docs/engenharia/arquitetura.md) | [Testes e desempenho](docs/engenharia/testes.md) |
| [Solução de problemas](docs/usuario/solucao-de-problemas.md) | [Compilação](docs/engenharia/compilacao.md) · [Distribuição](docs/engenharia/distribuicao.md) | [Termos e privacidade](docs/transparencia/termos-e-privacidade.md) |

[Índice completo da documentação](docs/README.md)

## Participe

- **Algo não funciona?** [Abra uma issue](https://github.com/Jczarf/MediaFlow/issues/new/choose).
- **Falha de segurança?** Siga a [política de segurança](SECURITY.md).
- **Quer contribuir?** Leia o [guia de contribuição](CONTRIBUTING.md).
- **Gostou?** Deixe uma estrela e acompanhe [@Jczarf](https://github.com/Jczarf).

## Licença

Código sob a [licença MIT](LICENSE). O MediaFlow usa yt-dlp, FFmpeg, LAME e
outros componentes, com suas [licenças e atribuições](docs/transparencia/licencas.md).
