<sub>[Documentação](../README.md) › Engenharia</sub>

# Arquitetura

Como o MediaFlow é organizado: componentes, contratos, persistência e as decisões que os
explicam. No computador (Linux e Windows 10 ou 11 x64), uma interface web servida
localmente; no Android, um app nativo. O processamento ocorre no dispositivo; consulta e
transferência dependem da rede.

## Visão geral

<img src="../assets/ilustracoes/arquitetura-componentes.svg" width="860" alt="Visão conceitual dos componentes desktop e Android e sua persistência local">

No computador, a API local atende o navegador e o runtime coordena o supervisor e o
worker; a fila persiste em SQLite. No Android, a interface Compose usa a Biblioteca, o
serviço de fila e registros JSON, e a reprodução tem um serviço próprio. As duas
plataformas usam yt-dlp e FFmpeg, acessam as origens de mídia e, opcionalmente, consultam
o GitHub para avisar de versões novas.

<img src="../assets/ilustracoes/arquitetura-fluxo.svg" width="860" alt="Fluxo conceitual de consulta, fila, transferência, processamento, validação, publicação e biblioteca">

O fluxo normal é comum às duas plataformas; estados, cancelamento, falhas e recuperação
têm contratos próprios em cada uma.

## Decisões vigentes

| Decisão | Motivo |
| --- | --- |
| Monólito modular Python/FastAPI | Um serviço local, contratos explícitos e baixa infraestrutura operacional. |
| HTML, CSS e JavaScript nativos | Interface utilitária sem dependência de um framework de frontend. |
| yt-dlp + FFmpeg/FFprobe | Reutilização do extrator, processamento e inspeção do arquivo final. |
| MP4 H.264/AAC, MP3 320 kbps | Escopo reduzido e compatibilidade pretendida. |
| Recorte local sem recodificação do trecho | Reaproveita o arquivo baixado e validado. A duração é conferida com tolerâncias; o MP4 pode começar antes do ponto solicitado. |
| Entidades e eventos imutáveis | Invariantes explícitas e troca de informações por snapshots. |
| SQLite via sqlite3 | Persistência local com transações, sem servidor de banco ou ORM. |
| Um worker supervisionado por vez | Isolamento e cancelamento de subprocessos com os mecanismos de cada sistema. |
| REST + polling | Acompanhamento simples da fila, sem WebSocket ou SSE. |

Versões e pacotes estão em [Distribuição](distribuicao.md); a compilação, em
[Compilação](compilacao.md).

## Componentes atuais

| Componente em `desktop/src/mediaflow/` | Responsabilidade |
| --- | --- |
| `__main__.py` | Comando `mediaflow`, seleção da porta, detecção de instância e abertura do navegador com sessão local. |
| `app.py` | Composição da aplicação FastAPI e ciclo de vida do runtime. |
| `desktop_windows.py` | Ícone da bandeja do Windows, abertura da interface e encerramento do servidor nas instalações gráficas. |
| `api/middleware.py`, `dependencias.py`, `representacao.py` | Proteção HTTP, dependências de rotas e representação pública das tarefas. |
| `api/rotas/pagina.py`, `sistema.py`, `atualizacao.py`, `midia.py`, `downloads.py`, `playlists.py` | Página e arquivos estáticos, diagnóstico e configurações, aviso de versão nova, consulta de mídia, fila e arquivos, playlists. |
| `schemas/` | Contratos Pydantic de mídia, formatos e downloads. |
| `domain/tarefas.py`, `eventos.py` | Identidade, invariantes e estados da tarefa, trecho escolhido, eventos e agregação local de progresso. |
| `repositories/tarefas.py` | Persistência, reserva FIFO e recuperação transacional. |
| `services/motor/` | Origens em `origens.py`, consulta em `media.py`, catálogo em `formatos.py`, inspeção de codecs em `sondagem.py`, bloqueio de rede em `rede.py`, execução em `download.py`, trecho em `recorte.py`, hooks em `telemetria.py` e classificação em `falhas.py`. |
| `services/execucao/` | `supervisor.py` reserva, cancela, publica e recupera tarefas. `worker.py` roda o motor em processo isolado. `runtime.py` integra o loop à API. `processos_windows.py` gerencia o bloqueio de arquivo, os Job Objects e o pipe no Windows. |
| `services/infraestrutura/` | `configuracao.py` e `arquivos.py` cuidam do destino e da resolução dos arquivos. `prontidao.py` fornece diagnósticos e avisos. `registro.py` mantém o log. `atualizacao.py` consulta as versões publicadas e guarda a decisão da pessoa em `atualizacao.json`. `privado.py`, `privado_windows.py` e `sessao.py` protegem os dados e o acesso local. |
| `static/` | HTML, folhas CSS e módulos JavaScript nativos para origens, consulta, trecho, playlists, fila, Biblioteca, notificações, configurações e player. |

### Interface web

| Módulo em [`desktop/src/mediaflow/static/js/`](../../desktop/src/mediaflow/static/js/) | Responsabilidade |
| --- | --- |
| `downloads.js` | Estado da fila, ações, expansão de grupos e polling. |
| `fila-apresentacao.js` | Progresso, rótulos, estados e contagem dos itens de playlists. |
| `biblioteca.js` | Estado da biblioteca, filtros, seleção e ações. |
| `biblioteca-item.js` | Renderização e interações de cada item. |
| `miniatura.js` | Componente compartilhado de miniatura. |

A biblioteca não depende do controlador de downloads: cada um mantém seu estado e suas
operações, e a renderização fica nos módulos de apresentação.

## Contratos e invariantes

A tarefa começa pendente, com UUID próprio e timestamps UTC. A evolução
normal é pendente → preparando → baixando → processando → concluido.
Os estados falhou, cancelado e interrompido são terminais; o cancelamento
ativo passa por cancelando. Uma nova tentativa cria outra tarefa.

A repetição aceita apenas falhou, cancelado e interrompido ainda não
arquivados. Numa única transação, a original é arquivada (condicionada à
revisão) e a nova tarefa pendente é inserida com URL, formato, título,
miniatura e duração da original. A original permanece intacta no histórico; o
arquivamento impede tentativas duplicadas, inclusive concorrentes.

O motor aceita o identificador da tarefa e um callback opcional. Quando
identificado, o resultado fica em destino/<uuid em hex>/media.mp4 ou
media.mp3 na área temporária do motor; o diretório final não pode ser
sobrescrito. O supervisor publica com nome seguro derivado do título.

Eventos do motor: preparando, baixando e processando. São numerados por
execução, com timestamps UTC. O supervisor valida sequência,
identidade e transições e confirma resultados terminais. O motor não
decide se o cancelamento solicitado foi efetivado.

O percentual mede bytes dos fluxos previstos, não tempo total da tarefa.
Tamanho desconhecido ou estimativa ultrapassada resulta em progresso
indeterminado. Estimativas revistas podem reduzir o percentual.
100% de transferência não significa arquivo finalizado; processamento e
validação continuam. O ETA descreve apenas a transferência.

## Persistência SQLite (schema 8)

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

