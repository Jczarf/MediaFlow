<sub>[Documentação](../README.md) › Instalação</sub>

# Compatibilidade

Onde o MediaFlow roda, o que foi testado e o que esperar de um aparelho mais simples.

Os pacotes têm como alvo Windows 10 (1809 ou mais recente) e Windows 11 de 64 bits,
Linux x86_64 com glibc 2.35 ou mais recente e Android 8 ou mais recente com sistema
ARM64 ou x86_64.

## Resumo

| Aparelho | Mínimo | Recomendado | Testado |
| --- | --- | --- | --- |
| Windows 10 (1809+) e 11, 64 bits | 2 GB de RAM, 200 MB livres e o espaço dos vídeos | 4 GB de RAM | Sim |
| Linux x86_64 com glibc 2.35+ | 1 GB de RAM (512 MB livres) e 400 MB de disco | 2 GB de RAM | Sim |
| Android 8+, 64 bits | 2 GB de RAM | 3 GB de RAM | Em emuladores e em um Galaxy S25; demais aparelhos previstos |

- **Previsto, sem teste:** TV com Android, Chromebook e relógio.
- **Não há versão:** Mac, iPhone e iPad, computadores de 32 bits, Raspberry Pi e outros
  ARM com Linux. O Android de 32 bits recusa a instalação.

> [!TIP]
> Para saber a versão do seu sistema: no Windows, **Configurações → Sistema → Sobre**;
> no Android, **Configurações → Sobre o telefone**; no Linux, `ldd --version`
> (a primeira linha precisa mostrar 2.35 ou mais).

Os ensaios de cada versão estão em [Testes e homologação](../engenharia/testes.md).

## Windows

Há um único instalador por versão, que verifica a compatibilidade sozinho. Não é
preciso escolher pacote por edição do Windows ou por fabricante do processador.

| Situação | Roda? | Observação |
| --- | --- | --- |
| Windows 11, 64 bits | Sim | 1.0.0 homologada em máquina virtual LTSC x64: instalação, atualização, recuperação e remoção |
| Windows 10 1809 ou mais recente, 64 bits | Sim | 1.0.0 instalada e executada no Windows 10 LTSC 2021 (build 19044); o roteiro completo de atualização foi aprovado com o código em desenvolvimento |
| Windows 11 em ARM | Previsto | Deve rodar pela emulação x64 do Windows; não testado |
| Windows 10 em ARM | Não | O sistema não emula programas de 64 bits |
| Windows 10 anterior à 1809, 8.1, 8 e 7 | Não | O instalador recusa essas versões |
| Windows de 32 bits | Não | Não há versão |
| Modo S | Não | O Windows só aceita programas da Microsoft Store |
| Aberto "como administrador" | Sim | Não é necessário; depois volta a abrir normalmente |

## Linux

| Distribuição | Roda? | Observação |
| --- | --- | --- |
| Fedora 36 ou mais recente | Sim | RPM testado no Fedora 45; AppImage no Fedora 43 e 45 |
| Ubuntu 22.04 ou mais recente, Mint 21 ou mais recente | Sim | Ubuntu 22.04 e 24.04 testados |
| Debian 12 ou mais recente | Sim | Debian 12 e 13 testados |
| openSUSE Leap 15.6, Arch, AlmaLinux 10 | Sim | Pelo AppImage |
| Ubuntu 20.04, Debian 11, AlmaLinux 9 | Não | Abre, mas não baixa: "ffprobe não pôde ser executado" (glibc antiga) |
| Alpine e outras com musl | Não | Não abre |
| ARM64 (Raspberry Pi), 32 bits | Não | Não há versão |

## Android

| Situação | Roda? | Observação |
| --- | --- | --- |
| Android 8 ou superior, 64 bits | Sim | 1.0.0 testada no Android 8, 10, 15 e 16 em emulador x86_64 e em um Galaxy S25 ARM64; outros aparelhos previstos |
| Páginas de memória de 16 KB (Android 15 e 16) | Sim | Testado no Android 16 |
| Tela pequena, dobrável, tablet, tema escuro, letra grande | Sim | Telas de 320 × 480 a 2560 × 1600 e letra a 200% |
| 1 GB de RAM | Previsto | Funciona com lentidão em emulador; aparelhos físicos não testados |
| Aparelho sem serviços do Google | Previsto | O aplicativo não depende desses serviços; não testado |
| Android 7 ou anterior | Não | O sistema recusa a instalação |
| Sistema Android de 32 bits | Não | "App não compatível" |

