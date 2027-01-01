<a href="README.md#projeto"><picture>
  <source media="(max-width: 600px)" srcset="docs/assets/marca/faixas/projeto-celular.svg">
  <img src="docs/assets/marca/faixas/projeto.svg" width="840" alt="Documentação: Projeto. Voltar ao índice">
</picture></a>

# Histórico de mudanças

Cada plataforma tem sua própria versão; veja
[Versionamento e distribuição](docs/engenharia/distribuicao.md#versionamento).
As versões anteriores à 1.0.1 pertencem ao histórico do repositório original;
a linha principal atual começou com a importação da base consolidada.

<p align="center"><picture><source media="(max-width: 600px)" srcset="docs/assets/marca/faixas/divisor-celular.svg"><img src="docs/assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Android 1.4.1 (27) — 2026-12-31

### Correções

- Alguns formatos do YouTube tinham sumido na 1.4.0, por causa de um componente
  do motor em versão antiga.
- Quando a plataforma recusa o arquivo no meio do caminho, o app pede um endereço
  novo e tenta mais duas vezes.
- Legendas a que o autor deu um nome agora vêm junto com o vídeo.

<p align="center"><picture><source media="(max-width: 600px)" srcset="docs/assets/marca/faixas/divisor-celular.svg"><img src="docs/assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Computador 1.3.0 — 2026-12-31

### Destaques

- Interface nova. A mídia aberta fica à esquerda e a biblioteca, à direita, com
  coleções, áudios e vídeos nessa ordem. As cores e a fonte são as mesmas do
  Android.
- Janela própria, sem abas nem barra de endereço, quando o navegador padrão é o
  Chrome, o Edge, o Brave ou outro da mesma família. Com o Firefox, continua
  numa aba. Dá para mudar em **Configurações → Programa**.

**Downloads**

- Eles aparecem no painel vermelho, embaixo das plataformas, com capa,
  progresso, velocidade e tempo restante. Até três ao mesmo tempo, dois por
  plataforma.
- Se a internet cair ou a plataforma limitar ou recusar o pedido, o download
  espera e tenta de novo sozinho.
- Vários links colados de uma vez, até 30.
- Aviso quando o link já está na biblioteca, com o formato que você tem.
- O trecho é marcado numa fita com as cenas do vídeo.
- Legendas nos vídeos do YouTube, quando o autor publicou: em português, no
  idioma do vídeo e em inglês.
- **Qualidade** e **Salvar em**, no pé do painel vermelho, abrem cada um a própria
  escolha. A qualidade padrão também está em Configurações.

**Player**

- Cenas do vídeo ou desenho do som da música, janela flutuante, tela cheia e
  velocidade. A fila aparece inteira embaixo.
- Os vídeos e os áudios longos continuam de onde você parou.
- As músicas tocam até o fim da lista, com ordem aleatória e repetição.
- Dentro de uma coleção, os vídeos tocam em sequência, e a ordem é a da playlist.

**Biblioteca**

- Filtro por plataforma, que muda também os totais. **Vídeos** abre em grade, e
  as músicas viram uma lista numerada.
- Dá para editar o nome e o artista de um arquivo, ou o artista de vários de uma
  vez. O arquivo na pasta continua com o nome antigo.
- A janela de escolher arquivos para uma coleção tem capas, filtros e seleção com
  Shift.
- Antes do primeiro download, a tela já tem as coleções, os áudios e os vídeos no
  lugar, com cartões que mostram o que dá para fazer. Cada parte troca os
  cartões pelos seus arquivos quando chega o primeiro.
- A busca ignora acentos e aceita palavras fora de ordem.
- Prévia sem som ao passar o ponteiro sobre um vídeo.
- As capas ficam guardadas no computador e aparecem sem internet.

### Correções

- O yt-dlp passa à versão 2026.12.12, que acompanha as mudanças do YouTube.
- O que falhou ou foi cancelado fica em **Não concluídos**.
- Quando vários arquivos saem da pasta de downloads, aparece um aviso só, com
  **Procurar arquivos**.
- <kbd>Ctrl</kbd>+<kbd>Z</kbd> desfaz a exclusão logo depois de confirmar.
- Filmes em tela larga mostram a qualidade pelo nome conhecido, como 1080p em
  vez de 804p.

### Ao atualizar da 1.2.0

- A biblioteca, as coleções, a fila e as configurações são mantidas. Não é
  preciso aceitar os termos de novo.
- O banco passa ao schema 10 na primeira abertura. A 1.2.0 não abre o banco
  atualizado.
- O backup da biblioteca leva os nomes editados. Os backups antigos continuam
  valendo, mas a 1.2.0 não restaura os novos.
- As capas do que você já baixou são buscadas na primeira vez que aparecem.

<p align="center"><picture><source media="(max-width: 600px)" srcset="docs/assets/marca/faixas/divisor-celular.svg"><img src="docs/assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Android 1.4.0 (26) — 2026-12-22

### Destaques

- Visual novo. **Consultar** e **Downloads** agora são uma aba só, **Baixar**.
- Player de vídeo no próprio app, com legendas do YouTube, velocidade e janela
  flutuante. O vídeo continua de onde você parou. O menu ainda tem **Abrir em
  outro app**.
- Até três downloads ao mesmo tempo, dois por site. Se a internet cair ou o
  site limitar os downloads, o app espera e tenta de novo.
- Músicas com artista, capa e letra. O player tem timer para dormir,
  velocidade e acesso ao equalizador do celular. A fila fica salva quando o
  app fecha.
- Favoritas, mais tocadas e artistas na Biblioteca. Dá para editar o nome e o
  artista de cada mídia.
- Links pelo menu **Compartilhar**, widget de música, Android Auto e comando
  de voz.

### Correções

- Depois do download, a capa não é mais trocada por um quadro preto do vídeo.
- Vídeos do Instagram, TikTok, Facebook e X usam a legenda ou o nome do perfil
  como título.
- Nomes de arquivo sem `_` no lugar de dois-pontos, aspas e barras.
- A busca ignora acentos e aceita palavras fora de ordem.
- Na ordem aleatória, a fila mostra as músicas na ordem em que vão tocar.
- Erro ao salvar um vídeo quando outro programa tinha apagado um arquivo de
  mesmo nome.
- A fonte grande do Android não quebra mais as telas. No celular, o app fica
  só na vertical.
- O backup inclui favoritas e letras. Backups antigos ainda funcionam.
- APK menor, de 44 MB para 36 MB.

### Ao atualizar da 1.3.0

- A biblioteca, as coleções, a fila e as configurações são mantidas. Não é
  preciso aceitar os termos de novo.
- **Volume igual entre as músicas** vem ligado e abaixa as faixas mais altas.
  Para desligar, vá em **Configurações → Música**.
- As capas antigas são atualizadas aos poucos, até 60 por vez que o app abre.
- O que foi baixado até a 1.3.0 aparece sem artista. Para preencher, use
  **Configurações → Biblioteca → Completar os artistas**. O app consulta o
  YouTube vídeo por vídeo.

<p align="center"><picture><source media="(max-width: 600px)" srcset="docs/assets/marca/faixas/divisor-celular.svg"><img src="docs/assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Computador 1.2.0 — 2026-12-21

### Destaques

- Vídeos em até 2160p, conforme a origem. As opções em VP9 e AV1 são
  identificadas e avisam que podem não abrir em outros programas; o H.264
  continua sendo a sugestão padrão.
- Áudio em M4A, com a faixa AAC da origem sem conversão, também em
  playlists e trechos.
- Links de compartilhamento oficiais do Facebook (`fb.watch`, `/share/r` e
  `/share/v`), do Instagram (`/share/`) e do TikTok (`/t/`).
- **Transferir biblioteca para esta pasta** leva os arquivos já baixados
  para a pasta atual, e **Procurar arquivos movidos** refaz os vínculos de
  pastas movidas para dentro dela. As duas mostram uma prévia.
- **Backup da biblioteca** exporta e restaura títulos, playlists e coleções,
  sem as mídias. A restauração só acrescenta o que falta.
- A reprodução contínua segue a busca, a origem e a ordem exibidas, e o
  Voltar do navegador fecha o grupo aberto sem perder a posição.

### Correções

- No TikTok, o MP3 usa o áudio do próprio vídeo, e não a música associada
  ao post.
- Vídeos do Instagram que não informam o codec de áudio e Reels sem áudio
  passam a ser oferecidos.
- Links `/share/` do Instagram deixam de ser confundidos com o endereço de
  outra publicação.
- O download confere o endereço final da mídia antes de transferir, e a
  verificação de espaço considera o tamanho do MP3.
- Cancelar uma consulta também interrompe a busca no servidor local, e não
  só a espera da tela.

### Compatibilidade

- O banco passa ao schema 9 na primeira abertura, com fila, biblioteca e
  grupos preservados. A 1.1.0 recusa esse banco sem alterá-lo: para voltar
  a ela, guarde antes uma cópia da pasta de dados.
- Tarefas da fila e o formato padrão salvos na 1.1.0 continuam em H.264.

<p align="center"><picture><source media="(max-width: 600px)" srcset="docs/assets/marca/faixas/divisor-celular.svg"><img src="docs/assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Android 1.3.0 (25) — 2026-12-20

- Vídeos podem chegar a 2160p conforme a origem e o aparelho. A opção
  M4A preserva a faixa AAC original, quando disponível.
- Até 1080p, o VP9 é oferecido quando supera a maior qualidade H.264
  disponível e o aparelho é compatível. Na mesma qualidade, o H.264
  continua preferido. Vale também para o MP4 que já traz VP9 e AAC
  juntos, como no Facebook.
- **Qualidade de vídeo**, em Configurações, define a resolução sugerida:
  **Maior compatibilidade (padrão)** prefere H.264 até 1080p; **Maior
  qualidade** prefere a maior resolução compatível com o aparelho. A consulta
  avisa quando o formato escolhido pode não abrir em outros aplicativos.
- No TikTok, MP3 e M4A usam o áudio do próprio vídeo, e não a música
  associada ao post.
- Vídeos do Instagram que não informam o codec de áudio e GIFs do X
  passam a ser oferecidos após a inspeção do arquivo. O contêiner dos
  GIFs que o Android não consegue ler é refeito sem recodificar o vídeo.
- Reels que o Instagram entrega sem áudio passam a ser oferecidos como
  vídeo "sem áudio".
- A fila pode baixar o próximo item enquanto termina de preparar o
  anterior. A publicação mantém a ordem dos pedidos.
- O app prepara o extrator ao reconhecer o endereço e pode aproveitar
  a consulta recente de um vídeo do YouTube ao iniciar o download.
- Ao salvar a biblioteca, o app reaproveita os dados já codificados
  das mídias que permaneceram iguais.
- Com a fonte do Android ampliada, as opções **Vídeo inteiro** e
  **Áudio inteiro** não perdem mais parte do texto.

<p align="center"><picture><source media="(max-width: 600px)" srcset="docs/assets/marca/faixas/divisor-celular.svg"><img src="docs/assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Android 1.2.0 (24) — 2026-12-18

- A importação distingue registros novos de vínculos a restaurar. A
  recuperação de arquivos movidos mantém os dados e agrupamentos quando
  há correspondência única pelo conteúdo; pendências aparecem antes das
  mídias já registradas. O resumo omite categorias vazias.
- A busca encontra mídias pelo título e apresenta os agrupamentos
  correspondentes à parte. Um único botão reproduz os áudios filtrados.
- O retorno das abas leva a Consultar; a Biblioteca conserva a busca,
  os filtros e a posição ao sair de uma coleção.

<p align="center"><picture><source media="(max-width: 600px)" srcset="docs/assets/marca/faixas/divisor-celular.svg"><img src="docs/assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Computador 1.1.0 — 2026-12-10

- Até uma consulta automática de atualização por execução do servidor local.
- O diálogo automático abre após a confirmação de uma nova versão, e as
  verificações simultâneas compartilham a consulta em andamento.
- Termos de uso e política de privacidade na versão 1.2.

<p align="center"><picture><source media="(max-width: 600px)" srcset="docs/assets/marca/faixas/divisor-celular.svg"><img src="docs/assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Android 1.1.0 (23) — 2026-12-10

### Destaques

- Importação de mídias por pasta, com opção de agrupar por subpastas, e
  exportação da biblioteca com arquivos e registros substituem o backup
  automático, que foi removido.
- Consulta com layout adaptável para as cinco plataformas e ajustes de
  hierarquia visual e espaçamento. Biblioteca com rolagem refinada e opção
  de recolher grupos de áudio e vídeo.
- A Biblioteca distingue **Remover vínculo da biblioteca** de
  **Excluir arquivo**.
- O cancelamento do download também funciona durante a preparação.
- Consulta automática de versão limitada a uma tentativa por sessão de abertura.

<p align="center"><picture><source media="(max-width: 600px)" srcset="docs/assets/marca/faixas/divisor-celular.svg"><img src="docs/assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Computador e Android 1.0.1 (22) — 2026-12-10

Primeira publicação da nova base. A alteração de
estrutura preserva o comportamento e o formato de dados esperados. Confira
[o estado da homologação](docs/engenharia/testes.md).

- O aplicativo do computador passou para `desktop/` (`desktop/src/mediaflow/` e
  `desktop/tests/`); `pyproject.toml` continua na raiz, e o pacote, o comando
  `mediaflow` e a instalação por `pip install -e .` não mudaram.
- Código Kotlin do Android agrupado em subpacotes por área; os componentes
  declarados no manifesto mantêm os nomes.
- Remoção de código sem uso e ajustes de organização interna.
- O workflow de candidato desktop permite uma primeira publicação sem
  release base, com validação de instalação limpa e remoção em Linux.
- Documentação revisada, com botões de download e acesso direto aos guias no README.

<p align="center"><picture><source media="(max-width: 600px)" srcset="docs/assets/marca/faixas/divisor-celular.svg"><img src="docs/assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Android 1.0.0 (21) — 2026-12-08

### Destaques

- Agrupamentos de playlists, coleções manuais e reprodução contínua de áudio.
- Reaproveitamento de consultas e refinamento do primeiro acesso, do player e
  da confirmação de playlists em telas pequenas e com fontes ampliadas.
- Recuperação de publicações interrompidas, preservação dos arquivos e
  retomada da fila após nova autorização da pasta de downloads.
- Notificações independentes por mídia e por grupo, sem colisão de ações.
- Backup portátil dos registros, recuperação com conferência de conteúdo e
  busca de mídias existentes sem manifesto, sem mover os originais.
- Reprodução de áudio respeitando filtros, correção de comandos tardios do
  controlador e solicitação automática de notificações uma única vez.
- Proteção contra pedidos equivalentes na fila, cancelamento de chamadas HTTP
  bloqueadas e recuperação após encerramento do processo.
- Identificação automática da origem ao colar e suporte a links de
  compartilhamento oficiais do Facebook, Instagram e TikTok.

### Manutenção

- Testes de transferência HTTPS e isolamento das cinco origens, de publicação
  local, de recuperação e de compatibilidade com páginas de 16 KB.
- Conferência de licenças, binários e fontes do motor no empacotamento.
- Atualização do Guava para 33.7.2-android (CVE-2026-102554).

A distribuição anterior do Android 1.0.0 incluiu APK assinado, fontes do motor e SHA-256. O acesso depende da disponibilidade pública de cada origem; não há contorno de login.

<p align="center"><picture><source media="(max-width: 600px)" srcset="docs/assets/marca/faixas/divisor-celular.svg"><img src="docs/assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Computador 1.0.0 — 2026-12-06

### Destaques

- Biblioteca com agrupamentos de playlists, coleções manuais e reprodução
  contínua de áudio por grupo ou em toda a biblioteca.
- Identificação automática da origem, cancelamento de consultas e seleção
  de outros formatos.
- Player não modal, com minimização, troca de mídia e recuperação de erros.
- Fila e playlists com progresso por itens, cancelamento e repetição.
- Aviso de versão não bloqueante, com verificação manual e lembrete
  de instalação ainda não confirmada.

### Correções

- Proteção contra pedidos duplicados, respostas atrasadas, conflitos
  entre abas e exclusões acidentais; recibos transacionais de downloads.
- Seleção limitada ao contexto da biblioteca, confirmação de exclusões
  coletivas, indicação de arquivos indisponíveis e distinção entre
  recortes e arquivos completos.
- Foco imediato no botão Desfazer, prazo independente para cada exclusão
  e prioridade à paginação manual sobre a atualização periódica.
- Contagem de itens de playlists, recuperação de falhas de armazenamento
  e indicação de fila desatualizada.
- Verificação automática de versão limitada a uma tentativa por 24 horas,
  inclusive após falhas.
- Atualização Windows com preparação separada, recuperação e preservação
  da instalação anterior e dos dados.

### Manutenção

- Instalador Windows único com nome compatível com o atualizador anterior.
- Separação dos componentes da interface web e Android.
- CI com testes de navegador e análise estática; pipeline de geração e
  homologação dos quatro pacotes desktop.
- Avisos de licença NSIS e certifi; retirada de pip e ensurepip do runtime
  Linux e conferência da identidade do código entre os pacotes.
- Revisão dos guias de instalação, uso e desenvolvimento.

A distribuição anterior do computador 1.0.0 incluiu quatro instaladores,
fontes correspondentes e SHA-256. Os pacotes desktop não têm assinatura
digital. Consulte os [ensaios históricos do Windows 10 e 11](docs/engenharia/testes.md#computador-100)
para distinguir os instaladores publicados dos candidatos ensaiados.

<p align="center"><picture><source media="(max-width: 600px)" srcset="docs/assets/marca/faixas/divisor-celular.svg"><img src="docs/assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Computador 0.8.2 — 2026-12-04

### Linux

- As lojas de programas, como a do Fedora, mostram o MediaFlow com o nome, o
  ícone, a descrição e o botão **Abrir** depois de instalar. Antes aparecia
  "mediaflow", com um ícone genérico e sem **Abrir**.

O pacote Windows acompanha a versão 0.8.2, sem mudança funcional específica.
O Android permanece na 0.8.1 (20).

<p align="center"><picture><source media="(max-width: 600px)" srcset="docs/assets/marca/faixas/divisor-celular.svg"><img src="docs/assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Computador 0.8.1 e Android 0.8.1 (20) — 2026-12-04

Primeiras releases do repositório original no GitHub.

### Nas duas plataformas

- Consulta e download de YouTube (vídeos, Shorts e playlists), Instagram,
  TikTok, Facebook e X, em MP4 (H.264 com AAC) ou MP3 de 320 kbps.
- Recorte de um trecho, feito no próprio dispositivo.
- Playlists com seleção de vídeos, qualidade máxima e repetição só das
  falhas.
- Fila sequencial com progresso, cancelamento e nova tentativa, dividida em
  **Em andamento**, **Na fila**, **Playlists** e **Com problema**.
- Biblioteca com busca, filtros por tipo e origem, ordem, seleção de vários
  itens e **Desfazer** ao excluir.
- Escolha da pasta de downloads, tema claro e escuro.
- Aviso de versão nova, com novidades, adiar e ignorar. Pode ser desativado, e
  nada é instalado sozinho.
- Termos com aceite local, **Sobre**, licenças e relato de problemas pelo
  GitHub. Sem anúncios, contas ou telemetria.

### Computador

- Pacotes para Windows 10 (1809) e 11 x64, e para Linux x86_64 (AppImage,
  RPM e DEB), com todo o motor incluído.
- Player integrado, lista ou grade, e colar ou arrastar um link para
  consultar.
- Erros e falhas em cartões, com o motivo e o próximo passo.
- O download concluído sai da fila sozinho. Um link que falha duas vezes
  oferece a remoção e, na terceira em 24 horas, sai sozinho. Falhas de
  internet, de limite temporário da origem, de disco ou do próprio programa
  não contam.
- Ao abrir uma versão nova, o lançador tenta encerrar a anterior se não houver download ativo.
- **Encerrar o MediaFlow**, em Configurações e, no Windows, no ícone perto do
  relógio. Fechar o navegador não para o programa.
- Tratamento de interrupções, registros danificados e destino desconectado,
  com avisos e possibilidade de nova tentativa.
- Aviso em navegadores antigos demais para a interface.

### Android

- Android 8.0 ou mais recente, `arm64-v8a` e `x86_64`.
- Player de áudio com fila, miniplayer e controles do sistema.
- Links HTTPS diretos e exportação de cópias.
- Serviço de downloads em primeiro plano, inclusive com tela apagada,
  sujeito às restrições do Android.
- APKs de teste com outra assinatura não são atualizados pelo APK oficial.
  Exporte os arquivos que deseja manter antes de desinstalar.