A criação inicial produz o schema 8 e as migrações 1 → 2 → 3 → 4 → 5 → 6 → 7 → 8 são
transacionais. Bancos atualizados
não devem ser abertos por versões anteriores; preserve uma cópia antes
de instalar caso precise retornar à versão antiga.

### Idempotência de criação (computador)

Os POSTs de downloads e playlists aceitam o cabeçalho opcional `Idempotency-Key` (UUID
v4). O recibo guarda a chave, o tipo da operação, o SHA-256 do corpo validado e as
identidades e contagens do resultado, sem copiar títulos, URLs ou outros campos do
pedido. A tarefa ou o lote e o recibo são gravados na mesma transação `BEGIN IMMEDIATE`.

Reenvios da mesma chave e corpo recuperam a identidade da operação, com os estados
atuais; uma chave associada a outro tipo ou corpo retorna 409. Se a tarefa já tiver sido
excluída, retorna 410, sem recriá-la. Mesmo uma playlist com zero itens novos recebe
recibo. Chaves distintas representam operações independentes; clientes antigos sem o
cabeçalho mantêm o comportamento anterior.

Os recibos são locais, persistem após reiniciar e não expiram
automaticamente. A interface mantém a chave de pedidos sem confirmação
em memória da aba (até 100 por tipo), sem escrever os links em
armazenamento do navegador. Reenviar o mesmo corpo na mesma aba reutiliza
a chave; recarregar/fechar a página perde essa associação. Antes de
repetir um pedido de resultado incerto depois de reabrir, confira a fila.
Não há reenvio automático. Esta proteção não coordena abas distintas.

### Trecho

Desde a 0.4.0, a API valida o pedido de trecho (`CriarDownload`) e o repositório o
grava; um trecho do início ao fim vira mídia inteira. O supervisor passa o trecho ao
worker como argumento ("150-540" ou "-"), lido de novo por `Trecho.do_argumento`.

`executar_download` baixa a mídia inteira na pasta temporária da tarefa, confere com
`verificar_arquivo`, e `recorte.recortar` mede a duração real (FFprobe), recusa um
trecho fora dela (tolerância de 1 s de arredondamento), recorta com o FFmpeg sem
recodificar (`-ss` antes da entrada e `-c copy`; MP4 com `-avoid_negative_ts make_zero`
e `+faststart`), confere o recorte (os mesmos critérios de formato e a duração esperada)
e o põe no lugar do inteiro com `os.replace`.

Só o trecho é publicado, com o sufixo no nome (`nome_saida`). Falhas usam os códigos
fixos `trecho` e `recorte` (ou `disco`), como o restante do IPC. Uma interrupção durante
o recorte segue a regra de sempre: a recuperação apaga a pasta de trabalho e a tarefa
fica interrompida.

### Conexões, reserva e recuperação

Cada operação abre e fecha sua própria conexão. Escritas usam BEGIN
IMMEDIATE, COMMIT e rollback em erro. A coluna versao começa em zero e
cresce a cada transição; atualizações condicionais rejeitam revisões
obsoletas. O repositório reconstrói a entidade validada e aplica sua
máquina de estados, sem permitir edição arbitrária de atributos.

A reserva seleciona a tarefa pendente mais antiga (timestamp de criação,
com ordem de inserção para empates) e a move atomicamente para preparando.
Um índice único parcial impede mais de uma tarefa ativa, incluindo
cancelando. O repositório não cria workers nem realiza operações de mídia.

A recuperação é explícita e idempotente: estados preparando, baixando,
processando e cancelando são marcados como interrompidos. O supervisor Linux verifica a exclusividade e os grupos de processos
registrados antes de chamar essa operação. A persistência não encerra processos, não retoma arquivos
parciais e não reconcilia arquivos órfãos por conta própria.

### Fila, biblioteca e paginação

A API aceita páginas de até 100 itens. A interface consulta a fila a cada segundo
enquanto a aba está visível, por `GET /api/fila/secoes`: em andamento, na fila,
playlists e com problema, cada uma com o seu limite (`fila`, `problemas`, `playlist`,
até 1.000) e os totais, lidos na mesma transação. Os itens de uma playlist só vêm se ela
estiver em `abertas`.

`falhas_recentes` traz o que falhou nos últimos 15 s, inclusive em playlists recolhidas,
para a interface avisar uma vez cada (`mensagens.js`). `problemas_apos` esconde os
problemas enquanto o "Limpar" pode ser desfeito; depois, `POST
/api/fila/problemas/remover` arquiva os encerrados até `ate`, e o que falhou nesse
meio-tempo fica. `POST /api/fila/problemas/repetir` cria nova tentativa das falhas e
interrompidas fora de playlists. `GET /api/fila` (paginada, em ordem de chegada)
continua na API.

A Biblioteca fica na coluna principal e carrega 24
concluídos por vez ("Carregar mais", também automático perto do fim),
recarregando as páginas já abertas numa atualização. `GET /api/biblioteca`
aceita `tipo` (`video` ou `audio`, pelo prefixo do formato) e `ordem`
(`recentes`, `nome` sem acento nem caixa por uma função SQL própria, ou
`tamanho`).

Ela é atualizada quando muda a assinatura da fila, composta pelos totais,
pelos identificadores e estados do que está em andamento e pela contagem
das playlists. Contagem
e página são lidas na mesma transação; página além do fim é ajustada
para a última. A busca usa casefold do Python registrado no SQLite, pois
LIKE ignora caixa apenas em ASCII, e considera título, nome do arquivo,
formato e URL, nunca o diretório de destino.

### Espaço livre e reinício do supervisor

O motor verifica o espaço livre no destino ao escolher o plano, antes de
qualquer transferência: exige o dobro da estimativa (fluxos de origem e
resultado coexistem até a publicação) mais 64 MiB. A API recusa criar ou
repetir tarefas com 507 quando nem a margem está disponível. A prontidão
emite um aviso não bloqueante quando o destino tem menos de 2 GB livres.

Falha interna no ciclo do supervisor não derruba a aplicação. O runtime
descarta o supervisor com abandonar(): encerra o grupo ativo com SIGKILL
e libera o bloqueio, sem cancelar nem alterar o estado persistido. Um
supervisor novo é criado com espera exponencial (1 s a 60 s, zerada após
60 s estáveis); sua recuperação marca a tarefa em curso como interrompida,
que o usuário pode repetir. Se o grupo sobreviver, o bloqueio herdado
pelo worker impede o reinício até o grupo terminar. /api/motor expõe
reiniciando e reinicios; a interface mostra "Motor reiniciando…".

### Métricas de progresso

As métricas transitórias de progresso permanecem na memória do supervisor.
A API consulta o último evento sem gravar cada hook no
SQLite. A revisão persistida protege as mudanças de estado.

## Execução e supervisão

### Execução no Linux

