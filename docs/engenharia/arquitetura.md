<a href="../../README.md#engenharia"><picture>
  <source media="(max-width: 600px)" srcset="../assets/marca/faixas/engenharia-celular.svg">
  <img src="../assets/marca/faixas/engenharia.svg" width="840" alt="Documentação: Engenharia. Voltar ao índice">
</picture></a>

# Arquitetura

A consulta e a transferência usam a rede. A fila, o processamento e a
biblioteca ficam no dispositivo.

| Assunto | Neste guia |
| --- | --- |
| Visão geral | [Seguir uma tarefa](#visão-geral) · [Decisões](#decisões-vigentes) · [Componentes](#componentes-atuais) |
| Computador | [Contratos](#contratos-e-invariantes) · [Banco de dados](#persistência-sqlite-schema-10) · [Execução](#execução-e-supervisão) · [Integração web](#integração-web) |
| Aplicativos | [Aceite e apresentação](#aceite-e-apresentação-inicial) · [Produto local](#produto-local) · [Android](#android) |
| Referência | [Origens e formatos](#origens-extração-e-playlists) · [Segurança](#segurança) · [Limites](#limites-conhecidos-e-critérios-de-engenharia) |

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Visão geral

<p align="center">
  <a href="../assets/ilustracoes/arquitetura-fluxo.svg"><img src="../assets/ilustracoes/arquitetura-fluxo.svg" width="660" alt="Da consulta à biblioteca: escolha do formato, fila local, transferência e preparo, publicação. Falhas ou interrupções podem permitir uma nova tentativa."></a>
</p>

Cada consulta identifica a mídia e [lista os formatos](#origens-extração-e-playlists).
A fila guarda a escolha e o trecho. Depois de processado e conferido, o
arquivo é publicado na Biblioteca.

- **Desktop.** FastAPI atende a janela no navegador. O supervisor
  reserva a tarefa no SQLite e acompanha o worker por
  [grupo de processos no Linux](#execução-no-linux) ou
  [Job Object no Windows](#execução-no-windows).
- **Android.** Compose observa os registros da Biblioteca. O
  [serviço de fila](#ciclo-de-uma-tarefa) processa a saída e pode aguardar
  até que a [pasta autorizada](#política-de-downloads-e-autorizações)
  volte a ficar disponível. A reprodução usa um serviço próprio.

<details>
<summary><strong>Mapa dos componentes por plataforma</strong></summary>

<img src="../assets/ilustracoes/arquitetura-componentes.svg" width="860" alt="API local, supervisor e SQLite no desktop; Compose, serviços e registros locais no Android">

</details>

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Decisões vigentes

- **Interface local.** Um monólito modular em Python/FastAPI atende HTML,
  CSS e JavaScript nativos. A fila usa REST e polling.
- **Execução isolada.** Um worker por download mantém o cancelamento restrito
  à árvore de processos daquela tarefa. Entidades e eventos imutáveis
  registram as transições, e o desktop persiste a fila com `sqlite3`.
- **Mídia validada antes da publicação.** O motor trabalha com MP4
  em H.264, VP9 ou AV1 com AAC, MP3 a 320 kbps e M4A com a faixa AAC da
  origem, conforme o que cada uma oferece. O recorte reaproveita
  a mídia já baixada e preserva a codificação. O MP4 pode começar no
  quadro-chave anterior e a validação de duração admite tolerância.

As receitas, os pacotes e a publicação estão em [Preparar uma versão](distribuicao.md).

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Componentes atuais

O lançador abre a sessão local. A API valida os pedidos, o supervisor
controla a fila e o motor prepara a mídia.

<details>
<summary><strong>Referência de arquivos do desktop</strong></summary>

| Componente em `desktop/src/mediaflow/` | Responsabilidade |
| --- | --- |
| `__main__.py` | Comando `mediaflow`, seleção da porta, detecção de instância e abertura da interface com sessão local. |
| `services/infraestrutura/janela.py` | Abertura em janela própria (`--app`) quando o navegador padrão é da família do Chrome; nos demais, aba. |
| `app.py` | Composição da aplicação FastAPI e ciclo de vida do runtime. |
| `desktop_windows.py` | Ícone da bandeja do Windows, abertura da interface e encerramento do servidor nas instalações gráficas. |
| `api/middleware.py`, `dependencias.py`, `representacao.py` | Proteção HTTP, dependências de rotas e representação pública das tarefas. |
| `api/rotas/pagina.py`, `sistema.py`, `atualizacao.py`, `midia.py`, `downloads.py`, `playlists.py`, `biblioteca.py` | Página e arquivos estáticos, diagnóstico, configurações, atualizações, consulta, fila, biblioteca e playlists. |
| `schemas/` | Contratos Pydantic de mídia, formatos e downloads. |
| `domain/tarefas.py`, `eventos.py` | Identidade, invariantes e estados da tarefa, trecho escolhido, eventos e agregação local de progresso. |
| `repositories/tarefas.py` | Persistência, reserva por ordem de chegada e recuperação transacional. |
| `services/motor/` | Origens em `origens.py`, consulta em `media.py`, título e autor antes da consulta completa em `previa.py`, cancelamento da consulta em `cancelamento.py`, catálogo em `formatos.py`, inspeção de codecs em `sondagem.py`, bloqueio de rede em `rede.py`, execução em `download.py`, trecho em `recorte.py`, hooks em `telemetria.py`, legendas em `legendas.py` e classificação em `falhas.py`. |
| `services/execucao/` | `supervisor.py` reserva, cancela, publica e recupera tarefas. `esperas.py` decide quantas tarefas correm juntas e quando tentar de novo. `worker.py` roda o motor em processo isolado. `runtime.py` integra o loop à API. `processos_windows.py` gerencia o bloqueio de arquivo, os Job Objects e o pipe no Windows. |
| `services/infraestrutura/` | `configuracao.py` e `arquivos.py` cuidam do destino e da resolução dos arquivos; `recuperacao.py` refaz vínculos de arquivos movidos e `transferencia.py` leva os arquivos da biblioteca à pasta atual; `backup.py` exporta e restaura a biblioteca. `capas.py` guarda as capas, `legendas.py`, as legendas e `ondas.py`, o desenho do som das músicas. `prontidao.py` fornece diagnósticos e avisos. `registro.py` mantém o log. `atualizacao.py` consulta as versões publicadas e guarda a decisão da pessoa em `atualizacao.json`. `privado.py`, `privado_windows.py` e `sessao.py` protegem os dados e o acesso local. |
| `static/` | HTML, folhas CSS e módulos JavaScript nativos para origens, consulta, trecho, playlists, fila, Biblioteca, notificações, configurações e player. |

</details>

### Interface web

| Módulo em [`desktop/src/mediaflow/static/js/`](../../desktop/src/mediaflow/static/js/) | Responsabilidade |
| --- | --- |
| `downloads.js` | Estado da fila, ações, expansão de grupos e polling. |
| `fila-apresentacao.js` | Progresso, rótulos, estados e contagem dos itens de playlists. |
| `biblioteca.js` | Estado da biblioteca, filtros, seleção, ações e entrada de histórico dos grupos. |
| `recuperacao.js` | Prévia e confirmação da recuperação de arquivos movidos. |
| `transferencia.js` | Prévia, confirmação, andamento e resultado da transferência da biblioteca. |
| `backup.js` | Exportação do backup da biblioteca e prévia, confirmação e resultado da restauração. |
| `biblioteca-item.js`, `biblioteca-grupos.js` | Cartões, linhas e menus dos arquivos e das coleções. |
| `mesa.js` | Metade esquerda da janela: qual assunto está nela, a cor tirada da capa e a largura escolhida. |
| `media.js`, `playlist.js`, `varios-links.js` | Consulta de um link, de uma playlist e de vários links colados juntos. |
| `formatos.js`, `trecho.js` | Escala de qualidade, preferência salva e limites do trecho. |
| `player.js`, `seguintes.js`, `sorteio.js`, `contagem.js`, `legendas.js`, `retomada.js` | Reprodução, a fila, ordem aleatória, legendas, espera entre dois vídeos e ponto em que cada mídia parou. |
| `detalhes.js` | Dados e ações do arquivo escolhido. |
| `fita.js`, `onda.js`, `previa.js` | Quadros do vídeo, desenho do som e prévia sem som na capa. |
| `miniatura.js`, `tarja.js`, `tom.js` | Capas, com o corte das faixas pretas e a cor de fundo. |
| `lista-longa.js`, `lista.js` | Listas que desenham só as linhas à vista, com qualquer número de itens, e as listas de escolha dos seletores. |
| `escolher-arquivos.js` | Janela de escolher os arquivos de uma coleção, com filtros e seleção. |
| `rolagem.js`, `movimento.js` | Rolagem da biblioteca e transições. |

A biblioteca não depende do controlador de downloads: cada um mantém seu estado e suas
operações, e a renderização fica nos módulos de apresentação.

#### As duas metades da janela

A biblioteca fica à direita. A esquerda, chamada de mesa no código, mostra um
assunto por vez, nesta ordem de prioridade:

1. a mídia tocando
2. o arquivo escolhido na biblioteca
3. o link consultado
4. a coleção aberta

Se outro assunto entra durante a reprodução, o player vira uma barra embaixo. Com
menos de 1000 px de largura, as metades ficam uma sobre a outra e a página inteira
rola.

#### O que fica no navegador

O `localStorage` guarda o tema, o volume, a plataforma, a qualidade padrão, a ordem
e o modo da lista, a largura da mesa e o ponto em que cada mídia parou (até 400).
Perder esses dados não afeta a biblioteca.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Contratos e invariantes

A tarefa começa com UUID próprio e horários em UTC. O estado mostra o que
a fila ainda pode fazer com ela.

| Situação | Transição |
| --- | --- |
| Execução normal | `pendente` → `preparando` → `baixando` → `processando` → `concluido` |
| Cancelamento ativo | `cancelando` até o supervisor confirmar a saída do processo |
| Encerramento sem sucesso | `falhou`, `cancelado` ou `interrompido` |

#### Nova tentativa

Uma transação arquiva a tarefa original, se ainda estiver na mesma revisão, e insere
outra, pendente.

- Só falhas, cancelamentos e interrupções ainda não arquivados podem ser repetidos.
- A nova tarefa conserva URL, formato, título, miniatura e duração.
- O arquivamento preserva a original no histórico e evita pedidos duplicados,
  inclusive concorrentes.

#### Saída do worker

O motor aceita o identificador da tarefa e um callback opcional. Com UUID, a saída
fica em `<destino>/<uuid em hex>/media.mp4` ou `.mp3`/`.m4a` na área temporária. O
supervisor publica com um nome seguro derivado do título e preserva diretórios finais
existentes.

#### Eventos de execução

Cada execução numera os eventos de preparação, transferência e processamento e
registra horários em UTC. O supervisor valida sequência, identidade e transições e
confirma o resultado, inclusive se o cancelamento foi efetivado.

> [!NOTE]
> **Progresso mede a transferência.** O cálculo usa os bytes dos fluxos previstos.
> O indicador fica indeterminado se o tamanho é desconhecido ou foi ultrapassado.
> Uma estimativa revista pode reduzir o percentual. Mesmo em 100%, ainda podem
> faltar processamento e validação. O tempo estimado cobre apenas a transferência.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Persistência SQLite (schema 10)

### Schema e migrações

O repositório recebe um caminho local de banco em disco. A inicialização
cria o schema de forma transacional e idempotente, com application_id e
user_version. Versões não suportadas e bancos alheios são rejeitados.
A sequência de versões:

| Schema | Acrescenta |
| --- | --- |
| 2 | Título e miniatura opcionais para apresentação |
| 3 | Indicador de arquivamento de concluídos, independente da máquina de estados |
| 4 | Duração da mídia em segundos, opcional para registros legados |
| 5 | Tabela `grupos` (playlists) e, nas tarefas, `grupo_id`, `posicao` e `formato_efetivo` |
| 6 (0.4.0) | `trecho_inicio` e `trecho_fim` (segundos inteiros), com restrições no próprio SQLite: os dois juntos ou nenhum, início ≥ 0, fim depois do início e até 99:59:59 |
| 7 | Somente a tabela de recibos de criação (`operacoes`) |
| 8 | Grupos manuais e ajustes de organização da biblioteca, independentes dos lotes de download |
| 9 | Nenhuma tabela nova. O número marca que `formato_id` pode trazer VP9, AV1 e M4A |
| 10 (1.3.0) | `nome` e `artista` editados na biblioteca, os dois juntos ou nenhum. Sai o índice único que permitia uma só tarefa ativa |

A criação inicial produz o schema 10 e as migrações de 1 a 10, uma a uma, são
transacionais.

- **Schema 9.** Versões até a 1.1.0 validam o formato ao ler cada linha, e uma única
  tarefa em M4A interromperia a listagem. Com o schema 9, elas recusam o banco sem
  alterá-lo.
- **Nome da mídia.** `titulo` guarda sempre o nome que veio da origem. Ele dá nome ao
  arquivo no disco, e é por ele que a recuperação e o backup reconhecem a mídia. A
  edição fica em `nome` e `artista`, e apagar os dois volta ao nome da origem.

> [!WARNING]
> Bancos atualizados não devem ser abertos por versões anteriores. Preserve uma cópia
> antes de instalar caso precise retornar à versão antiga.

### Idempotência de criação (computador)

Os POSTs de downloads e playlists aceitam o cabeçalho opcional
`Idempotency-Key` (UUID v4). Um `BEGIN IMMEDIATE` grava a tarefa ou o
lote junto do recibo. O recibo guarda chave, tipo, SHA-256 do corpo
validado, identificadores e contagens. Títulos e URLs ficam na tarefa.

#### Reenvio do pedido

| Condição | Resultado |
| --- | --- |
| Mesma chave, tipo e corpo | Recupera a identidade do resultado, com os estados atuais. Uma playlist com zero itens novos também tem recibo. |
| Mesma chave, tipo ou corpo diferente | `409` |
| Tarefa correspondente já excluída | `410`. A tarefa continua excluída. |
| Chave diferente ou cabeçalho ausente | Segue o fluxo de criação. |
| Chave inválida | `400`. |

#### O que o navegador guarda

- **No servidor.** Os recibos persistem após reiniciar, sem expiração automática.
- **Na aba.** A interface guarda em memória até 100 chaves por tipo para pedidos sem
  confirmação. O reenvio do mesmo corpo reutiliza a chave nessa aba, e pedidos
  simultâneos com esse corpo compartilham a requisição em andamento.
- **Sem resposta.** Uma resposta perdida ou um tempo limite não permite concluir que o
  servidor deixou de criar a tarefa. Não há reenvio automático.

> [!NOTE]
> Recarregar ou fechar a página perde a associação com a chave; abas
> distintas não coordenam suas chaves. Confira a fila antes de repetir
> um pedido de resultado incerto nessas situações.

<details>
<summary><strong>Sequência observada no teste de idempotência</strong></summary>

<a href="../assets/ilustracoes/idempotencia-desktop.svg"><img src="../assets/ilustracoes/idempotencia-desktop.svg" width="640" alt="O teste cria A, recupera A com a mesma chave, recebe 409 com outro corpo e 400 com chave inválida, recupera A ao reabrir, exclui A, recebe 410 e cria B com outra chave."></a>

Sequência de respostas registrada na execução de
[`test_download_idempotente_reabre_e_nao_recria_excluido`](../../desktop/tests/integration/test_downloads_api.py).
O ensaio usa dados controlados. A e B representam UUIDs distintos; os destaques
animados mostram a ordem, não a latência da API. O diagrama permanece legível
com movimento reduzido.

</details>

### Trecho

Um trecho do início ao fim é tratado como mídia inteira. Os demais
pedidos passam por validação, corte e publicação.

1. **Validar e reservar.** `CriarDownload` valida o pedido. Desde a 0.4.0, o
   repositório guarda os dois tempos. O worker lê o argumento de trecho (`150-540` ou
   `-`) por `Trecho.do_argumento`.
2. **Baixar.** `executar_download` baixa o inteiro na área de trabalho e chama
   `verificar_arquivo`.
3. **Conferir a duração.** `recorte.recortar` lê a duração real pelo FFprobe e rejeita
   trechos fora dela, com tolerância de 1 s para arredondamento.
4. **Cortar.** O FFmpeg usa `-ss` antes da entrada e `-c copy`.
5. **Publicar.** Depois de conferir formato e duração do recorte, o motor troca o
   inteiro por ele com `os.replace`. A publicação inclui o sufixo do intervalo gerado
   por `nome_saida`.

Para MP4, o corte aplica `-avoid_negative_ts make_zero` e `+faststart`. No M4A,
`make_zero` fica de fora. Ele perderia a marca do preenchimento inicial do AAC, que
viraria silêncio.

O IPC usa os códigos `trecho`, `recorte` ou `disco` para as falhas dessa etapa.
Após uma interrupção, a recuperação limpa a área de trabalho e a próxima
tentativa baixa a mídia de novo.

### Conexões, reserva e recuperação

#### Operação

A conexão dura uma operação. Escritas usam `BEGIN IMMEDIATE`, `COMMIT` e rollback em
caso de erro. Cada transição incrementa `versao`, que começa em zero. Atualizações
condicionais rejeitam revisões obsoletas e usam a máquina de estados da entidade.

#### Reserva

- A pendente mais antiga vira `preparando` atomicamente. Empates seguem a ordem de
  inserção.
- A mesma transação conta as ativas, inclusive as que estão `cancelando`, e recusa a
  quarta.
- As regras por origem ficam no [supervisor](#downloads-simultâneos-e-nova-tentativa).

#### Recuperação

A operação idempotente marca tarefas `preparando`, `baixando`, `processando` e
`cancelando` como `interrompido`. Cabe ao [supervisor](#execução-e-supervisão) garantir
exclusividade, conferir processos e reconciliar os arquivos. Downloads parciais são
descartados quando a área de trabalho é reconhecida.

### Fila, biblioteca e paginação

As APIs paginadas aceitam até 100 registros por página. A fila e a
Biblioteca têm ritmos e consultas próprios.

#### Fila

<details>
<summary><strong>Leitura com a aba visível</strong></summary>

A aba consulta `GET /api/fila/secoes` a cada segundo.

- Em andamento, na fila, playlists e não concluídos têm totais lidos na mesma
  transação.
- Os limites `fila`, `problemas` e `playlist` chegam a 1.000.
- As tarefas de um grupo vêm apenas quando ele está em `abertas`.
- `paradas` traz as origens em espera que têm tarefas na fila, com o motivo e a hora.
- A rota `GET /api/fila` pagina por ordem de chegada.

</details>

<details>
<summary><strong>Leitura com a aba oculta</strong></summary>

A consulta passa a cada 5 s apenas com download ativo e notificações autorizadas.
`GET /api/atividade` alimenta as notificações. Concluídos saem da fila na interface
após 5 s e da resposta após 10 s, com o histórico preservado.

</details>

<details>
<summary><strong>Lugar na janela</strong></summary>

A fila é a mesa sem mídia (`#mesa-vazia`), e não parte da biblioteca. Ela rola por
dentro, e o m ocupa o que sobrar. Com outro assunto na mesa, `#abrir-fila` libera a mesa
e traz a fila de volta.

</details>

<details>
<summary><strong>Aviso de falha e contador de repetições</strong></summary>

`falhas_recentes` inclui os últimos 15 s até de playlists recolhidas. `mensagens.js`
avisa uma vez por falha.

O contador das últimas 24 h considera o mesmo URL canônico, formato e trecho.

- Um sucesso zera a contagem.
- Na segunda falha contabilizada, a interface oferece a retirada.
- Da terceira em diante, a fila arquiva o item.
- Rede, limite temporário, disco e motor ficam fora desse contador.

</details>

<details>
<summary><strong>Limpar, repetir e desfazer</strong></summary>

- `problemas_apos` oculta problemas no prazo de **Desfazer**.
- Ao fim do prazo, `POST /api/fila/problemas/remover` arquiva apenas os encerrados até
  `ate`.
- `POST /api/fila/problemas/repetir` cria novas tentativas de falhas e interrupções fora
  de playlists.
- Arquivar preserva a mídia e pode ser desfeito para itens concluídos.

</details>

#### Biblioteca

**Lista e busca**

<details>
<summary><strong>Leitura</strong></summary>

A interface usa páginas de 24 concluídos. Recarrega as páginas abertas quando mudam os
totais, a identidade ou o estado da tarefa ativa, ou as contagens do grupo. A página
manual prevalece sobre o polling e respostas antigas são descartadas.

</details>

<details>
<summary><strong>Busca e ordenação</strong></summary>

`GET /api/biblioteca` aceita três parâmetros de filtro e ordem:

| Parâmetro | Valores |
| --- | --- |
| `tipo` | `video` ou `audio`, pelo prefixo do formato |
| `origem` | A plataforma |
| `ordem` | `recentes`, `nome` ou `tamanho` |

- A ordem por nome ignora caixa e acentos. A busca também, e aceita as palavras em
  qualquer ordem.
- A função SQL `mf_contem` compara cada palavra com título, nome e formato, sem o
  diretório de destino. A URL só entra na comparação das palavras com `/`.
- Total e página vêm da mesma transação. Se a página pedida passou do fim, a API devolve
  a última.

</details>

<details>
<summary><strong>Grupos e o Voltar do navegador</strong></summary>

Abrir um grupo cria uma entrada de histórico com a mesma URL (`history.pushState`).
Voltar do navegador ou o botão **Biblioteca** a consomem e fecham o grupo. Busca,
filtros, páginas abertas e rolagem voltam como estavam. Avançar reabre o grupo.

- O player não é tocado.
- Fora de um grupo, nenhuma entrada é criada e Voltar sai da página.
- Com um diálogo aberto, a vista muda só quando ele fecha.
- Recarregar dentro de um grupo abre a biblioteca.
- Grupo desfeito, excluído ou vazio troca a própria entrada por uma da biblioteca, para
  Avançar não reabri-lo.

</details>

<details>
<summary><strong>Ordem da coleção</strong></summary>

`ordem=colecao` usa a data da primeira vez em que a playlist foi baixada e a posição de
cada item nela, então a ordem não muda se os downloads terminarem trocados ou se a
playlist vier em partes. Arquivos avulsos entram pela data em que foram pedidos.

</details>

<details>
<summary><strong>Links repetidos</strong></summary>

`GET /api/biblioteca/do-link` lista os arquivos ainda no disco e os pedidos na fila do
mesmo endereço, sem consultar a origem.

</details>


**Reprodução**

<details>
<summary><strong>Reprodução contínua</strong></summary>

O botão do cabeçalho toca o recorte exibido, que são os áudios disponíveis do escopo (a
biblioteca inteira ou o grupo aberto), com a busca, a origem e a ordem da tela.

- Numa coleção só de vídeos, ou com o filtro **Vídeos** dentro dela, ele toca os vídeos.
  Fora das coleções, esse filtro esconde o botão.
- O botão do cartão toca o grupo inteiro, na ordem da tela.
- Tocar um áudio, ou um vídeo dentro de uma coleção, monta a mesma lista a partir dele.
- Áudios e vídeos nunca ficam na mesma fila.

`GET /api/biblioteca/reproducao` aceita `tipo`, `busca`, `origem` e `ordem` e usa o mesmo
filtro e as mesmas chaves de ordem da listagem.

- Nesse modo, `apos` e `proximo` são posições opacas (chave da ordem e `rowid`), que
  continuam válidas se o último item entregue for excluído.
- Sem esses parâmetros, o percurso segue por ID, com `apos` em UUID, como antes.
- Itens sem arquivo no disco ficam de fora, e uma página pode vir vazia com `proximo`.
- O player busca 100 por vez.

</details>

<details>
<summary><strong>Entre dois vídeos</strong></summary>

`contagem.js` mostra o próximo por 5 segundos. Em tela cheia, o Chromium só aceita
cliques no elemento aberto e em diálogos modais, por isso o cartão vai para um
`<dialog>`. O vídeo seguinte usa o mesmo elemento `<video>`, o que mantém abertas a tela
cheia e a janela flutuante.

</details>

<details>
<summary><strong>Ordem aleatória</strong></summary>

A fila guarda a ordem da lista em `original` e troca `faixas` por uma versão sorteada,
com a música atual em primeiro. Ligar o aleatório busca as páginas que faltam, e cada uma
que chega entra em lugares sorteados depois da atual. O botão ao lado de **Tocar tudo**
espera a lista inteira, porque a primeira música também é sorteada.

</details>

<details>
<summary><strong>Legendas</strong></summary>

O worker baixa as legendas publicadas com o mesmo yt-dlp do vídeo e só aceita endereços
`https` de `www.youtube.com`, até 1 MiB cada. O supervisor as guarda em
`legendas/<id>.<idioma>.vtt` antes de concluir a tarefa. Uma falha nelas não afeta o
vídeo.

- `GET /api/downloads/{id}/legendas` lista os idiomas.
- `/legendas/{idioma}` entrega o WebVTT, que o navegador desenha.
- A transferência da biblioteca não mexe nelas, e o backup não as leva.

</details>

<details>
<summary><strong>Capas e desenho do som</strong></summary>

- **Capas.** `GET /api/downloads/{id}/capa` entrega a imagem guardada em `capas/`. Na
  primeira vez, busca a miniatura só nos domínios de imagem da origem, inclusive nos
  redirecionamentos, com limite de 8 MiB e o tipo conferido pelo conteúdo. Sem ela, o
  FFmpeg tira um quadro do vídeo. Uma falha só é tentada de novo na próxima abertura do
  programa.
- **Desenho do som.** `GET /api/downloads/{id}/onda` mede o volume de 84 pedaços do áudio
  com o FFmpeg e guarda o resultado em `ondas/`. Sem ele, aparece a barra de tempo comum.

</details>


**Exclusão**

<details>
<summary><strong>Prazo para desfazer e arquivos que ficam</strong></summary>

- A interface mantém 7 s para desfazer e a API aceita até 100 IDs concluídos por chamada.
- Fechar a página desfaz ações ainda pendentes.
- O registro é apagado antes do arquivo. Um arquivo alterado por fora permanece no disco.
- Para itens indisponíveis, a confirmação avisa que só o registro sai e sugere procurar
  arquivos movidos. O aviso de arquivos não apagados não os conta.
- Com o player aberto, a fila pula os arquivos que vão sair enquanto **Desfazer** está na
  tela. Se a pessoa desfizer, eles voltam ao lugar.

</details>

### Espaço livre e reinício do supervisor

#### Espaço antes de baixar

- **API.** Recusa a criação ou repetição com `507` se faltarem os
  64 MiB de margem no destino.
- **Motor.** Antes de transferir, exige o dobro da estimativa mais a margem,
  pois as trilhas de origem e a saída coexistem. Quando o áudio sai de um vídeo
  baixado inteiro, conta o tamanho desse vídeo. Soma o que as outras
  transferências em andamento ainda vão ocupar.
- **Fila.** Outra tarefa só começa se sobrarem 300 MiB além da margem e dessa
  reserva. A que não couber junto com as outras volta para a fila e espera uma
  delas terminar.
- **Prontidão.** Avisa quando restarem menos de 2 GB, sem bloquear por esse aviso.

#### Falha no loop do supervisor

1. O [runtime](../../desktop/src/mediaflow/services/execucao/runtime.py)
   chama `abandonar()` e tenta encerrar a árvore ativa sem alterar a
   tarefa persistida. No Linux, o worker herda o bloqueio e impede a
   retomada enquanto permanecer ativo.
2. O runtime tenta criar outro supervisor, com espera exponencial de
   1 s até 60 s. Um ciclo com ao menos 60 s estáveis zera a espera.
3. O supervisor novo marca as tarefas em curso como `interrompido`
   depois de conferir o estado. Elas podem ser repetidas.

`/api/motor` informa `reiniciando` e `reinicios`. A interface mostra
**Motor reiniciando…** enquanto a API segue disponível.

### Métricas de progresso

O supervisor mantém as métricas de progresso em memória. A API consulta
o último evento, e o SQLite grava as transições protegidas por revisão.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Execução e supervisão

### Execução no Linux

O [`SupervisorDownloads`](../../desktop/src/mediaflow/services/execucao/supervisor.py)
recebe um repositório e um destino estável com suporte a hard links.
A API chama `ciclo()` em uma thread dedicada para reservar e acompanhar
tarefas. `executar_ate_ocioso()` oferece o caminho síncrono para testes.

#### Reservar e iniciar

1. Um `flock` exclusivo por banco impede supervisores concorrentes.
2. O supervisor cria a área `<destino>/.mediaflow-work/<uuid>`, grava o
   marcador da execução (banco, boot ID e grupo) com `fsync` e libera o
   worker. O worker herda o descritor do bloqueio e um pipe de controle.
3. O worker encerra o grupo se perder o pipe de controle. Os eventos
   trafegam em outro pipe, em JSON.

#### Acompanhar e parar

| Situação | O que o supervisor faz |
| --- | --- |
| Evento recebido | Confere UUID, sequência, estado e resultado. Eventos duplicados ou antigos são descartados. |
| Cancelamento | `cancelar()` registra `cancelando`, envia `SIGTERM` ao grupo e usa `SIGKILL` se necessário. `cancelado` só é registrado após a saída e a confirmação de que a árvore terminou. |
| Encerramento do app | `encerrar()` preserva as pendentes e libera o bloqueio após a saída. Se a tarefa ativa foi interrompida pelo encerramento, ela fica `interrompido` e pode ser repetida. |
| Inatividade | Após 10 minutos sem atividade, se os arquivos também não mudaram, o watchdog encerra o grupo e registra a falha. Uma pausa longa entre ciclos, como a suspensão do computador, zera a contagem. |

**Erros.** O worker percorre causa, contexto e `exc_info` do yt-dlp e transmite apenas
`CodigoFalha`. O supervisor traduz o código conhecido pela tabela de mensagens. Códigos
desconhecidos violam o protocolo. A consulta usa a mesma classificação e o texto bruto do
extrator fica fora do banco e da API.

#### Downloads simultâneos e nova tentativa

As regras ficam em
[`esperas.py`](../../desktop/src/mediaflow/services/execucao/esperas.py) e
seguem as do Android.

**Vagas.** Até três tarefas, no máximo duas da mesma origem. A vaga só abre depois que o
processo e os descendentes dele terminam.

**Falha temporária.** Antes do processamento, a tarefa volta para `pendente`. A espera é
da origem inteira, e falhas da mesma queda contam uma vez.

| Falha | Esperas |
| --- | --- |
| `rede` | De 4 s a 15 min, em sete passos |
| `limite` | De 45 s a 15 min, em quatro. Depois, a origem recebe uma tarefa por vez durante 10 min. |
| `recusa` (HTTP 403) | 5 s e 30 s. Cada tentativa consulta a origem de novo e recebe outro endereço. |

**Ordem.** Quem já tentou fica depois das outras, com as de menos tentativas na frente. A
tarefa falha ao esgotar as próprias tentativas. Quem já recebia o arquivo tem quatro,
porque recomeça do zero.

**Tentar agora.** `POST /api/fila/tentar-agora`, repetir ou adicionar um download encerra
a espera de rede. A de limite continua.

As esperas ficam em memória. Ao reabrir o MediaFlow, a fila tenta de imediato.

#### Publicar e recuperar

**Publicação.** Depois da saída com sucesso, o supervisor confere o resultado e cria um
hard link em `<destino>/<uuid>/<nome seguro>.<ext>` sem sobrescrever arquivos. Preserva a
origem até persistir `concluido`.

**Recuperação.** O marcador da execução decide o que pode ser feito:

| Marcador | Resultado |
| --- | --- |
| Ausente ou cortado | Permite recuperar uma tarefa registrada depois de conferir que nenhum processo usa sua área |
| De outro banco ou de um grupo ainda vivo | Bloqueia a recuperação |

A identificação usa `/proc`, o boot ID e o grupo de processos para evitar sinalizar grupos
antigos cuja identidade não pode confirmar.

**Limpeza.** Se a publicação ficou sem commit, só sai um link que comprovadamente pertence
à execução. Arquivos alheios, mídias concluídas e diretórios vazios sem prova de publicação
podem ficar no destino. Mantenha a mesma pasta de downloads até completar a recuperação. Os
testes exercitam a queda abrupta do processo.

<a href="../assets/ilustracoes/publicacao-desktop.svg"><img src="../assets/ilustracoes/publicacao-desktop.svg" width="640" alt="Publicação por hard link antes da confirmação no SQLite. Na recuperação autorizada, o link sem commit só é removido se pertencer à execução; a mídia concluída é preservada."></a>

O esquema segue [`SupervisorDownloads._publicar` e a recuperação](../../desktop/src/mediaflow/services/execucao/supervisor.py)
e os [testes de publicação com e sem commit](../../desktop/tests/integration/test_supervisor.py).

### Execução no Windows

O mesmo [contrato de publicação por hard link](#publicar-e-recuperar)
vale no Windows. A supervisão usa um Job Object.

- **Iniciar.** `msvcrt.locking` garante exclusividade por banco.
  O worker espera a gravação do marcador com o UUID do Job Object e
  a associação do processo ao Job. Os eventos usam um handle herdado.
- **Parar.** Cancelar termina o Job inteiro, inclusive FFmpeg. Se o
  supervisor cai, o fechamento do handle encerra a árvore. A
  recuperação aguarda a saída dos processos do Job registrado.
- **Usar o destino.** A pasta escolhida precisa aceitar hard links.
  Se a área de trabalho principal estiver inacessível, o supervisor
  tenta `.mediaflow-work-2` e `.mediaflow-work-3`. O arquivo publicado
  herda as permissões do destino.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Integração web

### Consulta e fila

O lifespan cria `RuntimeDownloads`. Seu loop chama `ciclo()` a cada
100 ms em thread própria e a encerra no shutdown. A interface preserva
os elementos do DOM por UUID e usa progresso indeterminado quando faltam
métricas confiáveis. Veja a [paginação e o polling](#fila-biblioteca-e-paginação).

A API normaliza URLs e valida a sintaxe do formato. O motor confirma o
formato durante o download. Título e miniatura servem à apresentação.

| Consulta | [API](../../desktop/src/mediaflow/api/rotas/midia.py) | [Cliente web](../../desktop/src/mediaflow/static/js/api.js) |
| --- | ---: | ---: |
| Mídia | 45 s | 60 s |
| Modo playlist ou URL com `list=` | 120 s | 135 s |

#### Cancelamento da consulta

Cada consulta tem um [sinal de cancelamento](../../desktop/src/mediaflow/services/motor/cancelamento.py)
com o prazo da rota. Ele é acionado quando o navegador fecha a conexão (cancelar ou trocar o
endereço aborta o `fetch`) ou quando o prazo acaba. Consultas paralelas têm sinais próprios, e
o download não usa esse sinal.

A thread não é interrompida à força. O motor para no próximo ponto conferido e não abre
conexão nova. Os pontos são:

- cada salto do resolvedor de compartilhamento
- cada requisição do yt-dlp (`urlopen`, inclusive novas tentativas)
- cada leitura da inspeção de codecs

<details>
<summary><strong>Como a interrupção chega a cada etapa</strong></summary>

- Cada chamada bloqueante recebe como tempo-limite o menor entre o seu e o prazo restante.
- Durante um salto do resolvedor, o cancelamento desliga o socket (`shutdown`), o que
  desbloqueia o handshake ou a leitura.
- A interrupção chega ao yt-dlp como `DownloadCancelled`, que ele repassa sem registrar erro.
  A rota não registra cancelamentos.
- A desconexão é lida em `request.receive()`, porque `Request.is_disconnected()` perde o aviso
  sob o middleware HTTP do app.

</details>

<details>
<summary><strong>O que não é interrompido</strong></summary>

- Uma requisição do yt-dlp já em andamento, que termina pelo próprio tempo-limite (até 15 s, ou
  o prazo restante).
- A resolução DNS.
- O FFprobe da inspeção (arquivo local, até 12 s).
- O Node.js dos desafios do YouTube.

</details>

### Entrega do arquivo

`GET /api/downloads/{tarefa_id}/arquivo` confere o estado, o caminho
esperado, o tamanho e a ausência de links simbólicos nos níveis
relevantes. A resposta padrão é um anexo. Com `?reproduzir=true`,
entrega MP4, MP3 ou M4A inline, com suporte a `Range` para o player.

### Sessão e dados locais

`mediaflow` abre a página com o token de `sessao.token`. O servidor
o troca por um cookie `HttpOnly` e `SameSite=Strict` e redireciona para
a URL limpa. O token persiste entre reinícios e pode ser enviado como
credencial Bearer. As rotas de vida, identificação e arquivos estáticos
são públicas em loopback.

No Linux, a pasta tem modo `0700`. Banco, configuração, registros e
token têm modo `0600`. No Windows, a ACL NTFS restringe os dados em
`%LOCALAPPDATA%\MediaFlow` ao usuário e a SYSTEM. As mídias seguem
as permissões do destino escolhido.

Execute Uvicorn em `127.0.0.1`, com um worker e sem proxy headers.
Confira o [modelo de segurança](#segurança) e os
[testes em Chromium](desenvolvimento.md#testes-do-computador).

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Aceite e apresentação inicial

A distribuição oficial usa os mesmos bytes dos
[termos e da política de privacidade](../transparencia/termos-e-privacidade.md)
nas duas plataformas, pela API desktop ou pelos assets Android. O
aceite guarda versão, SHA-256 do texto e horário UTC num JSON local
gravado atomicamente. A preferência da tela Sobre fica separada.

### Onde o aceite é conferido

- **Desktop.** A API confere sessão, CSRF e aceite para consultar e criar
  ou repetir tarefas e playlists. O runtime usa o aceite para autorizar a reserva.
- **Android.** A Biblioteca também exige o aceite ao confirmar a importação,
  consultar, criar ou repetir tarefas e playlists. O serviço da fila
  confere o aceite ao iniciar. A exportação individual de arquivos
  acessíveis está disponível na tela de termos.

### Ordem das telas

No Android, a ordem é [abertura do sistema](#abertura-do-aplicativo),
termos quando necessários, Sobre quando habilitado e interface principal.
As permissões nativas vêm depois. No desktop, fechar a tela Sobre vale
para a sessão da aba. A preferência de ocultá-la fica no perfil local.

#### Abertura do aplicativo

A `SplashScreen` de `androidx.core:core-splashscreen` é instalada em
`Abertura.kt` antes de `super.onCreate`, com `Tema.MediaFlow.Abertura`.

- Aguarda `Biblioteca.inicializada` por até 2 s. No Android 12+, aguarda
  também o tempo da animação da marca, medido desde
  `Process.getStartUptimeMillis`, pois o sistema desenha a abertura antes
  de `onCreate`.
- Usa a saída do sistema. Uma saída com `setOnExitAnimationListener`
  chegou a mostrar um quadro do app na troca de janelas no Android 15.
  As janelas de permissão aguardam o estado de abertura concluída.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Produto local

### Instâncias e abertura

O [lançador](../../desktop/src/mediaflow/__main__.py) procura uma instância
entre **8000 e 8019**. Com `--porta` ou `MEDIAFLOW_PORT`, usa apenas a
porta escolhida.

- **Reaproveitar.** Abre a interface de uma instância saudável da mesma
  versão ou que tenha download em andamento.
- **Substituir.** Nos demais casos, pede encerramento autenticado e
  informa se a troca falhar. No Linux, instâncias legadas podem receber
  `SIGTERM` se pertencerem ao usuário e forem identificadas como MediaFlow.
  No Windows, a bandeja atende versões sem a rota de encerramento.

O lançador Windows aguarda até 8 s pelo processo e registra falhas em
`logs/abertura.log`.

### Diagnóstico

A API responde erros em JSON. A página de abertura oferece instruções
quando o app falha e usa a versão na URL do ícone para evitar cache antigo.
`GET /api/diagnostico` e `mediaflow --relatorio` incluem versões, dependências
e até 200 linhas de log com redução de dados identificáveis.
Revise o relatório antes de publicar.

### Atualizações

O [contrato de atualização](distribuicao.md#atualizações) vale para os
dois apps. A API consulta releases públicas após o aceite e pode retornar
`503` se a consulta manual falhar.

### Destino e arquivos

#### Trocar a pasta

A troca é atômica sob bloqueio exclusivo, com fila ociosa e temporários vazios. O destino
precisa pertencer ao usuário e aceitar escrita e hard links. Se ficar indisponível, novos
downloads aguardam a reconexão ou a escolha de outra pasta.

Registros antigos continuam apontando para o destino anterior, até uma transferência
explícita. A API confere UUID, caminho, nome, tipo, tamanho e redirecionamentos antes de
entregar ou excluir.

**Abrir pasta** usa o destino configurado no gerenciador de arquivos, como o Explorer no
Windows. Listagem, arquivamento e exclusão seguem as regras de
[Fila, biblioteca e paginação](#fila-biblioteca-e-paginação).

#### Transferência da biblioteca

[`transferencia.py`](../../desktop/src/mediaflow/services/infraestrutura/transferencia.py) leva à pasta atual os concluídos que `arquivo_publicado` reconhece. Nada fora
do banco é varrido.

| Rota | O que faz |
| --- | --- |
| `GET /api/biblioteca/transferencia` | Classifica, sem alterar nada, em transferível, conflito (já existe `<destino>/<id>`), já no destino e indisponível. Informa tamanho, espaço necessário e livre e uma assinatura (caminho, revisão, inode, tamanho e data de cada item). |
| `POST` | Recebe a assinatura e `remover_originais`. A prévia é refeita e, se algo mudou, nada começa (409). |
| `GET …/andamento` | Mostra o andamento. |
| `POST …/cancelar` | Cancelamento cooperativo, também usado no encerramento. |

A execução roda numa thread, um arquivo por vez:

1. Confere o item de novo (revisão, caminho e identidade).
2. No mesmo volume, cria um hard link (mesmo inode, sem espaço extra). Em outro, copia para
   `<trabalho>/transferencia/<id>.parcial`, relê e compara tamanho e SHA-256 calculados nos dois
   arquivos.
3. Publica como no download, com `mkdir` exclusivo e `os.link`, sem sobrescrever.
4. Muda o vínculo por `revincular` (transação condicional, só caminho e revisão).
5. Remove o original só se a confirmação pediu e se volume, inode, tamanho e data ainda
   conferem.

<details>
<summary><strong>Quedas, conflitos e limites da transferência</strong></summary>

- **Cópia deixada por uma queda.** Idêntica, é adotada depois do mesmo SHA-256. Divergente, fica
  como está.
- **Original em uso (Windows) ou alterado.** Fica e é relatado.
- **Falha do banco.** Desfaz a cópia criada ali. Cópia que não pode ser apagada com segurança é
  relatada, não apagada.
- **O que interrompe.** Disco cheio, falha de cópia ou do banco. Conflitos e mudanças só pulam o
  item.
- **Troca de pasta.** Espera a transferência e limpa antes só os `.parcial` próprios.
- **Limite conhecido.** Uma queda entre o vínculo e a remoção deixa o original na pasta antiga, sem
  aviso. Não há diário como no Android.

</details>


#### Recuperação de arquivos movidos

[`recuperacao.py`](../../desktop/src/mediaflow/services/infraestrutura/recuperacao.py) refaz o
vínculo de concluídos indisponíveis cujas pastas foram movidas para dentro do destino configurado.
A interface fica em **Configurações › Procurar arquivos movidos**.

| Rota | O que faz |
| --- | --- |
| `GET /api/biblioteca/recuperacao` | Classifica, sem alterar nada, em ordem determinística |
| `POST` | Recebe o destino da prévia e os vínculos confirmados (até 1.000), refaz a varredura e liga só o que continua recuperável no mesmo caminho |

| Classificação | Significado |
| --- | --- |
| Recuperável | Pasta com o ID da tarefa, nome esperado e tamanho registrado |
| Ambíguo | Cópias da pasta |
| Conflito | Caminho de outro registro |
| Inválido | Tamanho, link, tipo ou nome |
| Ausente | Nada encontrado |

<details>
<summary><strong>Limites da varredura e gravação</strong></summary>

- O escopo é só o destino configurado, e nenhum caminho vem do cliente.
- Sem hash no banco, arquivo renomeado ou solto nunca é ligado.
- A varredura não segue links nem junctions, não entra em outro volume, ignora `.mediaflow-work` e
  para em 6 níveis ou 200 mil entradas.
- A gravação é uma transação condicional (revisão e caminho antigo) com o arquivo conferido de novo
  dentro dela. A operação é idempotente e devolve cada vínculo ignorado com o motivo.
- Muda só o caminho e a revisão. Nada é movido, copiado ou apagado, e grupos e metadados ficam como
  estão.

</details>


#### Backup da biblioteca

[`backup.py`](../../desktop/src/mediaflow/services/infraestrutura/backup.py) gera um JSON
`mediaflow-biblioteca-computador`, versão 2, a partir de uma fotografia feita pela API de backup do
SQLite (nunca cópia do arquivo ou do WAL), em
[`repositories/backup.py`](../../desktop/src/mediaflow/repositories/backup.py).

| Leva | Não leva |
| --- | --- |
| Concluídos, playlists, nomes de grupos e ajustes de organização, em colunas conhecidas | Mídias (`inclui_midias: false`), fila, erros, miniaturas (podem ser URLs assinadas), recibos, configuração, token ou logs |

O caminho vai relativo à pasta de downloads. Fora dela, só o nome. A versão 2 acrescenta `editado`,
com nome e artista, e a 1 continua aceita. Endereços passam por `identificar`.

<details>
<summary><strong>O que a importação recusa</strong></summary>

A resposta é 422 para:

- arquivo acima de 32 MiB ou 50 mil itens
- JSON inválido ou profundo
- outro tipo, inclusive o manifesto do Android
- versão futura
- chaves extras, tipos e referências inválidos

Nenhum SQL vem do arquivo.

</details>

<details>
<summary><strong>Como a restauração mescla</strong></summary>

1. `POST …/backup/previa` mostra novos, existentes, divergentes, conflitos (mesmo ID com outro
   conteúdo ou fora da biblioteca), playlists e coleções novas, arquivos encontrados e fila ativa.
2. `POST …/backup/restaurar` recebe a assinatura da prévia e roda com a fila parada
   (`com_fila_parada`, sob o mutex do supervisor) e sem transferência.
3. Uma segunda conexão guarda a lista anterior em `tarefas.sqlite3.antes-da-restauracao` (600). A API
   de backup não pode partir da conexão que está na transação.
4. Numa transação `BEGIN IMMEDIATE`, refaz o plano e só insere o que falta. Existentes e conflitantes
   não mudam.
5. Depois do commit, as linhas e o `quick_check` são conferidos.

Não há restauração por substituição da biblioteca inteira.

</details>

<details>
<summary><strong>Como os caminhos são refeitos</strong></summary>

Os caminhos são sempre refeitos dentro da pasta atual. O relativo exportado vale se terminar em
`<id>/<nome esperado>`. Senão, vale `<destino>/<id>/<nome>`. O que não estiver lá fica indisponível,
recuperável por **Procurar arquivos movidos**.

</details>

### Prontidão

FFmpeg, FFprobe, Node, libmp3lame e acesso ao destino
são verificados, com cache de 30 s para dependências. Sem prontidão,
novas tarefas não são aceitas nem reservadas. As ativas continuam
supervisionadas. O diagnóstico não comprova disponibilidade das origens.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Segurança

O [modelo de proteção](../../SECURITY.md) resume o que o MediaFlow protege; os detalhes
estão nas seções de [integração web](#integração-web) (sessão, CSRF e permissões dos
arquivos), [política de downloads](#política-de-downloads-e-autorizações) (destino
autorizado), [música](#música) (serviço exportado) e
[bloqueio de conexões](#bloqueio-de-conexões-à-rede-local). Completam esse quadro:

#### Computador

- **Origem das requisições.** O servidor recusa `Host` que não seja local (proteção contra DNS
  rebinding) e `Origin` ou `Sec-Fetch-Site` de outros sites.
- **Ações que alteram estado.** Exigem sessão, corpo JSON e o cabeçalho `X-MediaFlow: 1`.
- **Content-Security-Policy.** A interface usa scripts e estilos locais. O estilo da página de sessão
  e erro é autorizado por hash. `/docs` e `/redoc` ficam desligados.
- **Worker.** Roda como processo separado, sem shell. O trecho chega a ele como argumento validado de
  novo (`Trecho.do_argumento`, só dígitos), o banco recusa trechos incoerentes por restrição própria e
  as falhas cruzam o IPC só como códigos fixos.

#### Aplicativo Android

- **Componentes.** Além da tela principal e do serviço de música, só uma atividade invisível do Media3
  é exportada, e apenas o Bluetooth do sistema pode abri-la (exige `BLUETOOTH_PRIVILEGED`).
- **Arquivos.** O `FileProvider` expõe só a pasta de mídias e a de diagnóstico, e apenas ao app
  escolhido ao abrir ou compartilhar, com leitura temporária daquele arquivo (no Android 8 e 9, também
  Download/MediaFlow). Nunca há `file://` entre apps.
- **Rede e backup.** Tráfego sem TLS é proibido. O backup em nuvem e a transferência entre aparelhos
  dos dados privados do app estão desativados.
- **Permissões.** O app não pede `MANAGE_EXTERNAL_STORAGE` nem `READ_MEDIA_*`.
  `WRITE_EXTERNAL_STORAGE` vale só no Android 8 e 9 (`maxSdkVersion="28"`).
- **Originais.** A exportação nunca apaga o documento de destino, e a troca de pasta só apaga originais
  com autorização explícita, depois de conferir a cópia por SHA-256.

#### Aviso de versão nova

- A consulta à API pública do GitHub não envia conta nem identificador.
- No computador, redirecionamentos para fora da API são recusados. No Android, o host da resposta final
  é conferido.
- A resposta tem limite de 4 MiB, os dados de versão são validados e o endereço de download é montado a
  partir do repositório oficial.
- O limite da tentativa automática fica em memória. As consultas simultâneas compartilham a requisição em
  andamento.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Limites conhecidos e critérios de engenharia

- As validações com downloads reais e em cada sistema estão em
  [Testes e homologação](testes.md).
- O FFprobe verifica estrutura, codecs, resolução e bitrate MP3, não
  equivale à decodificação integral em toda execução.
- Consulta e motor rejeitam transmissões ao vivo e futuras. As opções
  podem mudar entre consulta e download.
- O identificador de formato é validado no motor e na entidade; alterações
  no contrato precisam manter essas validações coerentes.
- Hooks sequenciais são suportados; eventos ausentes podem produzir
  métricas incompletas. A execução não deve inventar porcentagem de FFmpeg.
- O repositório usa revisão inteira e atualização condicional. O supervisor
  coordena o resultado, o cancelamento e a recuperação de temporários
  identificados por grupo de processos no Linux ou Job Object no Windows.
- `/api/health` indica vida da API; `/api/motor` informa o estado do supervisor, das
  dependências e do destino. A aplicação foi projetada para uso local.

Revisar essas decisões se a aplicação passar a atender vários usuários,
operar em rede ou passar de três downloads ao mesmo tempo.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Android

A interface Compose observa o `StateFlow` da `Biblioteca`. O `ServicoFila`
desperta quando há tarefas e para ao esvaziar a fila. A reprodução tem
seu próprio `MediaController` e serviço. Veja o
[mapa do projeto Android](../../android/README.md) para rodar e testar o app.

[Da tarefa ao arquivo](#ciclo-de-uma-tarefa) ·
[Pasta e autorizações](#política-de-downloads-e-autorizações) ·
[Reprodução](#música) ·
[Registros](#decisão-persistência-dos-registros)

<details>
<summary><strong>Referência de arquivos do Android</strong></summary>

| Arquivo em [`com/mediaflow/android/`](../../android/app/src/main/java/com/mediaflow/android/) | Responsabilidade |
| --- | --- |
| `biblioteca/Midia.kt` | Estados, tarefa, progresso, trecho pedido |
| `biblioteca/Biblioteca.kt` | Coordenação da fila, transferência, recorte, publicação, implementação da recuperação (importação) e da exportação da biblioteca, exclusão e pasta de downloads |
| `biblioteca/RecuperacaoTela.kt`, `InventarioRecuperacao.kt`, `ManifestoBiblioteca.kt` | Importação e exportação, inventário de pastas autorizadas e conferência de vínculos por tamanho e SHA-256 |
| `MediaFlowApp.kt`, `transferencias/PoliticaMidia.kt` | Inicialização da aplicação e regras de mídia/erros |
| `transferencias/RegrasDaFila.kt` | Quantas transferências correm juntas, reserva de espaço, espera e nova tentativa por origem |
| `transferencias/Trecho.kt` | Regras do trecho: máscara e leitura dos tempos, validação, conferência com a duração real, nome do arquivo |
| `transferencias/TrechoTela.kt` | "O que baixar": mídia inteira ou trecho, campos, barra e resumo |
| `ui/Abertura.kt` | Tela de abertura do Android (SplashScreen) e tema da abertura |
| `transferencias/ConsultaTela.kt`, `transferencias/DownloadsTela.kt`, `biblioteca/BibliotecaTela.kt`, `transferencias/PlaylistTela.kt`, `ui/ConfiguracoesTela.kt` | Telas Compose |
| `MainActivity.kt`, `ui/Aplicativo.kt`, `ui/Navegacao.kt`, `ui/AcoesExternas.kt` | Ciclo de vida, coordenação da interface, navegação e integração com outros apps |
| `ui/Estilo.kt`, `ui/Simbolo.kt`, `ui/Blocos.kt`, `ui/Folhas.kt`, `ui/Movimento.kt`, `ui/OrigensVisual.kt` | Tokens visuais, símbolos (marca incluída), blocos, folhas, componentes comuns e animações |
| `armazenamento/Armazenamento.kt` | Interface `Armazem`, cópia conferida por SHA-256, diário e recuperação de migração |
| `armazenamento/Pastas.kt` | Pasta do MediaFlow (`ArmazemProjeto`: MediaStore no Android 10+, arquivo no 8 e 9) e pasta escolhida (SAF): acesso, descrição, espaço livre, permissão persistida; regra de bloqueio |
| `sistema/Permissoes.kt` | Estado das notificações, canal de downloads, sessões em primeiro plano |
| `armazenamento/Autorizacao.kt` | Janelas do Android (notificações; armazenamento no 8 e 9), seletor de pastas em Configurações e a confirmação de transferência |
| `reproducao/Musica.kt` | Controlador da sessão de música (MediaController) e estado mostrado pela interface |
| `reproducao/MusicaTela.kt`, `reproducao/Miniplayer.kt`, `reproducao/ArrasteDaFila.kt` | Player, miniplayer e fila de reprodução |
| `VideoActivity.kt`, `reproducao/VideoTela.kt`, `reproducao/GestosDoVideo.kt`, `reproducao/EstadoVideo.kt` | Player de vídeo: ciclo de vida, janela flutuante, giro, controles e gestos |
| `reproducao/FilaGuardada.kt`, `reproducao/VolumeParelho.kt`, `reproducao/OpcoesDaMusica.kt` | Retomada e ordem da fila, volume percebido, folhas de velocidade e timer e o acesso ao equalizador do aparelho |
| `reproducao/Letra.kt`, `reproducao/LetraTela.kt` | Leitura, guarda e exibição das letras (`letras/`) |
| `reproducao/Catalogo.kt`, `reproducao/Carro.kt` | Listas de músicas para o Android Auto e a conferência da assinatura dele |
| `biblioteca/Gostos.kt`, `biblioteca/PrateleirasDaBiblioteca.kt` | Favoritas, contagem de reproduções e listas automáticas (`gostos.json`) |
| `biblioteca/MapaEmArquivo.kt` | Dados pequenos por mídia, gravados fora dos registros |
| `biblioteca/Autores.kt` | Preenche o artista das mídias antigas |
| `sistema/Novidades.kt`, `ui/NovidadesTela.kt` | Aviso "O que mudou" depois de atualizar |
| `ReceberLink.kt` | Entrada sem tela do menu Compartilhar e do Assistente |
| `Atalhos.kt` | Atalhos do ícone, bloco dos ajustes rápidos e `abrirApp` |
| `WidgetMusica.kt` | Widget de música |
| `reproducao/Posicoes.kt` | Onde cada vídeo parou (`posicoes.json`) |
| `ServicoMusica.kt` | `MediaLibraryService` com ExoPlayer; filtro de controladores e de faixas; "Encerrar reprodução" nos controles de mídia |
| `biblioteca/Registros.kt` | Formato e gravação de `registros.json`, migração da 0.3.0 |
| `biblioteca/Recuperacao.kt` | Reconciliação conservadora entre registros e arquivos |
| `motor/Validacao.kt` | Conferência da mídia (MediaExtractor) e escolha do quadro que serve de capa |
| `motor/Etiquetas.kt` | Nome, artista, álbum, capa e letra gravados no MP3 (ID3v2.3) |
| `biblioteca/Capas.kt` | Capa de cada mídia: publicação, arte do arquivo, quadro ou desenho do app; remoção de faixas pretas |
| `ui/TamanhoPadrao.kt` | Escala de letra e densidade fixas do app |
| `motor/Motor.kt` | Consulta, chamada ao Python, FFmpeg (juntar, converter e recortar), verificação do motor |
| `ServicoFila.kt` | Serviço em primeiro plano e notificação |
| `sistema/Atualizacao.kt`, `ui/AtualizacaoTela.kt` | Aviso de versão nova: consulta, prazos, decisão da pessoa e tela |
| `sistema/Diagnostico.kt` | Registro local de falhas, sanitizado |
| `motor_android.py` | Catálogo de formatos, download das trilhas, mensagens |

</details>

### Ciclo de uma tarefa

**Pendente → Preparando → Baixando → Processando → Disponível**

A etapa de processamento entra quando há trilhas para juntar, áudio para
converter ou trecho para cortar. A fila confirma cancelamentos pelos
[limites de cada etapa](#cancelamento).

1. **Baixar.** A transferência grava em `trabalhos/<id>/`. No YouTube, o yt-dlp baixa uma ou duas
   trilhas. Quando necessário, o FFmpeg junta vídeo e áudio por cópia ou converte o áudio em MP3.
2. **Conferir.** `MediaExtractor` verifica que a saída existe, tem conteúdo e contém as trilhas
   esperadas.
3. **Preparar a capa.** Pode ser a da publicação na melhor resolução, a arte embutida, um quadro do vídeo
   ou um desenho do app. O MP3 convertido recebe nome, artista e capa antes do cálculo do SHA-256. Um
   arquivo original não é alterado.
4. **Publicar.** Após o último ponto de cancelamento, a Biblioteca guarda a saída conferida e registra URI
   e SHA-256 do documento antes de escrever nele. Depois da cópia, relê o arquivo antes de marcar
   **Disponível**.
5. **Limpar.** A área de trabalho é limpa ao fim da tarefa. A abertura faz a limpeza de restos de execuções
   anteriores.

- **Pasta inacessível.** A saída aguarda em `pendentes/<id>.<ext>`.
- **Nome repetido no MediaStore.** A Biblioteca tenta o próximo nome livre se ainda existir um registro com o
  nome, mesmo sem arquivo.
- **`files/midia`.** Área interna reservada às mídias de versões até a 0.5.2.

#### Recorte e retomada

Ao pedir um trecho (`Midia.trechoInicio` e `trechoFim`), a Biblioteca
guarda a mídia conferida em `pendentes/<id>.inteiro.<ext>` e persiste a
referência em `fonte` antes de cortar. `planejarRecorte` lê a duração real com `MediaMetadataRetriever`.
`Motor.recortar` usa FFmpeg sem recodificar. `validarMidia` e
`recorteConfere` conferem a saída antes de publicá-la.

- **Ao abrir.** `recuperarRecortes` devolve à fila os interrompidos com
  o inteiro disponível. O recorte recomeça sem rede. A Biblioteca também
  preserva inteiros de tarefas pendentes ou que falharam por falta de espaço.
- **Ao concluir ou descartar.** Publicar o trecho, cancelar ou tirar a
  tarefa do histórico remove o inteiro. Trecho fora da duração e recorte
  inválido também o descartam. Inteiros sem tarefa são limpos na abertura.

### Política de downloads e autorizações

`Biblioteca.bloqueioAtual()` é o único ponto que decide se um download pode começar. Há dois destinos
(`Destino`), e o acesso a ambos é sempre o que o Android concede.

**Pasta do MediaFlow** (`Destino.Projeto`, o padrão) fica em Download › MediaFlow, gravada por
`ArmazemProjeto`:

| Android | Como grava |
| --- | --- |
| 10+ | Pelo MediaStore (`MediaStore.Downloads`, `RELATIVE_PATH`, `IS_PENDING` até a escrita terminar), que não exige permissão para arquivos do próprio app e renomeia em vez de sobrescrever |
| 8 e 9 | Como arquivo comum, com `WRITE_EXTERNAL_STORAGE` (`maxSdkVersion="28"`) pedida pela janela do Android. Os registros guardam `file://` só dessa pasta, e outros apps recebem o arquivo pelo `FileProvider`. |

**Pasta escolhida** (`Destino.Pasta`) vem do seletor (`ACTION_OPEN_DOCUMENT_TREE`) a partir de Configurações,
com permissão persistida de leitura e escrita (`takePersistableUriPermission`). Ela é conferida a cada consulta
(`persistedUriPermissions`, resposta do provedor e `FLAG_DIR_SUPPORTS_CREATE`).

**Área interna** (`files/midia`, `Destino.Padrao`) só existe para arquivos antigos. Não depende de permissão do
sistema e nunca recebe downloads. Guarda temporários, registros, recuperação e arquivos de versões anteriores.

| Situação | Bloqueio |
| --- | --- |
| Pasta do MediaFlow no Android 8 e 9 sem a permissão de armazenamento | `SemPermissao` |
| Pasta escolhida sem permissão persistida (revogada, retirada) | `AcessoRevogado` |
| Armazenamento desmontado, provedor sem resposta, pasta movida, cartão removido | `Indisponivel` |
| Área interna do app como destino (não ocorre fora de dados antigos) | `SemPasta` |
| Pasta do MediaFlow no Android 10+, ou com a permissão; pasta escolhida autorizada e gravável | nenhum |

`bloqueioDe` é uma função pura, testada na JVM. Os pontos que consultam a
política:

- `adicionar`, `adicionarPlaylist`, `repetir` e `repetirFalhasGrupo`
  recusam com `DownloadBloqueado` antes de criar ou alterar tarefas;
- `despertarFila` não inicia o `ServicoFila`;
- `executarFila` confere antes de cada tarefa (tarefas restauradas de
  versões anteriores ficam pendentes);
- `publicar` confere de novo depois do processamento; bloqueado, a saída
  conferida vai para `pendentes/` e a tarefa volta à fila, publicada sem
  novo download quando a pasta for liberada.

A política nunca troca o destino sozinha. Uma pasta escolhida que perdeu o acesso bloqueia até o usuário escolher
outra ou voltar para a pasta do MediaFlow.

<details>
<summary><strong>Testes e atualização de versões antigas</strong></summary>

- As consultas ao Android (`acessoDaPasta`, `acessoAoProjeto`) podem ser substituídas só nos testes instrumentados.
- Na atualização para a 0.5.3, as preferências da confirmação interna (`destino_confirmado`, `destino_decisao`) são
  apagadas.
- Desde a 0.5.4, quem não tem pasta escolhida (`pasta_downloads`) usa a pasta do MediaFlow. Uma pasta já escolhida
  continua valendo.

</details>

#### Janelas de permissão

A interface usa o mesmo bloqueio de `EstadoPasta.bloqueio`. O pedido
automático de notificações no Android 13+ ocorre uma vez. No Android 8 e 9,
o app pode pedir acesso à pasta padrão na abertura e ao enfileirar; nesse
último caso, executa a operação uma vez após a concessão.

`Sessoes` distingue novas sessões em primeiro plano de rotação ou retorno
das configurações. Como a janela de permissão é translúcida e seu fechamento
pode ocorrer sem `onStart`, o resultado do pedido também revalida a pasta.

#### Abrir pasta

"Abrir pasta" e "Abrir local do arquivo" usam `ACTION_VIEW` com o
documento da pasta (`com.android.externalstorage.documents`) e o tipo
`vnd.android.document/directory`, atendido pelo gerenciador de arquivos
que o usuário tiver (o Android pergunta quando há mais de um). No Android
8 e 9, o app Arquivos do sistema fecha com erro ao receber uma pasta;
nessas versões o MediaFlow abre a raiz do armazenamento
(`vnd.android.document/root`) e mostra o caminho num Toast.

#### Notificações

- **Android 13+.** `Permissoes.kt` pede `POST_NOTIFICATIONS` enquanto
  o sistema oferecer a janela. O app combina
  `shouldShowRequestPermissionRationale` antes e depois do pedido com
  a contagem de pedidos para oferecer a ação **Abrir configurações**
  quando a janela deixar de aparecer.
- **Android 8 a 12.** O app lê os estados das notificações e do canal
  `downloads`, criado na abertura.
- **Reprodução.** A notificação de música vem da sessão Media3 e segue
  a exceção de mídia do sistema. A fila usa seu próprio canal.

### Pasta de downloads e transferência entre pastas

Os registros aceitam `documento`, `sha256` e `pendente` opcionais
para preservar dados antigos, inclusive os da área interna. A localização
exibida usa o identificador do documento, volume e caminho do provedor
quando houver e a descrição do `StorageManager`. O app revalida o acesso
ao abrir ou retornar.

#### Transferir um arquivo

A migração é sequencial e para no primeiro erro. O diário
`migracao.json` é gravado atomicamente.

1. Anota o documento criado no destino.
2. Relê a cópia e compara o SHA-256 com o registrado.
3. Grava o novo vínculo na Biblioteca e anota **movido** no diário.
4. Apaga o original se a remoção tiver sido autorizada.

A fila espera durante a migração. O destino configurado só muda se
a transferência terminar.

#### Reconciliar após uma interrupção

- **Registro aponta para o original.** Remove a cópia quando puder
  confirmar que ela pertence à transferência.
- **Registro aponta para a cópia.** A cópia já vale. Remove o original
  somente se autorizado.

### Música

`ServicoMusica` é um `MediaLibraryService` separado da fila. Usa ExoPlayer com foco de áudio e pausa ao desconectar o
áudio externo (`ACTION_AUDIO_BECOMING_NOISY`). A interface conecta um `MediaController` enquanto visível. A sessão
segue sem a tela.

**Sessão e controles**

<details>
<summary><strong>Controladores aceitos</strong></summary>

O serviço é exportado para receber comandos do sistema. `onConnect` aceita o app e os controladores confiáveis.
`onAddMediaItems` usa o identificador para resolver cada faixa pela Biblioteca, descartando endereços recebidos de
fora. Falhas de reprodução entram no diagnóstico e a faixa é pulada.

</details>

<details>
<summary><strong>Encerramento</strong></summary>

O `SessionCommand` **Encerrar reprodução**, tratado em `onCustomCommand`, para o player e esvazia sua fila. Está no
controlador da notificação e nos controles de mídia do Android 13+. O ícone pequeno usa a marca do MediaFlow.

</details>

<details>
<summary><strong>Retomada</strong></summary>

`GuardaDaFila` salva a fila, a faixa, o ponto, os modos e a velocidade em `fila-musica.json`, a cada mudança e a cada
10 s.

- Ao iniciar, o serviço carrega essa fila em pausa e não abre o arquivo, para não mostrar notificação.
- O `MediaButtonReceiver` atende o botão do fone com o app fechado (`onPlaybackResumption`).
- **Encerrar reprodução** apaga o arquivo.
- Áudios de 15 minutos ou mais também salvam o ponto em `posicoes.json`.

</details>


**Som e letra**

<details>
<summary><strong>Volume igual e equalizador</strong></summary>

- **Volume igual.** `medirVolume` lê três trechos de 20 s de cada faixa e calcula o volume pela ITU-R BS.1770-4. O
  player reduz as faixas acima de -14 LUFS e não aumenta as outras, para evitar distorção. As medidas ficam em
  `volumes.json`.
- **Equalizador.** O serviço cria a sessão de áudio, e o menu do player abre o painel do Android com ela.

</details>

<details>
<summary><strong>Timer e ordem aleatória</strong></summary>

- **Timer.** É um comando da sessão, aceito só do próprio app. O volume baixa nos últimos 10 s. O horário vai nos extras
  da sessão. Esvaziar a fila cancela o timer.
- **Ordem aleatória.** O app embaralha a própria fila e desliga o sorteio do player (`UnshuffledShuffleOrder`).
  `desembaralhar` restaura a ordem salva em `fila-musica.json`. A troca é feita depois do callback do player, porque a
  sessão do Media3 falha se a fila muda dentro dele.

</details>

<details>
<summary><strong>Letra</strong></summary>

`lerLetra` aceita LRC, WebVTT, SRT e texto puro. A origem pode ser a legenda do vídeo, a etiqueta USLT do MP3 ou o texto
digitado. O arquivo fica em `letras/<id>.txt`. O app não usa serviços de letras, que receberiam o título e o artista de
cada música.

</details>


**Fora da tela do app**

<details>
<summary><strong>Android Auto e voz</strong></summary>

- `Catalogo` monta as listas. O id de cada faixa inclui a lista de onde ela veio, e tocar uma faixa carrega a lista toda.
- `ehDoCarro` verifica a assinatura do Google. A chave de teste dos emuladores só vale em builds de depuração.
- O `FileProvider` libera as capas uma a uma.
- Os pedidos do Assistente chegam por `ReceberLink`.

</details>

<details>
<summary><strong>Widget</strong></summary>

`desenharWidget` mostra a faixa atual ou a da fila salva. Sem fila, o botão envia `filaPedida` com a biblioteca inteira e
aciona o `MediaButtonReceiver`. A mesma imagem vai para a janela de adicionar widget (`EXTRA_APPWIDGET_PREVIEW`).

</details>

### Entradas de fora do app

Atalhos, notificações, widget, **Compartilhar** e Assistente abrem a
`MainActivity` com `abrirApp`, que usa `CLEAR_TOP` e `SINGLE_TOP`. Sem essas
flags, o Android ignora os extras e trata dois atalhos como o mesmo pedido.

### Artista das mídias antigas

O campo `autor` existe desde a 1.4.0. `completarAutores` preenche os registros
antigos quando o usuário pede:

- no TikTok e no X, pelo endereço
- em arquivos importados, pela etiqueta
- no YouTube, por uma consulta oEmbed por vídeo

Um erro 429 interrompe a busca. Vídeos sem resposta não são consultados de
novo.

### Vídeo

- **Atividade.** `VideoActivity` recebe os ids das mídias e resolve o endereço.
  É separada da `MainActivity` por causa da janela flutuante e do giro da tela.
- **Ciclo de vida.** O player é criado em `onStart` e liberado em `onStop`. Ao
  voltar, o vídeo fica em pausa no mesmo ponto.
- **Retomada.** `Posicoes` salva o ponto de vídeos com mais de um minuto em
  `posicoes.json`. Os primeiros 10 s e o fim não contam.
- **Legendas.** O download traz até três legendas publicadas (português, idioma
  do vídeo e inglês) e as salva em `legendas/`. Legendas automáticas e trechos
  recortados ficam de fora. Se a legenda falhar, o vídeo é mantido.
- **Coleções.** O próximo vídeo só começa automaticamente dentro de uma coleção.
- **Outro app.** Usa `ACTION_VIEW` com uma URI `content://` e leitura temporária.

### Decisão: persistência dos registros

[`Registros.kt`](../../android/app/src/main/java/com/mediaflow/android/biblioteca/Registros.kt)
guarda mídia, fila e organização em `registros.json`, no **formato 2**.
A gravação continua atômica. O codificador guarda até um milhão de
caracteres de JSON da última gravação e só reutiliza o conteúdo de
instâncias imutáveis que continuam na lista.
O app também migra os registros das preferências da versão 0.3.0.

#### Leitura e recuperação

Entradas que não podem ser interpretadas ficam em `preservados`. Se o
arquivo inteiro falhar na leitura ou vier de um formato mais novo,
o app pode isolá-lo. Para recuperar uma publicação interrompida,
a Biblioteca compara registros, diário e arquivos.

#### Gravação

1. Escreve e sincroniza `registros.json.tmp`.
2. Renomeia o temporário para `registros.json`.
3. Sincroniza o diretório pai.

<details>
<summary><strong>Por que a Biblioteca reescreve o arquivo inteiro</strong></summary>

As versões até 0.3.0 usavam SharedPreferences com `apply()`. Uma leitura
inválida podia dar lugar a uma lista vazia e a limpeza podia apagar arquivos
sem metadados. `commit()` tornaria a escrita síncrona, mas deixaria o risco
de substituir um XML ilegível.

SQLite ou Room permitem transações por registro. A publicação ainda
envolve os arquivos. Com um processo gravador e listas pequenas, o
arquivo próprio permite preservar entradas antigas e decidir como
recuperar dados ilegíveis. O progresso de download fica em memória.

Reavalie o custo para milhares de itens, consultas no disco ou mais de
um processo gravador.

</details>

### Decisão: Foreground Service em vez de WorkManager

A fila usa um serviço em primeiro plano do tipo `dataSync` para iniciar
por ação do app, mostrar progresso e permitir cancelamento. O WorkManager
agendaria a execução segundo as condições do sistema e também precisaria
de um serviço em primeiro plano para tarefas longas.

- **Tempo de serviço.** No Android 15+, `onTimeout` interrompe a tarefa
  atual. `START_NOT_STICKY` deixa a retomada das pendências para a próxima
  abertura. Veja [Downloads com a tela apagada](../usuario/solucao-de-problemas.md#downloads-com-a-tela-apagada).
- **Energia.** A fila mantém um `PARTIAL_WAKE_LOCK` por até 6 h para
  evitar suspender a conversão. As restrições de rede e energia do
  Android continuam valendo.
- **Execução.** O início depende da ação do app. O serviço dispensa
  `BOOT_COMPLETED`, alarmes e trabalho agendado.

### Decisão: Chaquopy, QuickJS-NG, FFmpeg e LAME

- **Chaquopy.** Leva Python no APK e executa o yt-dlp diretamente.
  A biblioteca de extração evolui junto com as origens.
- **QuickJS-NG.** Executa o JavaScript exigido pelo YouTube para
  liberar os formatos. É aceito pelo yt-dlp e compila com o NDK.
- **FFmpeg e LAME.** Juntam trilhas, convertem áudio para MP3 e cortam
  trechos. A receita inclui os componentes usados pelo app. Os
  executáveis `lib*.so` ficam em `nativeLibraryDir` para execução a
  partir do Android 10.

A validação usa `MediaExtractor` para conferir contêiner e trilhas. Um
arquivo truncado depois do cabeçalho ainda pode falhar no player. Links
diretos passam pela conferência de tamanho anunciado, quando disponível.
No YouTube, o FFmpeg precisa terminar sem erro. O APK dispensa FFprobe.

### Cancelamento

O [motor Android](../../android/app/src/main/java/com/mediaflow/android/motor/Motor.kt)
e a fila tratam o cancelamento conforme a etapa:

- **Link HTTPS direto.** O observador cancela a chamada HTTP ativa.
- **Extração e download pelo yt-dlp.** O adaptador lê o sinal de
  cancelamento entre etapas e nos eventos de progresso. Uma chamada
  bloqueada pode demorar a voltar, mesmo depois de a interface cancelar.
  O limite de 12 s vale para a conexão do extrator, que pode tentar novamente.
- **FFmpeg.** O app pede SIGTERM e espera até 2 s. Se o processo continuar
  ativo, força o encerramento e espera até 5 s. Processos remanescentes
  podem pausar a fila.
#### Vagas e nova tentativa no Android

São até três transferências por vez e duas por origem. Nos links diretos, o limite é por servidor. Conversão, recorte e
publicação rodam uma por vez. Se faltar espaço, a última transferência volta para a fila. As regras estão em
`transferencias/RegrasDaFila.kt`.

Numa falha temporária, a tarefa volta para a fila e a origem entra em espera.

| Falha | Espera da origem | Se as tentativas acabarem |
| --- | --- | --- |
| Queda da rede | De 4 s a 2 min | As tarefas da origem falham juntas |
| Limite da origem | De 45 s a 7 min. Depois, um pedido por vez durante dez minutos | As tarefas da origem falham juntas |
| Recusa (HTTP 403) | 5 s e depois 30 s. Cada tentativa consulta o link de novo | As tentativas contam por tarefa, e só ela falha |

### Diferenças em relação ao computador

| Tema | Computador | Android | Motivo |
| --- | --- | --- | --- |
| Persistência | SQLite com schema versionado | `registros.json` | Volume pequeno e um processo; ver decisão acima |
| Links aceitos | Cinco origens | Cinco origens e HTTPS direto | O link direto já existia no Android e não foi levado ao computador |
| Inspeção de codec | Python busca o cabeçalho; FFprobe lê arquivo local | OkHttp busca o cabeçalho e a caixa `moov`; MediaExtractor lê arquivo local | Ferramenta disponível em cada plataforma |
| Qualidade máxima | Até 2160p, com aviso em VP9 e AV1 | Até 2160p, se o aparelho decodifica | O arquivo do computador pode ir para qualquer player; o navegador não decide o que é oferecido |
| Validação da saída | FFprobe (codecs, resolução, bitrate) | MediaExtractor (contêiner e trilhas) | FFprobe não vai no APK |
| Pasta de destino | Configurável | Download › MediaFlow (MediaStore) ou pasta escolhida pelo seletor do Android | Sem permissão de todos os arquivos |
| Trecho | Recorte na pasta de trabalho do worker; interrupção apaga tudo e a tarefa fica interrompida | Inteiro guardado em `pendentes/` até publicar; interrupção pode retomar o recorte sem baixar de novo, se o intermediário estiver íntegro | No computador a pasta de trabalho já é limpa pela recuperação; no celular, desligar no meio é comum e baixar de novo custa dados móveis |
| Reprodução | Player embutido na página | Áudio e vídeo no Media3; o vídeo também abre em outro app pelo menu | A janela flutuante, a retomada e os gestos dependem de um player próprio |
| Cancelamento | Árvore de processos (grupo ou Job Object) | Sinal ao Python e SIGTERM/SIGKILL ao FFmpeg | O Android não tem worker em processo separado |
| Nova tentativa | Cria nova tarefa e arquiva a original | Reaproveita a tarefa | As plataformas têm contratos distintos de nova tentativa |
| Diagnóstico | `logs/mediaflow.log` | `diagnostico/registro.log` | Redução de dados identificáveis; revisar antes de compartilhar |

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Origens, extração e playlists

### Registro de origens

Cada plataforma é uma entrada de um registro fechado:
[`origens.py`](../../desktop/src/mediaflow/services/motor/origens.py) no computador e `Origens.kt` mais
o dicionário `ORIGENS` de `motor_android.py` no Android. Uma entrada
declara:

- hosts aceitos (comparação exata, sem curingas);
- formas de endereço reconhecidas e a versão canônica de cada uma;
- extratores do yt-dlp permitidos (`allowed_extractors`, comparação
  exata pelo nome);
- sufixos de domínio de onde podem vir fluxos e miniaturas (as CDNs);
- textos da interface (nome, instrução, exemplo) e se aceita playlists.

O backend do computador é a autoridade: a interface web lê a lista em
`GET /api/origens`. O Android tem a mesma lista implementada em Kotlin,
sem código compartilhado.

```text
URL + origem escolhida
  → identificar(): HTTPS, sem usuário/senha/porta, host da lista,
    forma reconhecida, versão canônica   (divergente → "Este link pertence ao …")
  → link de compartilhamento: resolvido salto a salto até a URL canônica
  → yt-dlp só com os extratores da origem (nunca o genérico)
  → destino após redirecionamentos continua na origem (e com o mesmo id,
    no YouTube e no TikTok)
  → fluxos HTTPS sem DRM, só das CDNs da origem
  → inspeção dos progressivos sem codec declarado
  → catálogo de vídeo e áudio conforme a plataforma
```

A lista fechada permite aceitar as plataformas suportadas com três
limites explícitos para o endereço de entrada, o extrator e os hosts
dos fluxos. O extrator genérico fica desativado.

#### Links oficiais de compartilhamento

| Origem | Links aceitos |
| --- | --- |
| Facebook | `fb.watch/…`, `facebook.com/share/r/…` e `/share/v/…` |
| Instagram | `instagram.com/share/…`, `/share/reel/…` e `/share/p/…` |
| TikTok | `vm.tiktok.com/…`, `vt.tiktok.com/…` e `tiktok.com/t/…`, pelo extrator `vm.tiktok` |
| X | `t.co` fica fora do catálogo nas duas plataformas |

Nas duas plataformas, o resolvedor:

- segue até cinco saltos, em 15 s no total
- confere cada destino HTTPS na mesma origem antes de conectar
- resolve o nome antes e exige IP público
- não usa proxy nem cookies
- entrega a URL canônica do vídeo ou Reel
- recusa login, destino fora da lista e resposta sem redirecionamento

<details>
<summary><strong>Resolvedor do computador</strong></summary>

O [resolvedor](../../desktop/src/mediaflow/services/motor/compartilhamento.py) só atua na consulta, sob
`somente_internet()`.

- **Identificação.** `identificar()` marca esses links como compartilhamento, sem id. O código do link nunca vira o id da
  mídia.
- **Cada salto.** O `Location` passa por `identificar()` na mesma origem antes da próxima conexão. Isso recusa outro
  domínio, host parecido, HTTP, usuário/senha, porta, IP literal e laço.
- **Conexão.** Todos os IPs do nome precisam ser públicos. A conexão vai direto ao IP conferido, com certificado e SNI do
  nome, sem proxy, cookies ou credenciais, e lê só o status e o `Location`, sem o corpo.
- **Fila.** A consulta devolve a URL canônica, e é ela que a fila guarda. A API de downloads e o worker recusam link de
  compartilhamento não resolvido e pedem uma nova consulta.
- **Mensagens próprias.** Login (401, `/login`, `/checkpoint`, `/accounts/login`), 403, resposta sem redirecionamento e
  destino fora da lista.
- **`fb.watch`.** Não entra em `Origem.hosts` e nunca é aceito como destino de uma extração.

Testes em `unit/test_compartilhamento.py`, com transporte, DNS e TLS simulados. O formato dos redirecionamentos segue o
resolvedor do Android, e uma mudança das plataformas cai na recusa com orientação, nunca num id inventado.

</details>

<details>
<summary><strong>Resolvedor do Android</strong></summary>

O [resolvedor](../../android/app/src/main/java/com/mediaflow/android/motor/Compartilhamento.kt) usa DNS público, sem proxy,
cookies ou redirecionamento automático. O extrator recebe a URL canônica do vídeo ou Reel.

</details>

<details>
<summary><strong>TikTok no computador</strong></summary>

O endereço é canonizado com `www.`, a única forma que o extrator aceita. Quando o extrator confirma o id, a consulta devolve
a URL `tiktok.com/@perfil/video/ID`. Assim a fila não depende de o link curto continuar levando à mesma mídia.

</details>

#### Conferência do destino no download

O seletor de formato do yt-dlp recebe só `formats`, `has_merged_format` e `incomplete_formats`, sem `webpage_url` nem
`duration`. A mídia completa passa antes pelo `match_filter`, ainda antes de qualquer byte transferido.

Em [`download.py`](../../desktop/src/mediaflow/services/motor/download.py), é ali que:

- `confirmar_destino()` confere o host e, no YouTube e no TikTok, o id da URL canônica
- a duração da estimativa do MP3 é guardada

Sem essa etapa, o seletor falha sem baixar. O tamanho do vídeo inteiro usado pelo M4A do TikTok vem nos formatos, porque o
yt-dlp preenche `filesize_approx` por `tbr` × duração antes da seleção. Testes em `integration/test_destino_download.py`.

### Bloqueio de conexões à rede local

As restrições por origem conferem nomes. A conexão também confere o IP
resolvido para cobrir redirecionamentos e DNS rebinding. Isso mantém a
extração de mídia restrita à internet pública.

- **Python.** [`rede.py`](../../desktop/src/mediaflow/services/motor/rede.py)
  usa um audit hook (PEP 578) em `socket.connect` enquanto
  `somente_internet()` está ativo. Alcança a consulta, a inspeção e o
  download em todas as threads do processo. Bloqueia loopback, privados,
  link-local, CGNAT, multicast, reservados e IPv6 que embute IPv4 proibido
  (mapeado, 6to4, Teredo ou NAT64).
- **Android.** `motor_android.py` usa o mesmo hook. Links diretos e
  miniaturas usam OkHttp com `DnsPublico` (`Rede.kt`), inclusive ao
  redirecionar.
- **Exceções da operação local.** O `socketpair` emulado no Windows é
  usado pelo asyncio. O hook também considera os proxies configurados no
  ambiente. FFmpeg e FFprobe trabalham com arquivos locais.
- **Links de compartilhamento.** O resolvedor confere o DNS antes de
  conectar e não usa proxy, como no Android. O hook continua valendo
  como segunda barreira.

Os testes estão em `desktop/tests/unit/test_rede.py`, `android/tests`
e `RedeTest.kt`.

### Contrato de mídia

A consulta devolve um de três tipos, sem expor o dicionário do yt-dlp:

| Tipo | Quando | Campos principais |
| --- | --- | --- |
| `midia` | Vídeo único | origem, id externo, URL canônica, título, autor, duração, miniatura, data, visualizações, largura e altura, formatos |
| `playlist` | Playlist do YouTube | título, autor, total informado, `parcial`, itens (posição, id, título, duração, disponível) |
| `escolha` | Link com vídeo e playlist | URL do vídeo e da playlist |

Campos que a origem não informa ficam nulos; nada é deduzido. A
identidade de uma mídia é a origem mais o id externo (o endereço
canônico os contém); a da tarefa é o UUID interno; a da playlist, o
UUID do grupo, com a posição de cada item.

### Formatos e inspeção de codecs

#### Catálogo do computador

O catálogo vai até 2160p. Os fluxos são copiados para o MP4, nunca recodificados nem ampliados.

| Codec | Quando entra |
| --- | --- |
| H.264 | Preferido |
| VP9 | Acima de 1080p ou, até 1080p, quando supera o melhor H.264 confirmado. Com outro áudio no próprio arquivo, fica fora. |
| AV1 | Só acima de 1080p e sem VP9 na mesma qualidade |

- Com SDR e HDR na mesma qualidade, fica o SDR.
- Cada opção informa `codec_video` e `compatibilidade` (`ampla`, `restrita` ou `desconhecida`).
- A interface identifica VP9 e AV1 na lista e avisa antes do download. O suporte do navegador não esconde opções.

O codec faz parte do identificador gravado na tarefa
([`domain/formatos.py`](../../desktop/src/mediaflow/domain/formatos.py)):

| Identificador | Significado |
| --- | --- |
| `mp4-N` | H.264 com menor lado N |
| `mp4-N-vp9`, `mp4-N-av1` | O mesmo, no codec indicado |
| `mp4-ate-N` | Playlist: maior qualidade em H.264 até N |
| `mp4-max-N` | Playlist: maior qualidade até N, em qualquer codec do catálogo |
| `mp3-320` | MP3 convertido a 320 kbps |
| `m4a-original` | Cópia da faixa AAC da origem |

`mp4-N` e `mp4-ate-N` nunca resultam em VP9 ou AV1. Por isso, uma tarefa que
ficou na fila de uma versão anterior mantém o que foi pedido; se não houver
H.264, ela falha. A preferência salva no navegador segue a mesma regra: sem
`prioridade: "qualidade"`, gravada ao salvar uma opção em VP9 ou AV1, a
sugestão fica no H.264.

O M4A sai de uma faixa AAC separada ou, sem ela, do AAC de um vídeo. Só é
oferecido com AAC declarado ou lido na inspeção. O FFmpeg copia os pacotes, e
uma faixa em outro codec interrompe a tarefa, sem conversão. No TikTok, MP3 e
M4A saem do próprio vídeo, nunca da música associada à publicação.

#### Catálogo do Android

O catálogo vai até 2160p. A seleção confere o codec, as dimensões e a taxa de quadros no aparelho antes de ordenar as
opções.

| Codec | Quando entra |
| --- | --- |
| H.264 | Preferido até 1080p. Na mesma qualidade, o H.264 compatível é mantido. |
| VP9 | Acima de 1080p. Até 1080p, o VP9 separado só entra se superar a maior qualidade H.264 que o aparelho decodifica, como no Reel com H.264 em 720p e VP9 em 1080p. |
| AV1 | Só acima de 1080p |

Cada opção de vídeo informa a compatibilidade com outros apps: `ampla` (H.264), `restrita` (VP9 e AV1) ou `desconhecida`, que
também vale para um catálogo sem o campo.

<details>
<summary><strong>Qualidade sugerida e playlists</strong></summary>

- A preferência `qualidade_video`, gravada como o tema, usa esse dado só em `escolherOpcaoInicial`.
- Nas playlists, ela define o limite inicial. A política gravada continua `ate-N`, sem preferência de codec, pois os formatos
  de cada item só são conhecidos no download.
- O VP9 das playlists é comparado só com o H.264 que cabe no limite escolhido.

</details>

<details>
<summary><strong>VP9 em WebM ou MP4</strong></summary>

- O VP9 pode vir em WebM ou em MP4, como no DASH do Facebook e do Instagram.
- O VP9 que já traz AAC no mesmo MP4, como o `hd` do Facebook, segue a mesma regra e é mantido como a origem o entregou.
- Com outro áudio, áudio não identificado ou WebM combinado, fica fora. O AAC separado não o substitui.
- O FFmpeg junta as trilhas por cópia. O decodificador e o parser de VP9 permitem gravar a configuração do vídeo no MP4.
- O Android confere as dimensões e os codecs ao ler a saída. O recorte de um VP9 é conferido como VP9.

</details>

<details>
<summary><strong>Áudio em M4A e o caso do TikTok</strong></summary>

O áudio separado em M4A só é oferecido para uma faixa AAC original e é validado antes da publicação.

No TikTok, a faixa separada que o extrator informa é a música associada ao post e pode não ter a fala. O Android não a usa. M4A
e MP3 saem do áudio do próprio vídeo. O app baixa o MP4 combinado e o FFmpeg copia a faixa AAC para o M4A, sem recodificar. Sem
um vídeo com AAC declarado, o áudio não é oferecido.

</details>

<details>
<summary><strong>Por que o HLS do X fica fora</strong></summary>

O catálogo aceita só arquivos HTTPS diretos. O HLS, comum no X, fica fora. Cada segmento é um endereço novo, que precisaria da
mesma conferência de CDN, tamanho e integridade, e o FFmpeg do app não tem rede. Por isso, uma qualidade ou faixa de áudio que o
X só publique em HLS não aparece. Links HTTPS diretos no Android têm regras de validação próprias.

</details>

<details>
<summary><strong>Reaproveitamento da consulta</strong></summary>

No Android, reconhecer o link prepara o interpretador local. Se o ID coincidir e os codecs dispensarem sondagem, a consulta de
um vídeo individual do YouTube pode ser reutilizada por 30 s para o mesmo link e por até 60 s para iniciar um download.

- Repetir a consulta não renova os prazos. O download encerra o reaproveitamento.
- A tentativa usa arquivos temporários separados.
- Se o servidor recusar a URL assinada, o motor pode renovar a extração uma vez.

</details>

#### Antes de montar o catálogo

Facebook e Instagram já forneceram MP4 progressivo sem codec nem
dimensões declarados. Havia tanto H.264/AAC (720×1280 e 400×224 nos
ensaios) quanto VP9 (formato `hd` do Facebook). O catálogo precisa
distingui-los para oferecer as opções compatíveis.

A qualidade é o menor lado do vídeo. 1920×1080 e 1080×1920 aparecem como 1080p.

**No computador**

`sondagem.py` lê com `Range` o começo do arquivo e a caixa `moov`, no início ou pelo deslocamento. Grava um arquivo esparso do
mesmo tamanho para o FFprobe ler localmente. O limite é de quatro fluxos, com 12 s cada, por HTTPS e na CDN da origem.

**No Android**

O adaptador devolve a lista `sondar`. Kotlin inspeciona com MediaExtractor e chama `catalogar`. O download repete a inspeção para
reencontrar o plano.

<details>
<summary><strong>Vídeos sem áudio no Android</strong></summary>

- O MP4 direto do Instagram pode declarar só o vídeo. Ele também é inspecionado, salvo se outro formato já garante H.264 com AAC
  na mesma qualidade.
- Se a leitura não encontra áudio em nenhuma versão, como nos GIFs do X, o vídeo é oferecido como "sem áudio".
- Uma publicação toda sem áudio e sem H.264 declarado também é inspecionada, porque há Reels em que o extrator informa só a falta
  de áudio.

</details>

<details>
<summary><strong>MP4 que o MediaExtractor não lê</strong></summary>

Os GIFs do X têm uma caixa `ctts` com flags fora do padrão, e o leitor do Android informa zero trilhas.

1. O app conta as trilhas declaradas na `moov`.
2. Se faltar alguma na leitura, o FFmpeg copia o primeiro segundo do arquivo local para um MP4 novo, sem recodificar, em até 4 s e
   cerca de 8 MB.
3. O MediaExtractor lê essa cópia. Não há novas requisições.

Só a `moov` sem áudio confirma que o vídeo é mudo. Uma trilha declarada e não lida fica com codec desconhecido. No download, o
arquivo completo passa pela mesma cópia antes da validação, que exige todas as trilhas. Links diretos não usam esse caminho.

</details>

<details>
<summary><strong>Por que o FFprobe lê um arquivo local</strong></summary>

Passar a URL ao FFprobe falhava no AppImage, cujo FFmpeg não inclui
TLS, e mantinha a conexão fora do bloqueio de rede do Python.
A inspeção passou a buscar os bytes sob o mesmo bloqueio da consulta.
Nos ensaios no computador, o custo ficou em cerca de 0,2 s por fluxo.

</details>

#### Antes de publicar

FFprobe no computador e MediaExtractor no Android conferem a saída
pelo formato pedido, inclusive para vídeo sem áudio. A reprodução depende
do suporte do player.

### Playlists

A consulta usa `extract_flat` do yt-dlp para listar os vídeos sem
resolver os formatos de cada um. O limite é de 1.000 itens (até dez
páginas do YouTube). Se o total informado for maior do que a lista,
a resposta vem como parcial e a interface avisa.

Cada vídeo escolhido vira uma tarefa comum, com cancelamento, repetição
e recuperação próprios. O grupo fica em `grupos` no SQLite, ou nos
campos `grupo` e `posicao` dos registros do Android. Veja a
[sequência de uso](../usuario/uso.md#playlists-do-youtube).

**Qualidade.** O pedido `mp4-ate-N` ou `mp4-max-N` no computador, ou `ate-N`
no Android, escolhe a maior qualidade permitida até o limite. A saída registra
`formato_efetivo` ou `opcaoEfetiva`.

#### O que a fila garante

- Criar uma playlist grava o grupo e todas as tarefas numa transação
  (computador) ou numa única gravação de `registros.json` (Android).
- O resumo do grupo é derivado das tarefas (tentativa atual de cada
  item), não guardado à parte.
- Cancelar a playlist cancela as tarefas ativas dela e as pendentes, sem
  tocar nas concluídas nem em tarefas de fora.
- "Repetir itens" cria novas tentativas só para falhas, canceladas e
  interrompidas, na mesma posição.
- Vídeo repetido na playlist aparece desmarcado, apontando para a primeira ocorrência.
- Vídeos já baixados num formato equivalente são pulados, a menos que o usuário peça para baixar de novo. Recortes não contam
  como mídias inteiras.
- Para `mp4-max-N`, um arquivo abaixo do limite só equivale se também veio de uma busca pela maior qualidade até N ou mais.
- No computador, o arquivo precisa passar pela validação de publicação, e posições duplicadas não são aceitas na criação de um
  grupo.
- Playlists e tarefas avulsas compartilham a ordem de publicação.
  Uma tarefa de outra origem pode passar na frente quando a primeira está
  em espera ou já tem dois downloads em andamento.

### Novas origens

Para acrescentar uma plataforma no futuro:

1. Listar os tipos de endereço reais (vídeo, link curto oficial,
   formas móveis) e os que devem ser recusados (perfil, foto, coleção).
2. Escrever a validação e a forma canônica em `origens.py` e
   `Origens.kt`, com testes de endereços válidos, inválidos e de domínios
   parecidos.
3. Avaliar o extrator do yt-dlp com conteúdo público autorizado: se
   funciona sem login, que redirecionamentos faz e de quais domínios vêm
   fluxos e miniaturas. Nomes dos extratores em `allowed_extractors`.
4. Mapear os metadados que a origem fornece; o que faltar fica nulo.
5. Verificar formatos e codecs reais (FFprobe nos fluxos), inclusive os
   não declarados.
6. Registrar tratamentos específicos só se necessário (cookies de
   extração, como no TikTok, exigem baixar na mesma instância do yt-dlp).
7. Integrar a interface: símbolo no sprite (`index.html`) e em
   `OrigensVisual.kt`, instrução e exemplo no registro.
8. Testar consulta e download reais nas duas plataformas.
9. Atualizar o README (origens aceitas), este documento, o guia de uso (diferenças entre plataformas),
   `docs/transparencia/licencas.md` (ícone) e o CHANGELOG.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

**Veja também**

[![Desenvolvimento: desktop com Python e FastAPI](../assets/marca/cartoes/desenvolvimento.svg)](../engenharia/desenvolvimento.md)
[![Testes e homologação: resultados por versão](../assets/marca/cartoes/testes.svg)](../engenharia/testes.md)
[![Projeto Android: Kotlin e Jetpack Compose](../assets/marca/cartoes/android.svg)](../../android/README.md)
