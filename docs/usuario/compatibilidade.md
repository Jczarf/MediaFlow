<a href="../../README.md#instalação-e-uso"><picture>
  <source media="(max-width: 600px)" srcset="../assets/marca/faixas/instalacao-e-uso-celular.svg">
  <img src="../assets/marca/faixas/instalacao-e-uso.svg" width="840" alt="Documentação: Instalação e uso. Voltar ao índice">
</picture></a>

# Compatibilidade

Escolha um pacote para seu aparelho. Os requisitos abaixo vêm das
receitas atuais. A [homologação por versão](../engenharia/testes.md)
registra quais pacotes foram testados, em quais sistemas e com quais limites.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Resumo

| Aparelho | Pacote | Memória e espaço de referência |
| --- | --- | --- |
| Windows 10 (1809+) ou 11, 64 bits | [EXE](instalar-windows.md) | 2 GB de RAM (4 GB recomendados), 200 MB livres além das mídias |
| Linux x86_64 com glibc 2.35+ | [RPM, DEB ou AppImage](instalar-linux.md) | 1 GB de RAM (2 GB recomendados, com 512 MB livres), 400 MB de disco além das mídias |
| Android 8+, ARM64 ou x86_64 | [APK](instalar-android.md) | 2 GB de RAM (3 GB recomendados) |

As referências de memória e armazenamento ajudam a dimensionar o aparelho.
A arquitetura e a versão do sistema determinam qual pacote pode ser instalado.
Não há pacotes para macOS, iPhone, iPad ou Linux ARM (incluindo Raspberry Pi).
TV com Android, Chromebook e relógio seguem sem ensaios registrados.


> [!TIP]
> - **Windows.** Abra **Configurações → Sistema → Sobre**.
> - **Android.** Abra **Configurações → Sobre o telefone**.
> - **Linux.** A primeira linha de `ldd --version` precisa mostrar glibc 2.35 ou mais recente.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Windows

Há um único instalador por versão, que verifica a compatibilidade sozinho. Não é
preciso escolher pacote por edição do Windows ou por fabricante do processador.

| Situação | O que esperar |
| --- | --- |
| Windows 10 a partir da build 17763 (1809) ou Windows 11 em x64 | Alvo do instalador. Confira os [ensaios por versão](../engenharia/testes.md). |
| Windows 11 em ARM | A receita admite a emulação x64. Esse ambiente ainda não tem ensaio registrado. |
| Windows 10 em ARM, Windows anterior ao 10 1809 ou sistema de 32 bits | Fora do alvo da receita. |
| Modo S | O pacote é um instalador EXE fora da Microsoft Store. |

O instalador trabalha no perfil do usuário. A
[receita NSIS](../../packaging/windows/instalador.nsi) contém as verificações
de versão e arquitetura.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Linux

| Seu ambiente | Pacote a escolher |
| --- | --- |
| Fedora com glibc 2.35 ou mais recente | RPM |
| Ubuntu 22.04+, Debian 12+ e derivados compatíveis, como Mint 21+ | DEB |
| Outra distribuição x86_64 com glibc 2.35 ou mais recente | AppImage. Veja os [ambientes ensaiados por versão](../engenharia/testes.md). |
| Ubuntu 20.04, Debian 11, AlmaLinux 9 ou outro sistema com glibc anterior a 2.35 | O motor do pacote pode falhar ao abrir FFprobe. |
| Alpine e outras distribuições com musl, Linux ARM ou 32 bits | Fora do alvo dos pacotes. |

RPM e DEB declaram glibc 2.35 ou mais recente e a biblioteca C++.
Veja a [receita RPM](../../packaging/linux/mediaflow.spec) e a
[geração do DEB](../../packaging/linux/construir-nativos.sh).

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Android

