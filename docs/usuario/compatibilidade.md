<div align="center">

# O MediaFlow roda no meu aparelho?

Onde funciona, onde não funciona e o que esperar de um aparelho mais simples.

[Resposta rápida](#resposta-rápida) ·
[Windows](#windows) ·
[Linux](#linux) ·
[Android](#android) ·
[Navegador](#navegador) ·
[Aparelho simples](#em-um-aparelho-simples) ·
[Limitações](#limitações)

</div>

> Os pacotes têm como alvo Windows 10 (1809+) e 11 de 64 bits, Linux x86_64
> com glibc 2.35+ e Android 8+ com sistema ARM64 ou x86_64. A tabela distingue os ambientes
> homologados dos previstos. Não há versão para macOS, iOS ou sistemas de 32 bits.

## Resposta rápida

✅ Compatível nos cenários indicados; ⚠️ previsto, não homologado ou com ressalvas; ❌ incompatível. Consulte a matriz de homologação para distinguir testes reais de previsão.

| Aparelho | Roda? | Mínimo | Para usar com folga |
| --- | --- | --- | --- |
| **Windows** | ✅ 11; ⚠️ 10 (1809+) de 64 bits | 2 GB de RAM, 200 MB livres e o espaço dos vídeos | 4 GB de RAM |
| **Linux** | ✅ x86_64 com glibc 2.35 ou mais recente | 1 GB de RAM (512 MB livres) e 400 MB de disco | 2 GB de RAM |
| **Celular ou tablet** | ⚠️ Android 8+, 64 bits (emuladores homologados) | 2 GB de RAM | 3 GB de RAM |
| **Mac, iPhone e iPad** | ❌ Não há versão | | |
| **Computador de 32 bits** | ❌ | | |
| **Raspberry Pi e outros ARM com Linux** | ❌ | | |
| **Android de 32 bits** | ❌ O Android recusa a instalação | | |
| **TV com Android, Chromebook, relógio** | ⚠️ Não testado | | |

> [!TIP]
> Não sabe qual é o seu? No Windows, abra **Configurações → Sistema → Sobre**. No
> Android, **Configurações → Sobre o telefone**. A instalação bem-sucedida não garante que todas as funções foram validadas.

Para instalar, siga o [guia do seu aparelho](instalacao.md). A [matriz de homologação](../engenharia/distribuicao.md#matriz-de-homologação) distingue os ambientes testados. Os resultados estão em [Testes e desempenho](../engenharia/testes.md).

## Windows

| Situação | Roda? | O que acontece |
| --- | --- | --- |
| Windows 11, 64 bits | ✅ | Testado em máquina virtual, com 4 GB e com 2 GB de RAM |
| Windows 10 1809 ou mais recente, 64 bits | ⚠️ | Compatível pelos componentes; esta versão não foi testada nele |
| Windows 11 em ARM | ⚠️ | Deve rodar pela emulação do Windows; não testado |
| Windows 10 em ARM | ❌ | Não emula programas de 64 bits |
| Windows 10 anterior à 1809, 8.1, 8 e 7 | ❌ | O instalador não é para essas versões |
| Windows de 32 bits | ❌ | Não há versão |
| Modo S | ❌ | O Windows só aceita programas da Microsoft Store |
| Aberto "como administrador" | ✅ | Não é necessário; funciona, e depois abre normalmente |

## Linux

| Distribuição | Roda? | Observação |
| --- | --- | --- |
| Fedora 36 ou mais recente | ✅ | Fedora 43 testado |
| Ubuntu 22.04 ou mais recente, Mint 21 ou mais recente | ✅ | Ubuntu 22.04 e 24.04 testados |
| Debian 12 ou mais recente | ✅ | Debian 12 e 13 testados |
| openSUSE Leap 15.6, Arch, AlmaLinux 10 | ✅ | Pelo AppImage |
| Ubuntu 20.04, Debian 11, AlmaLinux 9 | ❌ | Abre, mas não baixa: "ffprobe não pôde ser executado" |
| Alpine e outras com musl | ❌ | Não abre |
| ARM64 (Raspberry Pi), 32 bits | ❌ | Não há versão |

Na dúvida, rode `ldd --version`: a primeira linha precisa mostrar 2.35 ou mais.

## Android

| Situação | Roda? | Observação |
| --- | --- | --- |
| Android 8 a 16, 64 bits | ⚠️ | Android 8, 9, 12, 15 e 16 testados em emulador x86_64; ARM64 físico ainda não homologado |
| Android 7 ou anterior | ❌ | O Android recusa a instalação |
| Sistema Android de 32 bits | ❌ | "App não compatível" |
| 1 GB de RAM | ⚠️ | Ensaios em emulador com lentidão; aparelhos físicos não homologados |
| Páginas de memória de 16 KB (Android 15 e 16) | ✅ | Compatível |
| Tela pequena, dobrável, tablet, tema escuro, letra grande | ✅ | Telas de 320 × 480 a 2560 × 1600 e letra a 200% |
| Aparelho sem serviços do Google | ⚠️ | O aplicativo não depende dos serviços do Google; aparelhos sem esses serviços não homologados |

## Navegador

No computador, a janela do MediaFlow abre no seu navegador:

| Navegador | Versão mínima |
| --- | --- |
| Chrome, Edge, Brave, Opera e outros baseados no Chromium | 116 |
| Firefox | 125 |
| Safari | 17.4 (o MediaFlow não tem versão para Mac) |
| Internet Explorer | Não funciona |

Num navegador antigo, o MediaFlow avisa no topo da página. JavaScript precisa
estar ativo.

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

<sub>Medidas com internet rápida. A velocidade da sua conexão costuma pesar mais.
"Computador fraco" é uma fração de um processador atual (25% a 50% de um
núcleo); "celular simples" é um emulador com um núcleo, mais rápido que um
aparelho antigo. Os números completos estão em [Testes e desempenho](../engenharia/testes.md).</sub>

> [!TIP]
> **Deixe mais leve:** escolha 360p ou 480p, prefira MP4 a MP3 (o MP4 não é
> convertido) e feche outras abas. Os resultados de desempenho dependem do aparelho e da quantidade de itens.

## Limitações

| Limite | Por quê | O que fazer |
| --- | --- | --- |
| A pasta de downloads não pode ficar em pendrive **exFAT** ou **FAT32** (computador) | O MediaFlow precisa de um recurso que esses formatos não têm | Baixe no disco do computador e copie depois, ou use NTFS, ext4 ou Btrfs |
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
  sem exigir AVX. Executados em modelos emulados Opteron G1, Conroe, Nehalem e
  Haswell.
- **Memória no Linux:** com 384 MB livres, baixa e converte sem encerramento por
  falta de memória; com 320 MB, o sistema encerrou processos auxiliares e o
  download terminou com uma alternativa. Daí a recomendação de 512 MB livres.
- **Disco:** exige `link()` no destino (NTFS, ext4, Btrfs, XFS). O Windows
  ocupa 175 MB instalado; o AppImage, 98 MB.
- **Navegador:** usa Popover API, `:has()` e `AbortSignal.any()`.
- **Android:** `minSdk` 26, `targetSdk` 36, `arm64-v8a` e `x86_64`, APK de 43 MB.
- **glibc:** FFmpeg e Node.js são ligados à 2.35. Veja a
  [distribuição](../engenharia/distribuicao.md#o-que-vai-em-cada-pacote).

</details>

---

[Documentação](../README.md) · **Próximo: [instalar](instalacao.md)** · [Testes e desempenho](../engenharia/testes.md)