SupervisorDownloads recebe um repositório e um destino local estável.
ciclo() reserva e monitora a próxima tarefa; executar_ate_ocioso() é
um auxiliar síncrono para testes e execução local. cancelar() registra
cancelando e sinaliza a sessão do worker; a transição para cancelado
ocorre apenas após a saída do processo e confirmação de ausência de
descendentes ativos no grupo. encerrar() cancela a tarefa ativa, preserva
as pendentes e libera o bloqueio somente após a finalização. A
API coordena o loop de vida do supervisor por uma thread dedicada.

Um flock exclusivo por banco impede dois supervisores concorrentes. O worker herda o
descritor de bloqueio e um pipe de controle; inicia somente após o registro do grupo.
Uma thread no worker encerra o grupo se o pipe de controle indicar a perda do
supervisor. O IPC de eventos usa um pipe separado em JSON, com validação de UUID,
sequência, estado e resultado.

A ordem dos eventos e as transições são verificadas; eventos duplicados ou antigos são
descartados. Um watchdog encerra o grupo do worker após 10 minutos sem mensagens de
atividade e sem mudança nos arquivos da tarefa, e a registra como interrompida. Uma
pausa longa entre ciclos (computador suspenso) zera a contagem. Ao encerrar o MediaFlow,
a tarefa ativa também fica interrompida.

Falhas atravessam o IPC somente como código (CodigoFalha): o worker
classifica a exceção percorrendo causa, contexto e exc_info do yt-dlp;
o supervisor converte o código em mensagem por tabela própria. Código
desconhecido é violação de protocolo. O texto bruto do extrator, com
URLs e identificadores, nunca é persistido nem chega à API. A consulta
de metadados usa a mesma classificação.

A área de trabalho destino/.mediaflow-work/<uuid> contém o marcador da execução (banco,
boot ID e grupo), gravado com fsync. Na inicialização, um marcador ausente ou cortado
(queda de energia) conta como execução interrompida se nenhum processo usa a área;
marcadores de outro banco ou grupos ainda vivos bloqueiam a recuperação.

No Windows, as áreas são cedidas ao usuário, e o arquivo publicado herda as permissões
do destino; uma área sem acesso é trocada por .mediaflow-work-2 ou -3. A recuperação não
envia sinais para grupos antigos de identidade incerta. Após confirmar a ausência de
execução, estados ativos são marcados interrompidos e os temporários identificados são
removidos.

O motor produz o arquivo na área de trabalho da tarefa. Após a saída
com sucesso, o supervisor confere o resultado e publica por hard link
no destino/<uuid>/<nome seguro>.ext, sem sobrescrever. A origem permanece até
a transição concluido persistida. Em recuperação de publicação sem
commit, apenas o link comprovadamente pertencente à execução é removido;
arquivos alheios e tarefas concluídas são preservados.

O cancelamento usa SIGTERM e SIGKILL se necessário. A implementação
usa /proc, flock, sessão POSIX, sinais e hard links; requer Linux e
sistema de arquivos com suporte a hard links. A pasta de destino não
deve mudar entre uma execução interrompida e a recuperação. Diretórios
vazios sem prova de publicação podem permanecer após uma queda na
janela de criação do diretório final. Os testes de recuperação provocam
o encerramento abrupto de processos.

### Execução no Windows

O supervisor mantém um bloqueio exclusivo por banco com `msvcrt.locking`.
O worker só começa após a gravação do marcador com o UUID do Job Object
e a associação do processo a esse Job. O pipe de eventos usa um handle
herdado pelo worker. O cancelamento termina o Job inteiro, incluindo FFmpeg.
Se o supervisor cai, o fechamento do seu handle termina a árvore de
processos. Na reinicialização, a limpeza aguarda a ausência de processos
ativos no Job registrado. A publicação também usa hard links no Windows.

O diretório padrão é `%LOCALAPPDATA%\MediaFlow`. A ACL NTFS restringe
os dados ao usuário atual e à conta SYSTEM. A pasta escolhida para os
downloads precisa aceitar hard links. A API abre essa pasta no Explorer.

## Integração web

O lifespan cria RuntimeDownloads e encerra sua thread antes do shutdown.
O loop chama ciclo() a cada 100 ms, sem executar downloads na thread HTTP.
Os endpoints consultam o repositório e o último evento do supervisor.
A interface consulta a fila a cada segundo enquanto a aba está visível,
preserva os elementos DOM por UUID e mantém métricas indeterminadas
quando indisponíveis. A API normaliza
URLs, valida o formato sintaticamente e não confia em título/miniatura
como prova de identidade da mídia: são metadados de apresentação. O
motor revalida disponibilidade do formato na execução.

A consulta de metadados tem limite de 45 s no servidor. O navegador
interrompe a espera após 60 s, cobrindo também uma API sem resposta.

O arquivo final é entregue pelo endpoint
`GET /api/downloads/{id}/arquivo`. O servidor verifica estado, caminho
esperado, tamanho e ausência de links simbólicos nos níveis relevantes.
A resposta padrão é um anexo. Com `?reproduzir=true`, o servidor usa
entrega inline, tipo MP4 ou MP3 e suporte a requisições Range para o player
nativo da Biblioteca.

A proteção HTTP exige cliente loopback, host local e origem compatível.
No Linux, o diretório dedicado de dados tem modo `0700`. Banco,
configuração, registros e `sessao.token` são arquivos privados com modo
`0600`. No Windows, a proteção usa ACLs NTFS para o usuário e SYSTEM.
Os arquivos de mídia seguem as permissões do destino escolhido.

O comando `mediaflow` abre a página com o token de `sessao.token`.
O servidor troca o token por um cookie `HttpOnly` e `SameSite=Strict`
e redireciona para a URL sem o token. O token persiste entre reinícios e
também pode ser enviado como credencial Bearer. As rotas de vida,
identificação e arquivos estáticos são públicas em loopback. A sessão
protege o acesso entre usuários locais. Execute Uvicorn em 127.0.0.1,
sem proxy headers e com um único worker.