## Navegador

No computador, a janela do MediaFlow abre no navegador padrão:

| Navegador | Versão mínima |
| --- | --- |
| Chrome, Edge, Brave, Opera e outros baseados no Chromium | 116 |
| Firefox | 125 |
| Safari | 17.4 (o MediaFlow não tem versão para Mac) |
| Internet Explorer | Não funciona |

Num navegador antigo, o MediaFlow mostra um aviso no topo da página e pede outro
navegador. O JavaScript precisa estar ativo.

## Em um aparelho simples

O MediaFlow é leve parado e usa o processador só para baixar e converter.

| O que você faz | Computador comum | Computador fraco | Celular simples |
| --- | --- | --- | --- |
| Abrir | 1 a 2 s | 4 a 8 s | 1 a 2 s |
| Consultar um link | 5 s | 13 a 17 s | 20 s |
| Vídeo de 10 min em 360p | 15 s | 25 s | — |
| Vídeo de 10 min em 1080p (288 MB) | 30 s | 50 s | 1 min |
| Vídeo de 10 min em MP3 | 35 s | 1 a 4 min | — |
| Memória parado | 80 a 95 MB | igual | 45 a 50 MB |
| Memória baixando | até 450 MB | igual | 130 MB |

Medidas com internet rápida; a velocidade da conexão costuma pesar mais.
"Computador fraco" é uma fração de um processador atual (25% a 50% de um
núcleo); "celular simples" é um emulador com um núcleo, mais rápido que um
aparelho antigo. Os detalhes estão em [Testes e homologação](../engenharia/testes.md#ambientes-e-desempenho).

> [!TIP]
> Para deixar mais leve, escolha 360p ou 480p, prefira MP4 a MP3 (o MP4 não é
> convertido) e feche outras abas.

## Limitações

| Limite | Por quê | O que fazer |
| --- | --- | --- |
| No computador, a pasta de downloads não pode ficar em pendrive exFAT ou FAT32 | O MediaFlow precisa de um recurso que esses formatos não têm | Baixe no disco do computador e copie depois, ou use NTFS, ext4 ou Btrfs |
| Um download por vez | Evita bloqueios das origens e poupa aparelhos simples | A fila segue sozinha |
| Download interrompido recomeça do início | Os arquivos parciais são descartados | Use **Tentar novamente** |
| Android 15 ou mais recente: 6 horas de download em segundo plano a cada 24 horas | Regra do sistema | Abra o app e use **Tentar novamente** |
| MP4 só em H.264; no Android, até 1080p | O MediaFlow não converte vídeo | Escolha outra qualidade ou MP3 |
| Sem login, sem DRM, sem transmissões ao vivo | Só conteúdo acessível sem conta | |
| Muitos downloads seguidos podem ser limitados pela origem | Limite temporário da origem | Espere alguns minutos |
| No Android, não aparece em **Compartilhar** do YouTube | Ainda não implementado | Copie o link e toque em **Colar link** |

<details>
<summary><strong>Detalhes técnicos</strong></summary>

- **Processador:** Python, Node.js e FFmpeg usam a base x86-64 (2003 em diante),
  sem exigir AVX. Executados em modelos emulados Opteron G1, Conroe, Nehalem e Haswell.
- **Memória no Linux:** com 384 MB livres, baixa e converte sem encerramento por
  falta de memória; com 320 MB, o sistema encerrou processos auxiliares e o
  download terminou com uma alternativa. Daí a recomendação de 512 MB livres.
- **Disco:** exige `link()` no destino (NTFS, ext4, Btrfs, XFS). No Windows, a
  instalação ocupa 175 MB; o AppImage tem 98 MB.
- **Navegador:** usa Popover API, `:has()` e `AbortSignal.any()`.
- **Android:** `minSdk` 26, `targetSdk` 36, `arm64-v8a` e `x86_64`, APK de 43 MB.
- **glibc:** a versão 1.0.0 do computador usa símbolos de até a versão 2.35,
  vindos das bibliotecas do FFmpeg. Veja o
  [conteúdo dos pacotes](../engenharia/distribuicao.md#o-que-vai-em-cada-pacote).

</details>