| Situação | O que esperar |
| --- | --- |
| Android 8 ou superior em ARM64 ou x86_64 | Alvo do APK. Confira os [ensaios por versão](../engenharia/testes.md). |
| Páginas de memória de 16 KB | O roteiro do APK inclui [verificações de alinhamento](../engenharia/distribuicao.md#verificações-do-apk). O registro da 1.0.0 inclui ensaio no Android 16. |
| Tela pequena, dobrável, tablet e tema escuro | Os registros de interface cobrem telas de 320 × 480 a 2560 × 1600. No celular, o app fica na vertical. Em telas largas, a navegação fica na lateral. |
| Letra grande | Desde a 1.4.0, o tamanho da fonte do Android não muda o app. Para aumentar, use a ampliação de tela do sistema. |
| Android Auto | Funciona a partir da 1.4.0. Ainda não foi testado em um carro. |
| 1 GB de RAM | A execução em emulador foi mais lenta. Falta ensaio em aparelho físico nessa faixa. |
| Aparelho sem serviços do Google | O [Gradle do app](../../android/app/build.gradle.kts) não inclui essa dependência. Falta ensaio em um aparelho físico nessa configuração. |
| Android 7 ou anterior, ou sistema de 32 bits | O pacote requer API 26 e inclui somente as duas ABIs de 64 bits. |

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Navegador

No computador, a interface abre no navegador padrão. Use Chrome, Edge
ou Firefox atualizado, com JavaScript habilitado. Se aparecer o aviso
**Este navegador é antigo demais para o MediaFlow**, atualize-o ou
abra o endereço em outro navegador compatível.

| Navegador padrão | Como o MediaFlow abre |
| --- | --- |
| Chrome, Chromium, Edge, Brave, Vivaldi, Helium ou Thorium | Janela própria, sem abas nem barra de endereço |
| Firefox e os demais | Aba do navegador |

A janela própria usa o mesmo perfil do navegador. O tema e o ponto em que
cada vídeo parou são os mesmos da aba. Para usar a aba, desligue
**Configurações → Programa → Abrir em janela própria**.

A [verificação da interface](../../desktop/src/mediaflow/static/js/navegador.js)
testa Popover API, `HTMLDialogElement.showModal()`, `:has()` e
`AbortSignal.any()`. Ela verifica recursos, sem comparar números de versão
ou nomes de navegador.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Em um aparelho simples

- Comece em **360p** ou **480p**.
- Feche abas ou aplicativos que estiverem ocupando memória.
- Prefira um MP4 disponível na origem. Costuma exigir menos processamento do que converter áudio para MP3.

A conexão e a origem também influenciam o tempo. Os
[resultados históricos de desempenho](../engenharia/testes.md#ambientes-e-desempenho) mostram quanto
demorou e qual foi o consumo nos ambientes ensaiados.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Limitações

| Limite | Por quê | O que fazer |
| --- | --- | --- |
| No computador, a pasta de downloads não pode ficar em pendrive exFAT ou FAT32 | A [publicação segura](../engenharia/arquitetura.md#publicar-e-recuperar) exige hard links, que esses formatos não oferecem | Baixe no disco do computador e copie depois, ou use NTFS, ext4 ou Btrfs |
| Até três downloads ao mesmo tempo, dois por origem | As origens podem limitar requisições | A fila segue sozinha |
| Parte de uma transferência foi interrompida | As trilhas parciais são descartadas | Veja [o que a fila consegue recuperar](uso.md#se-o-download-parar-no-meio) |
| Prazo para downloads em segundo plano no Android 15+ | Limite do sistema | Abra o app e use **Tentar novamente**. Veja [Downloads com a tela apagada](solucao-de-problemas.md#downloads-com-a-tela-apagada) |
| A resolução desejada não aparece | O Android verifica se o aparelho reproduz o VP9 e os vídeos acima de 1080p. O computador vai até 2160p, conforme a origem. | Escolha uma das resoluções disponíveis |
| No computador, um MP4 em VP9 ou AV1 não abre em outro aparelho ou programa | O vídeo mantém o codec da origem | Baixe uma opção em H.264, sem a marca VP9 ou AV1 |
| Sem login, sem DRM, sem transmissões ao vivo | Só conteúdo acessível sem conta | |
| Muitos downloads seguidos podem ser limitados pela origem | Limite temporário da origem | A fila espera e tenta de novo. Se o item for para **Não concluídos** (no Android, **Histórico**), aguarde alguns minutos e use **Tentar novamente** |

<details>
<summary><strong>Detalhes técnicos</strong></summary>

- **Processador:** Python, Node.js e FFmpeg usam a base x86-64 (2003 em diante),
  sem exigir AVX. Executados em modelos emulados Opteron G1, Conroe, Nehalem e Haswell.
- **Memória no Linux:** com 384 MB livres, baixa e converte sem encerramento por
  falta de memória; com 320 MB, o sistema encerrou processos auxiliares e o
  download terminou com uma alternativa. Daí a recomendação de 512 MB livres.
- **Disco.** O desktop exige hard links no destino de downloads, como
  nos sistemas de arquivos NTFS, ext4, Btrfs e XFS.
- **Tamanhos observados.** Na 1.3.0 do computador, a instalação no Windows
  ocupa 184 MB e o AppImage tem 93 MB. O APK da 1.4.1 tem 36 MB.

</details>

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

**Veja também**

[![Windows: instalador, avisos e atualização](../assets/marca/cartoes/instalar-windows.svg)](../usuario/instalar-windows.md)
[![Linux: RPM, DEB e AppImage](../assets/marca/cartoes/instalar-linux.svg)](../usuario/instalar-linux.md)
[![Android: APK e permissões](../assets/marca/cartoes/instalar-android.svg)](../usuario/instalar-android.md)