Os cenários de integração em Chromium e seus comandos estão em
[Desenvolvimento — testes do computador](desenvolvimento.md#testes-do-computador).

## Aceite e apresentação inicial

A distribuição oficial usa o documento de [termos e privacidade](../transparencia/termos-e-privacidade.md)
com versão própria e SHA-256 sobre o texto exibido. O desktop lê a cópia
empacotada pela API local. O Android incorpora os mesmos bytes nos assets.
O aceite é um JSON local gravado atomicamente com versão, hash e horário
UTC. O perfil da tela Sobre é persistido em outro arquivo.

A API desktop exige aceite para consulta, criação de tarefas e playlists
e repetições, depois da validação de sessão e CSRF. O runtime usa o mesmo
estado para autorizar a reserva da próxima tarefa. No Android, a
Biblioteca verifica o aceite antes dessas operações e o serviço da fila
confere de novo ao iniciar. A recuperação de arquivos locais continua
disponível antes do aceite.

No Android, a ordem é abertura do sistema, termos se necessários, Sobre
se habilitado e interface principal. As permissões nativas só são
solicitadas depois disso. A sessão de primeiro plano distingue retornos
de seletores, troca de tema e rotação. No desktop, a aba mantém o
encerramento da tela Sobre durante a sessão e o perfil local mantém a
preferência de ocultação.

## Produto local

**Instâncias e abertura.** O lançador procura uma instância na porta escolhida ou nas 20
seguintes à 8000. Se saudável e da mesma versão, abre outra aba. Uma versão diferente ou
não saudável é encerrada de forma autenticada; uma instância com download ativo é
preservada. Portas de outros programas são contornadas, salvo escolha explícita.

No Linux, versões legadas podem receber SIGTERM apenas se o processo pertencer ao
usuário e for identificado como MediaFlow. No Windows, a bandeja atende versões
anteriores sem rota de encerramento. O lançador Windows espera até 8 s pelo processo e
registra falhas em `logs/abertura.log`.

**Diagnóstico.** A API fornece erros em JSON e a página de abertura,
instruções em caso de falha. `GET /api/diagnostico` e
`mediaflow --relatorio` incluem versões, dependências e até 200 linhas
de log, com redução de dados identificáveis. Revise antes de compartilhar.
O ícone usa a versão na URL para evitar cache antigo.

**Atualizações.** A API mantém estado local e verifica versões públicas
quando permitido, após o aceite. O intervalo automático é de 24 h,
inclusive após falha; o horário da tentativa precisa ser persistido.
A consulta manual pode retornar 503. Adiamento: 7 dias; instalação ainda
não confirmada: lembrete após 1 dia. O Android segue as mesmas regras.
Veja [distribuição](distribuicao.md#atualizações).

**Destino e arquivos.** A configuração é atômica, sob lock exclusivo;
a alteração exige fila ociosa e temporários vazios. O destino deve
pertencer ao usuário e suportar escrita e hard links. Se indisponível,
novos downloads ficam bloqueados até reconectar ou escolher outro destino.
A publicação sanitiza o título e preserva a pasta UUID. Registros
legados continuam apontando para os destinos anteriores, sem mover
arquivos automaticamente. A API confere caminho, nome, UUID, tamanho,
tipo e ausência de redirecionamentos antes de entregar ou excluir mídia.

**Fila.** Concluídos deixam a apresentação após 5 s e a API após 10 s,
sem remoção do histórico. Falhas do mesmo pedido em 24 h provocam aviso
na segunda e arquivamento na terceira; falhas externas ao link não contam.
O arquivamento é persistido e reversível para concluídos; não apaga mídia.
Com a aba oculta, a consulta ocorre a cada 5 s apenas com download ativo
e notificações autorizadas. `GET /api/atividade` alimenta as notificações.

**Biblioteca.** A exclusão aceita até 100 IDs concluídos. O registro é
apagado primeiro; só o arquivo reconhecido é removido. Um arquivo alterado
fora do programa permanece no disco. A interface aguarda 7 s para desfazer
antes de enviar a exclusão, inclusive ao fechar a página. A paginação
manual prevalece sobre consultas periódicas, e respostas antigas são
descartadas. **Abrir pasta** usa apenas o destino configurado.

**Prontidão.** FFmpeg, FFprobe, Node, libmp3lame e acesso ao destino
são verificados, com cache de 30 s para dependências. Sem prontidão,
novas tarefas não são aceitas nem reservadas. As ativas continuam
supervisionadas. O diagnóstico não comprova disponibilidade das origens.

## Segurança

O [modelo de proteção](../../SECURITY.md) resume o que o MediaFlow protege; os detalhes
estão nas seções de [integração web](#integração-web) (sessão, CSRF e permissões dos
arquivos), [política de downloads](#política-de-downloads-e-autorizações) (destino
autorizado), [música](#música) (serviço exportado) e
[bloqueio de conexões](#bloqueio-de-conexões-à-rede-local). Completam esse quadro:

- **Origem das requisições:** o servidor recusa `Host` que não seja local (proteção contra
  DNS rebinding) e `Origin` ou `Sec-Fetch-Site` de outros sites.
- **Ações que alteram estado:** exigem sessão, corpo JSON e o cabeçalho `X-MediaFlow: 1`.
- **Content-Security-Policy:** todas as respostas do computador só aceitam scripts e
  estilos do próprio servidor; `/docs` e `/redoc` do FastAPI, que carregariam scripts de
  uma CDN, ficam desligadas. O worker roda em processo separado, sem shell.
- **Trecho:** chega ao worker como argumento validado de novo (`Trecho.do_argumento`, só
  dígitos), o banco recusa trechos incoerentes por restrição própria e as falhas cruzam o
  IPC só como códigos fixos.
- **Android, componentes:** além da tela principal e do serviço de música, só uma
  atividade invisível do Media3 é exportada, e apenas o Bluetooth do sistema pode abri-la
  (exige `BLUETOOTH_PRIVILEGED`).
- **Android, arquivos:** o `FileProvider` expõe só a pasta de mídias e a de diagnóstico, e
  apenas ao app escolhido ao abrir ou compartilhar, com leitura temporária daquele arquivo
  (no Android 8 e 9, também Download/MediaFlow); nunca há `file://` entre apps. Tráfego sem
  TLS é proibido, e backup e transferência entre aparelhos estão desativados.
- **Android, permissões:** o app não pede `MANAGE_EXTERNAL_STORAGE` nem `READ_MEDIA_*`;
  `WRITE_EXTERNAL_STORAGE` vale só no Android 8 e 9 (`maxSdkVersion="28"`). A exportação
  nunca apaga o documento de destino, e a troca de pasta só apaga originais com
  autorização explícita, depois de conferir a cópia por SHA-256.
- **Aviso de versão nova:** a consulta à API pública do GitHub não envia conta nem
  identificador. No computador, redirecionamentos para fora da API são recusados; no
  Android, o host da resposta final é conferido. A resposta tem limite de 4 MB, os dados
  de versão são validados e o endereço de download é montado a partir do repositório
  oficial. Sem conseguir gravar o horário da tentativa, a verificação automática não
  começa.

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
operar em rede ou executar downloads em paralelo.

## Android

O app Android não compartilha código com o computador. As regras são
parecidas (mesmos formatos, fila sequencial, mensagens), mas a
integração com o sistema é outra: serviços em primeiro plano, a pasta do
MediaFlow em Download (MediaStore) ou uma pasta escolhida pelo Storage
Access Framework e sessão de mídia. O runtime Python é embutido via Chaquopy;
não requer uma instalação separada de Python no aparelho.

```text
MainActivity → Aplicativo           ServicoFila (foreground, dataSync)
  ConsultaTela, DownloadsTela,       │ inicia quando há tarefa pendente
  BibliotecaTela, ConfiguracoesTela  │ para ao esvaziar a fila
     │          │                    ▼
     │          └────────►  Biblioteca  ── estado (StateFlow) e fila
     │                         │  Registros   registros.json (gravação atômica)
     │                         │  reconciliar()  ao abrir: registros × arquivos
     │                         │  validarMidia() antes de publicar
     │                         │  recortarTrecho()  inteiro em pendentes/, recorte conferido
     │                         │  Armazem: ArmazemProjeto (MediaStore), ArmazemPasta (SAF)
     │                         │           ou a área interna (arquivos antigos)
     │                         │  migrar() com diário migracao.json
     │                         ▼
     │                       Motor ── Chaquopy ── motor_android.py ── yt-dlp
     │                         │                                   └─ QuickJS-NG (subprocesso)
     │                         └─ FFmpeg + LAME (subprocesso)
     │
     └ Reprodutor (MediaController) ──► ServicoMusica (MediaSessionService, mediaPlayback)
                                          ExoPlayer; resolve faixas pela Biblioteca
```

| Arquivo em [`com/mediaflow/android/`](../../android/app/src/main/java/com/mediaflow/android/) | Responsabilidade |
| --- | --- |
| `biblioteca/Midia.kt` | Estados, tarefa, progresso, trecho pedido |
| `biblioteca/Biblioteca.kt` | Fila sequencial, transferência, recorte, publicação, recuperação, exclusão, exportação, pasta de downloads |
| `MediaFlowApp.kt`, `transferencias/PoliticaMidia.kt` | Inicialização da aplicação e regras de mídia/erros |
| `transferencias/Trecho.kt` | Regras do trecho: máscara e leitura dos tempos, validação, conferência com a duração real, nome do arquivo |
| `transferencias/TrechoTela.kt` | "O que baixar": mídia inteira ou trecho, campos, barra e resumo |
| `ui/Abertura.kt` | Tela de abertura do Android (SplashScreen) e tema da abertura |
| `transferencias/ConsultaTela.kt`, `transferencias/DownloadsTela.kt`, `biblioteca/BibliotecaTela.kt`, `transferencias/PlaylistTela.kt`, `ui/ConfiguracoesTela.kt` | Telas Compose |
| `MainActivity.kt`, `ui/Aplicativo.kt`, `ui/Navegacao.kt`, `ui/AcoesExternas.kt` | Ciclo de vida, coordenação da interface, navegação e integração com outros apps |
| `ui/Estilo.kt`, `ui/Movimento.kt`, `ui/OrigensVisual.kt` | Tokens visuais, símbolos (marca incluída), componentes comuns e animações |
| `armazenamento/Armazenamento.kt` | Interface `Armazem`, cópia conferida por SHA-256, diário e recuperação de migração |
| `armazenamento/Pastas.kt` | Pasta do MediaFlow (`ArmazemProjeto`: MediaStore no Android 10+, arquivo no 8 e 9) e pasta escolhida (SAF): acesso, descrição, espaço livre, permissão persistida; regra de bloqueio |
| `sistema/Permissoes.kt` | Estado das notificações, canal de downloads, sessões em primeiro plano |
| `armazenamento/Autorizacao.kt` | Janelas do Android (notificações; armazenamento no 8 e 9), seletor de pastas em Configurações e a confirmação de transferência |
| `reproducao/Musica.kt` | Controlador da sessão de música (MediaController) e estado mostrado pela interface |
| `reproducao/MusicaTela.kt` | Miniplayer, player e fila de reprodução |
| `ServicoMusica.kt` | `MediaSessionService` com ExoPlayer; filtro de controladores e de faixas; "Encerrar reprodução" nos controles de mídia |
| `biblioteca/Registros.kt` | Formato e gravação de `registros.json`, migração da 0.3.0 |
| `biblioteca/Recuperacao.kt` | Reconciliação conservadora entre registros e arquivos |
| `motor/Validacao.kt` | Conferência da mídia (MediaExtractor) e miniatura |
| `motor/Motor.kt` | Consulta, chamada ao Python, FFmpeg (juntar, converter e recortar), verificação do motor |
| `ServicoFila.kt` | Serviço em primeiro plano e notificação |
| `sistema/Atualizacao.kt`, `ui/AtualizacaoTela.kt` | Aviso de versão nova: consulta, prazos, decisão da pessoa e tela |
| `sistema/Diagnostico.kt` | Registro local de falhas, sanitizado |
| `motor_android.py` | Catálogo de formatos, download das trilhas, mensagens |

### Ciclo de uma tarefa

```text
Pendente → Preparando → Baixando → (Processando) → Disponível
     │           └────── Cancelando → Cancelado
     └→ Cancelado              falha → Falhou     app encerrado → Interrompido
```

1. A transferência grava em `trabalhos/<id>/`. Para o YouTube, o yt-dlp
   baixa uma ou duas trilhas e o FFmpeg junta vídeo e áudio (cópia, sem
   recodificar) ou converte o áudio em MP3.
2. A saída é validada com `MediaExtractor`: existe, não está vazia e tem
   as trilhas esperadas. A miniatura é gerada ainda na pasta de trabalho.
3. Último ponto de cancelamento. Depois dele, a saída é publicada na
   pasta de downloads (a do MediaFlow ou uma escolhida): o documento é
   criado e registrado (URI e SHA-256 da saída) antes de qualquer byte ser
   copiado; a cópia é relida e conferida, e só então o registro passa a
   "Disponível". Sem acesso à pasta, a saída conferida vai para
   `pendentes/<id>.<ext>` e a tarefa espera, sem nunca cair na área
   interna do app por conta própria. (A área interna, `files/midia`, só
   guarda arquivos de versões até a 0.5.2.)
4. `trabalhos/` é apagada ao fim da tarefa e ao abrir o app.

**Trecho.** Com um trecho pedido (`Midia.trechoInicio` e `trechoFim`), a saída
validada do passo 2 vai para `pendentes/<id>.inteiro.<ext>` e o registro passa a apontar
para ela (`fonte`) antes do recorte, gravado em disco.

`planejarRecorte` confere o trecho com a duração real (`MediaMetadataRetriever`),
`Motor.recortar` corta com o FFmpeg do APK sem recodificar, e o recorte passa por
`validarMidia` e pela duração esperada (`recorteConfere`) antes de seguir para o passo
3. Publicado o trecho, o inteiro é apagado.

Ao abrir o app, `recuperarRecortes` devolve à fila as tarefas interrompidas com o
inteiro guardado (o recorte recomeça sem rede), mantém os das tarefas na fila ou que
falharam por espaço, e apaga os das concluídas, canceladas e os inteiros sem tarefa.
Falhas sem conserto por nova tentativa (trecho fora da mídia, recorte inválido) apagam o
inteiro na hora; cancelar, tirar do histórico ou limpar o histórico também. A publicação
no MediaStore tenta o próximo nome livre quando um registro antigo sem arquivo ocupa o
nome.

### Política de downloads e autorizações

`Biblioteca.bloqueioAtual()` é o único ponto que decide se um download
pode começar. Há dois destinos (`Destino`), e o acesso a ambos é sempre o
que o Android concede:

- **Pasta do MediaFlow** (`Destino.Projeto`, o padrão): Download › MediaFlow,
  gravada por `ArmazemProjeto`. No Android 10+, pelo MediaStore
  (`MediaStore.Downloads`, `RELATIVE_PATH`, `IS_PENDING` até a escrita
  terminar), que não exige permissão para arquivos do próprio app e
  renomeia em vez de sobrescrever. No Android 8 e 9, como arquivo comum,
  com `WRITE_EXTERNAL_STORAGE` (`maxSdkVersion="28"`) pedida pela janela
  do Android; os registros guardam `file://` só dessa pasta, e outros apps
  recebem o arquivo pelo `FileProvider`.
- **Pasta escolhida** (`Destino.Pasta`): escolhida no seletor
  (`ACTION_OPEN_DOCUMENT_TREE`) a partir de Configurações, com permissão
  persistida de leitura e escrita (`takePersistableUriPermission`),
  conferida a cada consulta (`persistedUriPermissions`, resposta do
  provedor e `FLAG_DIR_SUPPORTS_CREATE`).

A área interna do app (`files/midia`, `Destino.Padrao`, que só existe para
arquivos antigos) não depende de permissão do sistema e nunca recebe
downloads: guarda temporários, registros, recuperação e arquivos de
versões anteriores.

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

As consultas ao Android (`acessoDaPasta`, `acessoAoProjeto`) podem ser substituídas só
nos testes instrumentados. Na atualização para a 0.5.3, as preferências da confirmação
interna (`destino_confirmado`, `destino_decisao`) são apagadas; desde a 0.5.4, quem não
tem pasta escolhida (`pasta_downloads`) usa a pasta do MediaFlow, e uma pasta já
escolhida continua valendo.

A política nunca troca o destino sozinha: uma pasta escolhida que perdeu o acesso
bloqueia até o usuário escolher outra ou voltar para a pasta do MediaFlow.

#### Janelas de permissão

A interface consome o mesmo estado (`EstadoPasta.bloqueio`): na abertura de cada sessão
em primeiro plano (`Sessoes`, que não conta rotação nem a volta das configurações do
Android), a janela de notificações do Android (13+) ou, no Android 8 e 9, a de
armazenamento; ao enfileirar sem a permissão, a janela abre e a operação continua uma
única vez se for concedida.

Como essa janela é translúcida (o app não passa por `onStart` ao fechá-la), a mudança da
permissão também revalida o estado da pasta.

#### Abertura do aplicativo

A abertura (`Abertura.kt`) é a SplashScreen do Android
(`androidx.core:core-splashscreen`), instalada antes de `super.onCreate` com o tema
`Tema.MediaFlow.Abertura`. Ela fica enquanto `Biblioteca.inicializada` é falso (no
máximo 2 s) e, no Android 12+, até a animação da marca terminar, contada desde o início
do processo (`Process.getStartUptimeMillis`), porque o sistema começa a desenhá-la ao
mostrar a janela, antes do `onCreate`.

A saída é a do sistema: uma saída própria (`setOnExitAnimationListener`) passa a
abertura para a janela do app, e no emulador Android 15 o app aparecia por um quadro
nessa passagem. O estado "abertura concluída" segura as janelas de permissão da primeira
abertura até a saída terminar.

#### Abrir pasta

"Abrir pasta" e "Abrir local do arquivo" usam `ACTION_VIEW` com o
documento da pasta (`com.android.externalstorage.documents`) e o tipo
`vnd.android.document/directory`, atendido pelo gerenciador de arquivos
que o usuário tiver (o Android pergunta quando há mais de um). No Android
8 e 9, o app Arquivos do sistema fecha com erro ao receber uma pasta;
nessas versões o MediaFlow abre a raiz do armazenamento
(`vnd.android.document/root`) e mostra o caminho num Toast.

#### Notificações

Notificações (`Permissoes.kt`): no Android 13+, `POST_NOTIFICATIONS` pela
janela do sistema enquanto ela puder aparecer; a conclusão de que o
Android não a mostra mais combina `shouldShowRequestPermissionRationale`
antes e depois do pedido com a contagem de pedidos, e então a ação vira
abrir as configurações. No Android 8 a 12 só há o estado das notificações
e do canal `downloads`, criado na abertura do app. A notificação da
sessão de música é do Media3 e tem exceção própria do sistema; a fila de
downloads não usa a sessão de mídia para notificar.

### Pasta de downloads e transferência entre pastas

Desde a 0.5.4, a pasta padrão é Download › MediaFlow (`ArmazemProjeto`,
ver a política acima); `files/midia` só guarda arquivos de versões
anteriores. Uma pasta escolhida é uma árvore do Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE`) com permissão
persistida de leitura e escrita; o MediaFlow não usa
`MANAGE_EXTERNAL_STORAGE`. Os registros ganharam campos opcionais
(`documento`, `sha256`, `pendente`), lidos sem mudar a versão do formato:
um registro antigo continua apontando para a área interna.

O estado do acesso é recalculado ao abrir e ao voltar ao app: permissão
persistida, provedor que responde pela pasta e
`FLAG_DIR_SUPPORTS_CREATE`. A localização exibida vem do identificador
do documento (volume e caminho, no provedor do sistema) e da descrição
do volume no `StorageManager`; nenhum caminho é deduzido.

A transferência ao trocar de pasta é sequencial e para no primeiro erro. Para cada
arquivo: o diário (`migracao.json`, gravação atômica) anota a cópia criada; a cópia é
relida e conferida contra o SHA-256 registrado; o registro passa para a cópia; o diário
anota "movido"; e só então o original é apagado, se autorizado.

Na abertura seguinte a uma interrupção, a decisão é tomada pelo que o registro aponta:
registro no original, a cópia (comprovadamente do MediaFlow) sai; registro na cópia, o
original sai só se a remoção tinha sido autorizada. A pasta configurada muda só quando
todos os arquivos chegam. A fila de downloads não começa tarefas enquanto isso.

### Música

O `ServicoMusica` é um `MediaSessionService` do Media3, separado do serviço de
downloads, com ExoPlayer configurado para música (foco de áudio e pausa em
`ACTION_AUDIO_BECOMING_NOISY`). A interface conecta um `MediaController` enquanto está
visível; a música continua sem ela.

O serviço é exportado porque a sessão recebe comandos do sistema, mas `onConnect` só
aceita o próprio app e controladores confiáveis para o Android, e `onAddMediaItems`
troca cada item pelo áudio da biblioteca com o mesmo identificador (os endereços que
chegam de fora são descartados). Um arquivo que falha na reprodução é registrado no
diagnóstico e pulado.

"Encerrar reprodução" é um comando próprio da sessão (`SessionCommand`), oferecido como
botão ao controlador da notificação (e, por ele, aos controles de mídia do sistema no
Android 13+) e tratado em `onCustomCommand`: para o player e esvazia a fila de música. O
ícone pequeno da notificação de mídia é a marca do MediaFlow.

Vídeos não passam pelo player: abrem em outro app por `ACTION_VIEW` com URI `content://`
(FileProvider ou documento da pasta escolhida) e leitura temporária.

### Decisão: persistência dos registros

**Problema.** Até a 0.3.0, os registros ficavam em uma lista JSON dentro
de SharedPreferences, gravada com `apply()` (assíncrono). Ao abrir, uma
falha de leitura virava lista vazia, e o app apagava os arquivos de
`midia/` sem registro e regravava a lista vazia. Havia ainda uma janela
entre publicar o arquivo e gravar o registro.

**Requisitos.** Nunca apagar mídia por falta ou erro de metadados;
sobreviver a encerramento no meio de uma gravação; não sobrescrever um
arquivo ilegível; ler os registros da 0.3.0.

**Solução.** Um arquivo próprio, `registros.json`, com versão de formato,
gravado de forma síncrona: conteúdo em `registros.json.tmp`, `fsync` e
`rename` sobre o anterior. Registros inválidos são preservados como
estavam; um arquivo ilegível é renomeado para o lado, não sobrescrito.
A coordenação com o sistema de arquivos não depende de transação: a
ordem é publicar o arquivo e depois gravar o registro, e a reconciliação
ao abrir trata o intervalo entre os dois (arquivo publicado sem registro
"Disponível" volta como disponível).

**Alternativas.** SQLite (`SQLiteOpenHelper`) e Room dariam transações por registro. Mas
a lista tem dezenas ou centenas de itens, um único processo grava, e o problema real não
era a falta de transação: era interpretar falha de leitura como lista vazia e apagar
arquivos. Uma transação de banco também não tornaria atômica a combinação "mover arquivo
+ gravar registro".

Room acrescentaria processamento de anotações e migrações de esquema sem resolver nenhum
desses pontos. SharedPreferences com `commit()` resolveria a durabilidade, mas, quando o
XML está corrompido, o Android começa vazio e a gravação seguinte apaga o original; com
arquivo próprio, o app controla esse caso.

**Limitações.** Cada mudança de estado regrava o arquivo inteiro na
thread principal (alguns KB; o progresso não é gravado). O `rename` não
sincroniza o diretório; após queda de energia, a reconciliação cobre um
registro sem arquivo ou um arquivo sem registro. Revisar se a biblioteca
passar de alguns milhares de itens, se surgir busca no armazenamento ou
mais de um processo gravando.

### Decisão: Foreground Service em vez de WorkManager

A fila precisa rodar com o app em segundo plano, começar na hora, mostrar progresso e
ser cancelada a qualquer momento. Um serviço em primeiro plano do tipo `dataSync` atende
isso diretamente. O WorkManager agenda o trabalho conforme as restrições do sistema e,
para tarefas longas, também acaba usando um serviço em primeiro plano; não traria
vantagem aqui.

O Android 15+ limita `dataSync` em segundo plano; ver [Segundo
plano](../usuario/segundo-plano.md#no-android). `onTimeout` interrompe a tarefa atual, e
o serviço não é reiniciado pelo sistema (`START_NOT_STICKY`); as pendências recomeçam
quando o app é aberto. Um `PARTIAL_WAKE_LOCK`, só durante a fila e com teto de 6 horas,
reduz a chance de suspensão do processador durante a conversão, mas não elimina as
restrições de rede ou energia do sistema.

### Decisão: Chaquopy, QuickJS-NG, FFmpeg e LAME

O yt-dlp é Python e muda com frequência; reimplementá-lo em Kotlin não é
viável. O Chaquopy embute um Python no APK e permite chamar o yt-dlp
diretamente. O YouTube exige executar JavaScript para liberar os
formatos; o QuickJS-NG é um interpretador pequeno que o yt-dlp aceita e
que compila com o NDK, ao contrário do Node.js. O FFmpeg (com LAME para
MP3) junta as trilhas, converte o áudio e recorta o trecho; foi compilado só com os
componentes necessários. Os executáveis ficam em `nativeLibraryDir`
com nome `lib*.so`, o único lugar de onde um app pode executar binários
a partir do Android 10.

Não há FFprobe no APK. A validação usa o `MediaExtractor` do próprio
Android, que confere o contêiner e as trilhas sem custo de tamanho. Ele
não decodifica o arquivo inteiro: um arquivo truncado depois do
cabeçalho pode passar e falhar no player. Para links diretos, o tamanho recebido é comparado com o anunciado; no YouTube,
o FFmpeg precisa terminar sem erro.

### Cancelamento

Cancelar a coroutine não interrompe código Python nem processos nativos.
Por isso:

- o yt-dlp consulta um sinal de cancelamento a cada atualização de
  progresso e levanta uma exceção própria; durante a extração (antes da
  primeira atualização) e enquanto o QuickJS executa, o cancelamento só
  tem efeito quando essas etapas terminam ou atingem o tempo limite de
  rede (12 s, com novas tentativas);
- o FFmpeg recebe SIGTERM, o app espera até 2 s e, se preciso, SIGKILL;
- a próxima tarefa só começa depois que a anterior terminou de fato
  (`join`), e um `Mutex` impede duas sessões da fila.

### Diferenças em relação ao computador

| Tema | Computador | Android | Motivo |
| --- | --- | --- | --- |
| Persistência | SQLite com schema versionado | `registros.json` | Volume pequeno e um processo; ver decisão acima |
| Links aceitos | Cinco origens | Cinco origens e HTTPS direto | O link direto já existia no Android e não foi levado ao computador |
| Inspeção de codec | Python busca o cabeçalho; FFprobe lê arquivo local | OkHttp busca o cabeçalho e a caixa `moov`; MediaExtractor lê arquivo local | Ferramenta disponível em cada plataforma |
| Qualidade máxima | Sem teto além do H.264 da origem | 1080p | Teto herdado do catálogo Android |
| Validação da saída | FFprobe (codecs, resolução, bitrate) | MediaExtractor (contêiner e trilhas) | FFprobe não vai no APK |
| Pasta de destino | Configurável | Download › MediaFlow (MediaStore) ou pasta escolhida pelo seletor do Android | Sem permissão de todos os arquivos |
| Trecho | Recorte na pasta de trabalho do worker; interrupção apaga tudo e a tarefa fica interrompida | Inteiro guardado em `pendentes/` até publicar; interrupção pode retomar o recorte sem baixar de novo, se o intermediário estiver íntegro | No computador a pasta de trabalho já é limpa pela recuperação; no celular, desligar no meio é comum e baixar de novo custa dados móveis |
| Reprodução | Player embutido na página | Áudio no Media3; vídeo no app do aparelho | Player de vídeo completo é papel do sistema |
| Cancelamento | Árvore de processos (grupo ou Job Object) | Sinal ao Python e SIGTERM/SIGKILL ao FFmpeg | O Android não tem worker em processo separado |
| Nova tentativa | Cria nova tarefa e arquiva a original | Reaproveita a tarefa | As plataformas têm contratos distintos de nova tentativa |
| Diagnóstico | `logs/mediaflow.log` | `diagnostico/registro.log` | Redução de dados identificáveis; revisar antes de compartilhar |

## Origens, extração e playlists

### Registro de origens

Cada plataforma é uma entrada de um registro fechado:
`desktop/src/mediaflow/services/motor/origens.py` no computador e `Origens.kt` mais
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
  → yt-dlp só com os extratores da origem (nunca o genérico)
  → destino após redirecionamentos continua na origem
  → fluxos HTTPS sem DRM, só das CDNs da origem
  → inspeção dos progressivos sem codec declarado
  → catálogo: MP4 H.264+AAC por qualidade, MP3
```

**Decisão: lista fechada e extrator genérico desligado.** O problema era aceitar quatro
plataformas novas sem transformar o MediaFlow em cliente HTTP de endereços arbitrários.
O extrator genérico do yt-dlp segue qualquer página e redirecionamento; com ele, um link
poderia levar a um endereço da rede local. A solução restringe tudo por origem, em três
pontos: o endereço de entrada, o extrator e os hosts dos fluxos.

A consequência no computador é recusar `fb.watch`, `facebook.com/share/…` e `t.co`. No
Android 1.0.0, os links oficiais `fb.watch`, `facebook.com/share/r/…` e
`facebook.com/share/v/…` passam por um resolvedor HTTP separado: até cinco saltos, prazo
de 15 segundos, somente HTTPS nos hosts oficiais, DNS público, sem proxy, sem cookies e
sem redirecionamento automático.

Cada destino é conferido antes da conexão; o extrator recebe apenas a forma canônica de
um vídeo ou Reel. Respostas sem redirecionamento HTTP, login e destinos fora da lista
são recusados. `t.co` continua fora do escopo. O mesmo resolvedor atende aliases
oficiais Instagram `/share/…`, `/share/reel/…` e `/share/p/…`, sem cruzar origens.

No Android, `tiktok.com/t/…` é aceito pelo extrator curto TikTok existente; a identidade
final continua sendo conferida.

### Bloqueio de conexões à rede local

**Decisão: conferir o IP de cada conexão, não só os nomes.** As três restrições acima
valem para nomes, antes da extração. Sem uma checagem no momento da conexão, um
redirecionamento, uma URL indireta entregue pelo extrator ou uma resposta DNS poderiam
levar o yt-dlp a
`127.0.0.1`, à rede local ou a `169.254.169.254`. `allowed_extractors` também não limita
conexões, só quais extratores rodam.

Um proxy próprio ou uma rede isolada seriam desproporcionais para um app local. A
solução usa o próprio Python: `desktop/src/mediaflow/services/motor/rede.py` registra um
audit hook (PEP 578) que, enquanto `somente_internet()` está ativo, recusa o
`socket.connect` para qualquer IP que não seja global (loopback, privados, link-local,
CGNAT, multicast, reservados, IPv6 que embute um desses IPv4: mapeado, 6to4, Teredo,
NAT64).

Como o IP é o já resolvido, redirecionamentos e DNS rebinding são cobertos. Vale para
todas as threads do processo; a consulta e o download (`media.py`, `download.py`) e a
inspeção de codecs rodam dentro dele. Exceções: o `socketpair` emulado do Windows
(conexão interna do asyncio) e os proxies configurados no sistema.

O Android usa o mesmo hook no `motor_android.py` e, para links diretos e miniaturas, o
OkHttp com `DnsPublico` (`Rede.kt`), que só conecta aos endereços aprovados, inclusive
em redirecionamentos. A consequência é que um app rodando atrás de um proxy de rede
local só funciona se o proxy estiver nas variáveis de ambiente. Testes:
`desktop/tests/unit/test_rede.py`, `android/tests`, `RedeTest.kt`.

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

O MP4 produzido pelo motor de plataformas usa H.264 e, quando presente,
AAC. A reprodução depende do suporte do player. As receitas de FFmpeg
não incluem codificador H.264: vídeo em VP9 ou AV1 não é convertido;
MP3 pode estar disponível se houver áudio compatível. Links HTTPS diretos
no Android seguem suas próprias regras de validação.

**Decisão: inspecionar progressivos sem codec declarado.** Nos testes, o Facebook e o
Instagram entregavam o vídeo DASH em VP9 e MP4 progressivos sem codec nem dimensões. A
inspeção mostrou que alguns eram H.264 com AAC (Instagram 720×1280, Facebook 400×224) e
outros VP9 (o `hd` do Facebook). Supor H.264 levaria a downloads recusados; ignorá-los
deixaria Instagram e Facebook só com MP3.

A solução lê o cabeçalho desses fluxos antes de montar o catálogo (até quatro fluxos, 12
s cada, só HTTPS e só da CDN da origem). No computador (`sondagem.py`), o Python busca
com `Range` o começo do arquivo e a caixa `moov` (no início ou pelo deslocamento), sob o
bloqueio de rede, grava um arquivo esparso do mesmo tamanho e o FFprobe lê esse arquivo
local.

A primeira versão passava a URL ao FFprobe; isso falhava no pacote Linux, cujo FFmpeg
não tem TLS (Instagram e Facebook ficavam só com MP3 no AppImage), e deixava a conexão
fora do bloqueio. No Android, o adaptador devolve a lista `sondar`, o Kotlin inspeciona
com o MediaExtractor e chama `catalogar`. O download repete a inspeção para reencontrar
o mesmo plano. O custo medido foi de cerca de 0,2 s por fluxo no computador.

Depois do download, o FFprobe (computador) e o MediaExtractor (Android) ainda conferem o
arquivo segundo as regras do formato solicitado, incluindo o caso de vídeo sem áudio.

A qualidade é o menor lado do vídeo: 1080 tanto para 1920×1080 quanto
para um Short de 1080×1920.

### Playlists

A consulta usa a extração plana do yt-dlp (`extract_flat`), que lista
os vídeos sem resolver os formatos de cada um, até 1.000 itens (dez
páginas do YouTube). Passou disso, ou se vieram menos itens que o total
informado, a resposta sai marcada como parcial e a interface avisa.

**Decisão: playlist como agrupamento de tarefas individuais.** Cada vídeo escolhido vira
uma tarefa comum, com o mesmo fluxo de preparação, transferência, validação, publicação
e recuperação; a playlist é só um grupo (tabela `grupos` no SQLite, campos `grupo` e
`posicao` nos registros do Android). Um processo único que baixasse a playlist inteira
seria opaco para cancelamento, repetição e recuperação.

A qualidade é uma política ("melhor até Np", tarefa com formato `mp4-ate-N` no
computador ou `ate-N` no Android): na hora do download, cada vídeo usa a maior qualidade
disponível até o limite, nunca acima, e a qualidade produzida fica gravada
(`formato_efetivo`, `opcaoEfetiva`).

- Criar uma playlist grava o grupo e todas as tarefas numa transação
  (computador) ou numa única gravação de `registros.json` (Android).
- O resumo do grupo é derivado das tarefas (tentativa atual de cada
  item), não guardado à parte.
- Cancelar a playlist cancela a tarefa ativa dela e as pendentes, sem
  tocar nas concluídas nem em tarefas de fora.
- "Repetir itens" cria novas tentativas só para falhas, canceladas e
  interrompidas, na mesma posição.
- Vídeo repetido na playlist aparece desmarcado, apontando para a
  primeira ocorrência. Vídeos já baixados num formato equivalente são
  pulados, a menos que o usuário peça para baixar de novo. Recortes não
  contam como mídias inteiras; no computador, o arquivo precisa passar pela
  validação de publicação. Posições duplicadas não são aceitas na criação
  de um grupo no computador.
- A fila continua sequencial: uma tarefa por vez, inclusive entre
  playlists e tarefas avulsas.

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
