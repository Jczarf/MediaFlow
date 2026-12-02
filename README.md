# MediaFlow

O MediaFlow consulta, baixa e organiza vídeos e áudios no computador ou
no celular. Você escolhe a origem, cola o link e acompanha a fila até o
arquivo chegar à biblioteca. A distribuição oficial é gratuita, sem
anúncios, contas ou telemetria de uso.

![MediaFlow no computador, com a fila em seções e a biblioteca](docs/capturas/desktop/principal.png)

<table>
  <tr>
    <td><img src="docs/capturas/android/consulta-0.6.0.png" width="230" alt="Consulta Android com seleção de plataformas e entrada do link"></td>
    <td><img src="docs/capturas/android/biblioteca-sintetica.png" width="230" alt="Biblioteca Android com uma faixa de teste"></td>
    <td><img src="docs/capturas/android/player.png" width="230" alt="Reprodutor musical do MediaFlow no Android"></td>
  </tr>
</table>

## Funcionalidades

- Consulta de links, seleção de formato e qualidade, fila sequencial com
  progresso, cancelamento e nova tentativa.
- Playlists do YouTube com seleção de vídeos e qualidade máxima. A fila
  agrupa as tarefas e permite repetir só as que falharam.
- Recorte local de vídeos e áudios. O MediaFlow baixa a mídia, recorta o
  trecho escolhido e conserva o resultado. Em vídeo, o início pode
  coincidir com um quadro-chave anterior ao ponto indicado.
- Biblioteca com busca, filtro por tipo e por origem, ordem e seleção de
  vários itens; excluir pode ser desfeito por alguns segundos. O
  computador tem player integrado, lista ou grade e aceita colar ou
  arrastar um link para consultar. No Android, o vídeo abre em um
  aplicativo do dispositivo e o áudio toca no MediaFlow, com fila
  (que recebe os downloads novos), miniplayer e controles de mídia.
- No Android, links HTTPS diretos, exportação de cópias e escolha da
  pasta de downloads pelo seletor do sistema.

## Origens e formatos

| Origem | Conteúdo aceito |
| --- | --- |
| YouTube | Vídeos, Shorts e playlists (até 1.000 vídeos por consulta) |
| Instagram | Reels e publicações com um único vídeo |
| TikTok | Vídeos individuais |
| Facebook | Vídeos públicos e Reels |
| X | Publicações com vídeo |

As cinco origens usam MP4 (H.264 com AAC, quando disponível) ou MP3 de
320 kbps. O Android também preserva o formato original nos links diretos
compatíveis. O acesso depende das condições e da disponibilidade de cada
plataforma. O fluxo oficial é voltado a conteúdos acessíveis sem conta
e sem DRM.

## Instalação

Baixe a versão mais recente em
[Releases](https://github.com/Jczarf/MediaFlow/releases): **0.7.0** para
computador e **0.7.3** para Android.

| Plataforma | Requisito | Pacote |
| --- | --- | --- |
| Windows | Windows 10 (1809 ou mais recente) ou 11, 64 bits | Instalador, sem assinatura digital: o SmartScreen avisa |
| Linux | x86_64, glibc 2.35 ou mais recente | AppImage, RPM (Fedora) ou DEB (Ubuntu, Debian) |
| Android | 8.0 ou mais recente, arm64-v8a ou x86_64 | APK assinado, instalado fora de loja |

Os instaladores incluem o runtime e o motor de mídia. Consulte o
[guia de instalação](docs/uso.md#instalação), a
[matriz de distribuição](docs/distribuicao.md#matriz-de-homologação) e as
[receitas de compilação](docs/compilacao.md).

## Uso básico

Na primeira abertura, leia os termos de uso e privacidade e registre sua
decisão. Depois, em **Consultar**, escolha a plataforma e cole o link.
Selecione o formato e, se quiser, um trecho. Adicione à fila e encontre
o arquivo concluído na **Biblioteca**. O [guia de uso](docs/uso.md) explica
playlists, pastas, exportação e atualização.

## Privacidade e uso responsável

A aplicação processa mídias e guarda o aceite e o histórico no dispositivo.
A consulta, as miniaturas e os downloads usam conexões com serviços externos,
como as plataformas de origem e suas redes de distribuição. O MediaFlow é
independente delas. Use conteúdos cuja aquisição e processamento sejam
permitidos pela legislação, pelos titulares dos direitos e pelas condições
da plataforma de origem. Consulte os [termos e as informações de privacidade](docs/termos-e-privacidade.md).

## Documentação

| Documento | Conteúdo |
| --- | --- |
| [Uso](docs/uso.md) | Instalação, utilização, armazenamento e solução de problemas |
| [Arquitetura](docs/arquitetura.md) | Componentes, persistência, rede e fluxo da fila |
| [Desenvolvimento](docs/desenvolvimento.md) | Execução local, testes e manutenção |
| [Compilação](docs/compilacao.md) | Receitas Linux, Windows e Android |
| [Distribuição](docs/distribuicao.md) | Versões, checksums, assinaturas e homologação |
| [Design](DESIGN.md) | Marca, componentes e acessibilidade |
| [Contribuir](CONTRIBUTING.md) | Relatos, sugestões e envio de código |
| [Código de conduta](CODE_OF_CONDUCT.md) | Convivência no projeto |
| [Segurança](SECURITY.md) | Proteções e relato de vulnerabilidades |
| [Histórico de mudanças](CHANGELOG.md) | Mudanças por plataforma e versão |

## Desenvolvimento e contribuições

Para reproduzir um problema, informe a versão, a plataforma, os passos
mínimos e o resultado observado. Use mídia sintética ou autorizada e revise
os registros antes de compartilhá-los. Para contribuir, leia
[CONTRIBUTING.md](CONTRIBUTING.md) e as [instruções de desenvolvimento](docs/desenvolvimento.md).
Relatos de vulnerabilidade seguem a [política de segurança](SECURITY.md).

## Apoio voluntário

O apoio à manutenção é opcional e todas as funcionalidades permanecem
gratuitas. Acompanhe o desenvolvedor em [github.com/Jczarf](https://github.com/Jczarf).

## Licença

O código próprio do MediaFlow é distribuído sob a [licença MIT](LICENSE).
Os componentes e símbolos de terceiros mantêm suas
[respectivas licenças e atribuições](docs/licencas.md).
