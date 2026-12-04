# Arquitetura e decisões

Componentes, contratos, persistência e decisões de implementação.

[Visão geral](#visão-geral) ·
[Objetivo](#objetivo) ·
[Decisões](#decisões-vigentes) ·
[Componentes](#componentes-atuais) ·
[Interface web](#interface-web) ·
[Contratos](#contratos-e-invariantes) ·
[Persistência](#persistência-sqlite-schema-7) ·
[Execução](#execução-e-supervisão) ·
[Integração web](#integração-web) ·
[Aceite](#aceite-e-apresentação-inicial) ·
[Produto local](#produto-local) ·
[Limites](#limites-conhecidos-e-critérios-de-engenharia) ·
[Android](#android) ·
[Origens](#origens-extração-e-playlists)

## Visão geral

<p align="center">
<img src="../assets/ilustracoes/arquitetura-componentes.svg" width="760" alt="Visão conceitual dos componentes desktop e Android e sua persistência local">
</p>

No computador, a API local atende o navegador e o runtime coordena o supervisor
e o worker; a fila persiste em SQLite. No Android, a interface Compose usa a
Biblioteca, o serviço de fila e registros JSON. A reprodução tem um serviço
próprio. Ambos usam yt-dlp e FFmpeg, com acesso às origens de mídia e consulta
opcional de atualizações no GitHub. Os diagramas mostram as responsabilidades
principais; os contratos detalhados estão nas seções seguintes.

<p align="center">
<img src="../assets/ilustracoes/arquitetura-fluxo.svg" width="760" alt="Fluxo conceitual de consulta, fila, transferência, processamento, validação, publicação e biblioteca">
</p>

O fluxo normal é comum às duas plataformas. Estados, cancelamento, falhas
e recuperação têm contratos específicos, detalhados nas seções seguintes.

## Objetivo

Aplicação utilitária de mídia local. No computador (Linux e Windows 10
ou 11 x64), uma interface web servida localmente; no Android, um app nativo
descrito na seção [Android](#android). O processamento ocorre no dispositivo;
consulta e transferência dependem da rede.

## Decisões vigentes

| Decisão | Situação | Motivo |
| --- | --- | --- |
| Monólito modular Python/FastAPI | Implementada | Um serviço local, contratos explícitos e baixa infraestrutura operacional. |
| HTML, CSS e JavaScript nativos | Implementada | Interface utilitária sem dependência de um framework de frontend. |
| yt-dlp + FFmpeg/FFprobe | Implementada | Reutilização do extrator, processamento e inspeção do arquivo final. |
| MP4 H.264/AAC, MP3 320 kbps | Implementada | Escopo reduzido e compatibilidade pretendida. |
| Recorte local sem recodificação do trecho | Implementada | Reaproveita o arquivo baixado e validado. A duração é conferida com tolerâncias; o MP4 pode começar antes do ponto solicitado. |
| Entidades e eventos imutáveis | Implementada | Invariantes explícitas e troca de informações por snapshots. |
| SQLite via sqlite3 | Implementada | Persistência local com transações, sem servidor de banco ou ORM. |
| Um worker supervisionado por vez | Implementada | Isolamento e cancelamento de subprocessos com os mecanismos de cada sistema. |
| REST + polling | Implementada | Acompanhamento simples da fila, sem WebSocket ou SSE. |

Docker, Redis, Celery e microserviços não são requisitos. Versões e
pacotes estão em [distribuicao.md](distribuicao.md); a compilação, em
[compilacao.md](compilacao.md).

## Componentes atuais

| Componente em `mediaflow/` | Responsabilidade |
| --- | --- |
| `__main__.py` | Comando `mediaflow`, seleção da porta, detecção de instância e abertura do navegador com sessão local. |
| `app.py` | Composição da aplicação FastAPI e ciclo de vida do runtime. |
| `desktop_windows.py` | Ícone da bandeja do Windows, abertura da interface e encerramento do servidor nas instalações gráficas. |
| `api/middleware.py`, `dependencias.py`, `apresentacao.py` | Proteção HTTP, dependências de rotas e representação pública das tarefas. |
| `api/rotas/pagina.py`, `sistema.py`, `atualizacao.py`, `midia.py`, `downloads.py`, `playlists.py` | Página e arquivos estáticos, diagnóstico e configurações, aviso de versão nova, consulta de mídia, fila e arquivos, playlists. |
| `schemas/` | Contratos Pydantic de mídia, formatos e downloads. |
| `domain/tarefas.py`, `eventos.py` | Identidade, invariantes e estados da tarefa, eventos e agregação local de progresso. |
| `repositories/tarefas.py` | Persistência, reserva FIFO e recuperação transacional. |
| `services/motor/` | Origens em `origens.py`, consulta em `media.py`, catálogo em `formatos.py`, inspeção de codecs em `sondagem.py`, bloqueio de rede em `rede.py`, execução em `download.py`, trecho em `recorte.py`, hooks em `telemetria.py` e classificação em `falhas.py`. |
| `services/execucao/` | `supervisor.py` reserva, cancela, publica e recupera tarefas. `worker.py` roda o motor em processo isolado. `runtime.py` integra o loop à API. `processos_windows.py` gerencia o bloqueio de arquivo, os Job Objects e o pipe no Windows. |
| `services/infraestrutura/` | `configuracao.py` e `arquivos.py` cuidam do destino e da resolução dos arquivos. `prontidao.py` fornece diagnósticos e avisos. `registro.py` mantém o log. `atualizacao.py` consulta as versões publicadas e guarda a decisão da pessoa em `atualizacao.json`. `privado.py`, `privado_windows.py` e `sessao.py` protegem os dados e o acesso local. |
| `static/` | HTML, folhas CSS e módulos JavaScript nativos para origens, consulta, trecho, playlists, fila, Biblioteca, notificações, configurações e player. |

### Interface web

| Módulo em `mediaflow/static/js/` | Responsabilidade |
| --- | --- |
| [downloads.js](../../mediaflow/static/js/downloads.js) | Estado da fila, ações, expansão de grupos e polling. |
| [fila-apresentacao.js](../../mediaflow/static/js/fila-apresentacao.js) | Progresso, rótulos, estados e contagem dos itens de playlists. |
| [biblioteca.js](../../mediaflow/static/js/biblioteca.js) | Estado da biblioteca, filtros, seleção e ações. |
| [biblioteca-item.js](../../mediaflow/static/js/biblioteca-item.js) | Renderização e interações de cada item. |
| [miniatura.js](../../mediaflow/static/js/miniatura.js) | Componente compartilhado de miniatura. |

A biblioteca não depende do controlador de downloads. Os dois mantêm seus
estados e operações; os módulos extraídos concentram a apresentação.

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

## Persistência SQLite (schema 7)

O repositório recebe um caminho local de banco em disco. A inicialização
cria o schema de forma transacional e idempotente, com application_id e
user_version. Versões não suportadas e bancos alheios são rejeitados.
O schema 2 acrescenta título e miniatura opcionais para apresentação.
O schema 3 acrescenta o indicador de arquivamento de concluídos,
independente da máquina de estados. O schema 4 acrescenta a duração da
mídia em segundos, opcional para registros legados. O schema 5 acrescenta
a tabela `grupos` (playlists) e, nas tarefas, `grupo_id`, `posicao` e
`formato_efetivo`. O schema 6 (0.4.0) acrescenta `trecho_inicio` e
`trecho_fim` (segundos inteiros), com restrições no próprio SQLite: os
dois juntos ou nenhum, início ≥ 0, fim depois do início e até 99:59:59.
O schema 7 acrescenta somente a tabela de recibos de criação
(`operacoes`). A criação inicial produz o schema 7 e as migrações
1 → 2 → 3 → 4 → 5 → 6 → 7 são transacionais. Bancos atualizados
não devem ser abertos por versões anteriores; preserve uma cópia antes
de instalar caso precise retornar à versão antiga.

**Idempotência de criação (computador).** Os POSTs de downloads e playlists
aceitam o cabeçalho opcional `Idempotency-Key` (UUID v4). O recibo guarda
a chave, o tipo da operação, o SHA-256 do corpo validado e as identidades
e contagens do resultado, sem copiar títulos, URLs ou outros campos do
pedido. A tarefa ou o lote e o recibo são gravados na mesma transação
`BEGIN IMMEDIATE`. Reenvios da mesma chave e corpo recuperam a identidade
da operação, com os estados atuais; uma chave associada a outro tipo ou
corpo retorna 409. Se a tarefa já tiver sido excluída, retorna 410, sem
recriá-la. Mesmo uma playlist com zero itens novos recebe recibo. Chaves
distintas representam operações independentes; clientes antigos sem o
cabeçalho mantêm o comportamento anterior.

Os recibos são locais, persistem após reiniciar e não expiram
automaticamente. A interface mantém a chave de pedidos sem confirmação
em memória da aba (até 100 por tipo), sem escrever os links em
armazenamento do navegador. Reenviar o mesmo corpo na mesma aba reutiliza
a chave; recarregar/fechar a página perde essa associação. Antes de
repetir um pedido de resultado incerto depois de reabrir, confira a fila.
Não há reenvio automático. Esta proteção não coordena abas distintas.

**Trecho (0.4.0).** A API valida o pedido (`CriarDownload`) e o
repositório o grava; um trecho do início ao fim vira mídia inteira. O
supervisor passa o trecho ao worker como argumento ("150-540" ou "-"),
lido de novo por `Trecho.do_argumento`. `executar_download` baixa a mídia
inteira na pasta temporária da tarefa, confere com `verificar_arquivo`, e
`recorte.recortar` mede a duração real (FFprobe), recusa um trecho fora
dela (tolerância de 1 s de arredondamento), recorta com o FFmpeg sem
recodificar (`-ss` antes da entrada e `-c copy`; MP4 com
`-avoid_negative_ts make_zero` e `+faststart`), confere o recorte (os
mesmos critérios de formato e a duração esperada) e o põe no lugar do
inteiro com `os.replace`. Só o trecho é publicado, com o sufixo no nome
(`nome_saida`). Falhas usam os códigos fixos `trecho` e `recorte` (ou
`disco`), como o restante do IPC. Uma interrupção durante o recorte segue
a regra de sempre: a recuperação apaga a pasta de trabalho e a tarefa fica
interrompida.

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

A API aceita páginas de até 100 itens. A interface consulta a fila a
cada segundo enquanto a aba está visível, por `GET /api/fila/secoes`: em
andamento, na fila, playlists e com problema, cada uma com o seu limite
(`fila`, `problemas`, `playlist`, até 1.000) e os totais, lidos na mesma
transação. Os itens de uma playlist só vêm se ela estiver em `abertas`.
`falhas_recentes` traz o que falhou nos últimos 15 s, inclusive em playlists
recolhidas, para a interface avisar uma vez cada (`mensagens.js`).
`problemas_apos` esconde os problemas enquanto o "Limpar" pode ser
desfeito; depois, `POST /api/fila/problemas/remover` arquiva os encerrados
até `ate`, e o que falhou nesse meio-tempo fica. `POST
/api/fila/problemas/repetir` cria nova tentativa das falhas e
interrompidas fora de playlists. `GET /api/fila` (paginada, em ordem de
chegada) continua na API. A Biblioteca fica na coluna principal e carrega 24
concluídos por vez ("Carregar mais", também automático perto do fim),
recarregando as páginas já abertas numa atualização. `GET /api/biblioteca`
aceita `tipo` (`video` ou `audio`, pelo prefixo do formato) e `ordem`
(`recentes`, `nome` sem acento nem caixa por uma função SQL própria, ou
`tamanho`). Ela é atualizada quando muda a assinatura da fila, composta pelos totais,
pelos identificadores e estados do que está em andamento e pela contagem
das playlists. Contagem
e página são lidas na mesma transação; página além do fim é ajustada
para a última. A busca usa casefold do Python registrado no SQLite, pois
LIKE ignora caixa apenas em ASCII, e considera título, nome do arquivo,
formato e URL, nunca o diretório de destino.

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

Um flock exclusivo por banco impede dois supervisores concorrentes.
O worker herda o descritor de bloqueio e um pipe de controle; inicia
somente após o registro do grupo. Uma thread no worker encerra o grupo
se o pipe de controle indicar a perda do supervisor. O IPC de eventos
usa um pipe separado em JSON, com validação de UUID, sequência, estado
e resultado. A ordem dos eventos e as transições são verificadas; eventos
duplicados ou antigos são descartados. Um watchdog encerra o grupo do
worker após 10 minutos sem mensagens de atividade e sem mudança nos
arquivos da tarefa, e a registra como interrompida. Uma pausa longa entre
ciclos (computador suspenso) zera a contagem. Ao encerrar o MediaFlow, a
tarefa ativa também fica interrompida.

Falhas atravessam o IPC somente como código (CodigoFalha): o worker
classifica a exceção percorrendo causa, contexto e exc_info do yt-dlp;
o supervisor converte o código em mensagem por tabela própria. Código
desconhecido é violação de protocolo. O texto bruto do extrator, com
URLs e identificadores, nunca é persistido nem chega à API. A consulta
de metadados usa a mesma classificação.

A área de trabalho destino/.mediaflow-work/<uuid> contém o marcador
da execução (banco, boot ID e grupo), gravado com fsync. Na inicialização,
um marcador ausente ou cortado (queda de energia) conta como execução
interrompida se nenhum processo usa a área; marcadores de outro banco ou
grupos ainda vivos bloqueiam a recuperação. No Windows, as áreas são cedidas
ao usuário, e o arquivo publicado herda as permissões do destino; uma área
sem acesso é trocada por .mediaflow-work-2 ou -3. A
recuperação não envia sinais para grupos antigos de identidade incerta.
Após confirmar a ausência de execução, estados ativos são marcados
interrompidos e os temporários identificados são removidos.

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

**Lançador e instâncias.** O comando `mediaflow` procura um MediaFlow já
aberto na porta escolhida ou, sem porta escolhida (`--porta` ou
`MEDIAFLOW_PORT`), nas 20 seguintes à 8000. A mesma versão, saudável
(`/api/health` e um arquivo estático respondem), só ganha uma aba nova.
Uma versão diferente, ou uma instância que não responde direito, é
encerrada: primeiro por `POST /api/encerrar` (autorizado pelo token do
diretório de dados; o servidor marca `should_exit` e fecha fila e
supervisor em ordem); em versões sem essa rota, no Linux, por SIGTERM ao
processo dono do socket (procurado em `/proc/net/tcp`), só se for do mesmo
usuário e com `mediaflow` na linha de comando. Uma instância com download
em execução não é encerrada: a aba abre nela, com um aviso. Porta de outro
programa é contornada; com a porta escolhida, o comando sai com erro.
Avisos que a pessoa precisa ver vão para a saída de erro e, sem terminal
(aberto pelo menu), também para `<dados>/logs/aviso.html`, aberto no navegador;
no Windows, um código de saída diferente de zero ainda mostra a janela de
erro do lançador.

**Abertura no Windows.** `MediaFlow.exe` inicia
`mediaflow.abertura_windows` e espera até 8 s: se o processo fechar com
erro sem ter explicado, mostra o código. A entrada só usa a biblioteca
padrão até importar o resto, então uma DLL ausente vira mensagem e
registro em `logs/abertura.log`, incluído no relatório. Uma instância
antiga, sem `POST /api/encerrar`, é fechada pela janela da bandeja. O
dono das pastas de dados pode ser o usuário ou o dono padrão do token
(o grupo Administradores, sem UAC).

**Erros e relatório.** Uma exceção não tratada nunca chega ao navegador
como "Internal Server Error": a página recebe uma explicação com os
próximos passos (mesmo estilo e hash da página de sessão na política de
conteúdo) e a API, um `detail` em JSON. `GET /api/diagnostico` e
`mediaflow --relatorio` produzem o relatório de problema (versão, sistema,
Python, yt-dlp, dependências do motor e até 200 linhas do registro),
com redução de dados identificáveis: pasta pessoal como `~`, nome do usuário,
token e parâmetros de URLs omitidos. Caminhos de URLs e outros dados no
registro podem permanecer. Revise o relatório antes de compartilhá-lo. O índice serve os ícones com `?v=<versão>`, para o
navegador não manter o ícone de uma versão anterior.

O aviso de versão nova usa `GET /api/atualizacao` (o que já se sabe, sem
rede), `POST /api/atualizacao/verificar` (só com os termos aceitos) e
`POST /api/atualizacao` (adiar, ignorar, baixar, ativar ou desativar). A
consulta automática respeita 24 h mesmo após falha e só começa quando o
horário da tentativa foi gravado. A consulta automática não exibe erro;
a manual responde 503 com o motivo. O adiamento vale 7 dias, e
quem baixou e continua na versão antiga é lembrado depois de 1 dia. O Android
segue as mesmas regras em `Atualizacao.kt`.

Configuração do destino em configuracao.json, ao lado do banco, lida
após adquirir o lock exclusivo do supervisor. Alterações são serializadas
com a criação/reserva de tarefas, exigem fila ociosa e área temporária
vazia. O destino deve existir, pertencer ao usuário local e permitir
escrita e hard links; a configuração é substituída atomicamente. Se
o destino salvo não estiver disponível, o servidor abre com um aviso e bloqueia
novos downloads. Ao reconectar o disco, o runtime volta ao destino salvo;
também é possível escolher outra pasta em Configurações. A recuperação após
perda de energia não é garantida.

O arquivo de trabalho continua media.ext; na publicação, o supervisor
sanitiza o título (Unicode, caracteres proibidos, nomes reservados e
limite de bytes), mantendo o UUID como diretório único. Arquivos legados
mantêm seus nomes. A API resolve o arquivo registrado e verifica nome,
UUID, tamanho, tipo e ausência de links simbólicos. Assim a biblioteca
continua acessando arquivos de destinos anteriores. Não há migração,
remoção ou renomeação retroativa de arquivos.

`GET /api/fila` omite as tarefas concluídas há mais de 10 s
(`CONCLUIDAS_NA_FILA`), sem alterar o banco; a interface conta os 5 s
visíveis (`PERMANENCIA_MS`) e as oculta antes. Se uma tarefa termina e sai
entre duas consultas (aba oculta), a interface a consulta por id para emitir
o aviso do sistema. Histórico e arquivos ficam na Biblioteca.

`falhas`, nos itens da fila, conta as falhas do mesmo pedido (link, formato
e trecho) em 24 h (`PERIODO_FALHAS`), zerando a cada sucesso e sem as que não
são do link (`falha_do_link`); com 2 a interface pergunta pela remoção, e com
3 (`FALHAS_PARA_REMOVER`) o supervisor arquiva a tarefa ao registrar a falha.
A contagem segue o link: colado de novo no mesmo dia, sai já na próxima. `POST /api/downloads/remover` (até 100 ids)
arquiva tarefas com falha, canceladas ou interrompidas. O registro não é
apagado: na abertura, uma pasta de trabalho que sobrou sem a sua tarefa
impediria a recuperação.

O arquivamento explícito continua na API, sem botão na interface, e é
persistido no SQLite: `POST /api/downloads/{id}/arquivar` é idempotente e
rejeita tarefas em outros estados com 409; `arquivar-concluidos` arquiva
todas e devolve os `ids`, que `POST /api/downloads/desarquivar` aceita (até
100 por pedido, só concluídas arquivadas).

A exclusão pedida pelo usuário usa `POST /api/biblioteca/excluir` (até
100 ids). Só tarefas concluídas saem: o registro é apagado primeiro e,
depois, o arquivo que `arquivo_publicado` reconhece (nome, pasta da
tarefa, tamanho e ausência de links), com a pasta da tarefa se ficar
vazia. Um arquivo alterado fora do MediaFlow fica no lugar e conta em
`falhas`. A interface espera 7 s com "Desfazer" antes de enviar o pedido
(com `keepalive`, para seguir se a página fechar); nada é apagado antes.
O painel de Configurações altera o destino e a Biblioteca oferece
**Abrir pasta**, que chama `POST /api/destino/abrir`. O servidor passa
apenas o destino já configurado ao gerenciador de arquivos local.

Com a aba oculta, a fila só é consultada se houver download em curso e o
aviso do sistema (Notification API) estiver permitido, a cada 5 s, para
avisar a conclusão; sem isso, a consulta para como antes.

`GET /api/atividade` retorna tarefas recentes concluídas, com falha ou
interrompidas, além dos avisos do motor. A central de Notificações exibe
falhas, interrupções, avisos e problemas de dependências. Os concluídos
aparecem na Biblioteca.

A prontidão verifica a execução de FFmpeg, FFprobe e Node, a presença
de libmp3lame na listagem de encoders e acesso ao destino. Diagnóstico
de dependências em cache por 30 s. Sem prontidão, novas tarefas não
são aceitas nem reservadas; tarefas já ativas continuam supervisionadas.
Isso não comprova disponibilidade de todas as fontes externas.

## Limites conhecidos e critérios de engenharia

- As validações com downloads reais e em cada sistema estão na matriz de
  homologação de [distribuicao.md](distribuicao.md#matriz-de-homologação).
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
- A API exige sessão para as operações com dados do usuário. POSTs
  também exigem JSON e `X-MediaFlow: 1`. Configurações aceita um destino
  validado enquanto a fila está ociosa. `/api/health` indica vida da API.
  `/api/motor` informa o estado do supervisor, das dependências e do
  destino. A aplicação foi projetada para uso local.

As motivações registradas acima são as do momento da implementação. Os
motivos que continuam válidos: um único processo local é simples de
instalar e depurar; o navegador já resolve renderização, acessibilidade
e player; SQLite dá transações sem servidor; e o worker em processo
separado é o que permite cancelar o yt-dlp e o FFmpeg com seus
descendentes sem derrubar a API. Revisar se a aplicação precisar rodar
em rede, atender vários usuários ou executar downloads em paralelo.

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

| Arquivo | Responsabilidade |
| --- | --- |
| [Midia.kt](../../android/app/src/main/java/com/mediaflow/android/Midia.kt) | Estados, tarefa, progresso, trecho pedido |
| [Biblioteca.kt](../../android/app/src/main/java/com/mediaflow/android/Biblioteca.kt) | Fila sequencial, transferência, recorte, publicação, recuperação, exclusão, exportação, pasta de downloads |
| [MediaFlowApp.kt](../../android/app/src/main/java/com/mediaflow/android/MediaFlowApp.kt), [PoliticaMidia.kt](../../android/app/src/main/java/com/mediaflow/android/PoliticaMidia.kt) | Inicialização da aplicação e regras de mídia/erros |
| [Trecho.kt](../../android/app/src/main/java/com/mediaflow/android/Trecho.kt) | Regras do trecho: máscara e leitura dos tempos, validação, conferência com a duração real, nome do arquivo |
| [TrechoTela.kt](../../android/app/src/main/java/com/mediaflow/android/TrechoTela.kt) | "O que baixar": mídia inteira ou trecho, campos, barra e resumo |
| [Abertura.kt](../../android/app/src/main/java/com/mediaflow/android/Abertura.kt) | Tela de abertura do Android (SplashScreen) e tema da abertura |
| [ConsultaTela.kt](../../android/app/src/main/java/com/mediaflow/android/ConsultaTela.kt), [DownloadsTela.kt](../../android/app/src/main/java/com/mediaflow/android/DownloadsTela.kt), [BibliotecaTela.kt](../../android/app/src/main/java/com/mediaflow/android/BibliotecaTela.kt), [PlaylistTela.kt](../../android/app/src/main/java/com/mediaflow/android/PlaylistTela.kt), [ConfiguracoesTela.kt](../../android/app/src/main/java/com/mediaflow/android/ConfiguracoesTela.kt) | Telas Compose |
| [MainActivity.kt](../../android/app/src/main/java/com/mediaflow/android/MainActivity.kt), [Aplicativo.kt](../../android/app/src/main/java/com/mediaflow/android/Aplicativo.kt), [Navegacao.kt](../../android/app/src/main/java/com/mediaflow/android/Navegacao.kt), [AcoesExternas.kt](../../android/app/src/main/java/com/mediaflow/android/AcoesExternas.kt) | Ciclo de vida, coordenação da interface, navegação e integração com outros apps |
| [Estilo.kt](../../android/app/src/main/java/com/mediaflow/android/Estilo.kt), [Movimento.kt](../../android/app/src/main/java/com/mediaflow/android/Movimento.kt), [OrigensVisual.kt](../../android/app/src/main/java/com/mediaflow/android/OrigensVisual.kt) | Tokens visuais, símbolos (marca incluída), componentes comuns e animações |
| [Armazenamento.kt](../../android/app/src/main/java/com/mediaflow/android/Armazenamento.kt) | Interface `Armazem`, cópia conferida por SHA-256, diário e recuperação de migração |
| [Pastas.kt](../../android/app/src/main/java/com/mediaflow/android/Pastas.kt) | Pasta do MediaFlow (`ArmazemProjeto`: MediaStore no Android 10+, arquivo no 8 e 9) e pasta escolhida (SAF): acesso, descrição, espaço livre, permissão persistida; regra de bloqueio |
| [Permissoes.kt](../../android/app/src/main/java/com/mediaflow/android/Permissoes.kt) | Estado das notificações, canal de downloads, sessões em primeiro plano |
| [Autorizacao.kt](../../android/app/src/main/java/com/mediaflow/android/Autorizacao.kt) | Janelas do Android (notificações; armazenamento no 8 e 9), seletor de pastas em Configurações e a confirmação de transferência |
| [Musica.kt](../../android/app/src/main/java/com/mediaflow/android/Musica.kt) | Controlador da sessão de música, miniplayer, player e fila de reprodução |
| [ServicoMusica.kt](../../android/app/src/main/java/com/mediaflow/android/ServicoMusica.kt) | `MediaSessionService` com ExoPlayer; filtro de controladores e de faixas; "Encerrar reprodução" nos controles de mídia |
| [Registros.kt](../../android/app/src/main/java/com/mediaflow/android/Registros.kt) | Formato e gravação de `registros.json`, migração da 0.3.0 |
| [Recuperacao.kt](../../android/app/src/main/java/com/mediaflow/android/Recuperacao.kt) | Reconciliação conservadora entre registros e arquivos |
| [Validacao.kt](../../android/app/src/main/java/com/mediaflow/android/Validacao.kt) | Conferência da mídia (MediaExtractor) e miniatura |
| [Motor.kt](../../android/app/src/main/java/com/mediaflow/android/Motor.kt) | Consulta, chamada ao Python, FFmpeg (juntar, converter e recortar), verificação do motor |
| [ServicoFila.kt](../../android/app/src/main/java/com/mediaflow/android/ServicoFila.kt) | Serviço em primeiro plano e notificação |
| [Atualizacao.kt](../../android/app/src/main/java/com/mediaflow/android/Atualizacao.kt), [AtualizacaoTela.kt](../../android/app/src/main/java/com/mediaflow/android/AtualizacaoTela.kt) | Aviso de versão nova: consulta, prazos, decisão da pessoa e tela |
| [Diagnostico.kt](../../android/app/src/main/java/com/mediaflow/android/Diagnostico.kt) | Registro local de falhas, sanitizado |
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

**Trecho (0.5.6).** Com um trecho pedido (`Midia.trechoInicio` e
`trechoFim`), a saída validada do passo 2 vai para
`pendentes/<id>.inteiro.<ext>` e o registro passa a apontar para ela
(`fonte`) antes do recorte, gravado em disco. `planejarRecorte` confere o
trecho com a duração real (`MediaMetadataRetriever`), `Motor.recortar`
corta com o FFmpeg do APK sem recodificar, e o recorte passa por
`validarMidia` e pela duração esperada (`recorteConfere`) antes de seguir
para o passo 3. Publicado o trecho, o inteiro é apagado. Ao abrir o app,
`recuperarRecortes` devolve à fila as tarefas interrompidas com o inteiro
guardado (o recorte recomeça sem rede), mantém os das tarefas na fila ou
que falharam por espaço, e apaga os das concluídas, canceladas e os
inteiros sem tarefa. Falhas sem conserto por nova tentativa (trecho fora
da mídia, recorte inválido) apagam o inteiro na hora; cancelar, tirar do
histórico ou limpar o histórico também. A publicação no MediaStore tenta
o próximo nome livre quando um registro antigo sem arquivo ocupa o nome.

### Política de downloads e autorizações (0.5.4)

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

As consultas ao Android (`acessoDaPasta`, `acessoAoProjeto`) podem ser
substituídas só nos testes instrumentados. Na atualização para a 0.5.3,
as preferências da confirmação interna (`destino_confirmado`,
`destino_decisao`) são apagadas; desde a 0.5.4, quem não tem pasta
escolhida (`pasta_downloads`) usa a pasta do MediaFlow, e uma pasta já
escolhida continua valendo. A política nunca troca o destino sozinha: uma
pasta escolhida que perdeu o acesso bloqueia até o usuário escolher outra
ou voltar para a pasta do MediaFlow. A interface consome o mesmo estado
(`EstadoPasta.bloqueio`): na abertura de cada sessão em primeiro plano
(`Sessoes`, que não conta rotação nem a volta das configurações do
Android), a janela de notificações do Android (13+) ou, no Android 8 e 9,
a de armazenamento; ao enfileirar sem a permissão, a janela abre e a
operação continua uma única vez se for concedida. Como essa janela é
translúcida (o app não passa por `onStart` ao fechá-la), a mudança da
permissão também revalida o estado da pasta.

A abertura (`Abertura.kt`) é a SplashScreen do Android
(`androidx.core:core-splashscreen`), instalada antes de `super.onCreate`
com o tema `Tema.MediaFlow.Abertura`. Ela fica enquanto
`Biblioteca.inicializada` é falso (no máximo 2 s) e, no Android 12+, até a
animação da marca terminar, contada desde o início do processo
(`Process.getStartUptimeMillis`), porque o sistema começa a desenhá-la ao
mostrar a janela, antes do `onCreate`. A saída é a do sistema: uma saída
própria (`setOnExitAnimationListener`) passa a abertura para a janela do
app, e no emulador Android 15 o app aparecia por um quadro nessa passagem.
O estado "abertura concluída" segura as janelas de permissão da primeira
abertura até a saída terminar.

"Abrir pasta" e "Abrir local do arquivo" usam `ACTION_VIEW` com o
documento da pasta (`com.android.externalstorage.documents`) e o tipo
`vnd.android.document/directory`, atendido pelo gerenciador de arquivos
que o usuário tiver (o Android pergunta quando há mais de um). No Android
8 e 9, o app Arquivos do sistema fecha com erro ao receber uma pasta;
nessas versões o MediaFlow abre a raiz do armazenamento
(`vnd.android.document/root`) e mostra o caminho num Toast.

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

A transferência ao trocar de pasta é sequencial e para no primeiro erro.
Para cada arquivo: o diário (`migracao.json`, gravação atômica) anota a
cópia criada; a cópia é relida e conferida contra o SHA-256 registrado;
o registro passa para a cópia; o diário anota "movido"; e só então o
original é apagado, se autorizado. Na abertura seguinte a uma
interrupção, a decisão é tomada pelo que o registro aponta: registro no
original, a cópia (comprovadamente do MediaFlow) sai; registro na cópia,
o original sai só se a remoção tinha sido autorizada. A pasta configurada
muda só quando todos os arquivos chegam. A fila de downloads não começa
tarefas enquanto isso.

### Música

O `ServicoMusica` é um `MediaSessionService` do Media3, separado do
serviço de downloads, com ExoPlayer configurado para música (foco de
áudio e pausa em `ACTION_AUDIO_BECOMING_NOISY`). A interface conecta um
`MediaController` enquanto está visível; a música continua sem ela. O
serviço é exportado porque a sessão recebe comandos do sistema, mas
`onConnect` só aceita o próprio app e controladores confiáveis para o
Android, e `onAddMediaItems` troca cada item pelo áudio da biblioteca com
o mesmo identificador (os endereços que chegam de fora são descartados).
Um arquivo que falha na reprodução é registrado no diagnóstico e pulado.
"Encerrar reprodução" é um comando próprio da sessão (`SessionCommand`),
oferecido como botão ao controlador da notificação (e, por ele, aos
controles de mídia do sistema no Android 13+) e tratado em
`onCustomCommand`: para o player e esvazia a fila de música. O ícone
pequeno da notificação de mídia é a marca do MediaFlow.
Vídeos não passam pelo player: abrem em outro app por `ACTION_VIEW` com
URI `content://` (FileProvider ou documento da pasta escolhida) e
leitura temporária.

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

**Alternativas.** SQLite (`SQLiteOpenHelper`) e Room dariam transações
por registro. Mas a lista tem dezenas ou centenas de itens, um único
processo grava, e o problema real não era a falta de transação: era
interpretar falha de leitura como lista vazia e apagar arquivos. Uma
transação de banco também não tornaria atômica a combinação "mover
arquivo + gravar registro". Room acrescentaria processamento de
anotações e migrações de esquema sem resolver nenhum desses pontos.
SharedPreferences com `commit()` resolveria a durabilidade, mas, quando
o XML está corrompido, o Android começa vazio e a gravação seguinte
apaga o original; com arquivo próprio, o app controla esse caso.

**Limitações.** Cada mudança de estado regrava o arquivo inteiro na
thread principal (alguns KB; o progresso não é gravado). O `rename` não
sincroniza o diretório; após queda de energia, a reconciliação cobre um
registro sem arquivo ou um arquivo sem registro. Revisar se a biblioteca
passar de alguns milhares de itens, se surgir busca no armazenamento ou
mais de um processo gravando.

### Decisão: Foreground Service em vez de WorkManager

A fila precisa rodar com o app em segundo plano, começar na hora, mostrar
progresso e ser cancelada a qualquer momento. Um serviço em primeiro plano
do tipo `dataSync` atende isso diretamente. O WorkManager agenda o
trabalho conforme as restrições do sistema e, para tarefas longas,
também acaba usando um serviço em primeiro plano; não traria vantagem
aqui. O Android 15+ limita `dataSync` em segundo plano; ver
[Segundo plano](../usuario/segundo-plano.md#no-android). `onTimeout`
interrompe a tarefa atual, e o serviço não é reiniciado
pelo sistema (`START_NOT_STICKY`); as pendências recomeçam quando o app
é aberto. Um `PARTIAL_WAKE_LOCK`, só durante a fila e com teto de 6 horas,
reduz a chance de suspensão do processador durante a conversão, mas não
elimina as restrições de rede ou energia do sistema.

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
`mediaflow/services/motor/origens.py` no computador e `Origens.kt` mais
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

**Decisão: lista fechada e extrator genérico desligado.** O problema era
aceitar quatro plataformas novas sem transformar o MediaFlow em cliente
HTTP de endereços arbitrários. O extrator genérico do yt-dlp segue
qualquer página e redirecionamento; com ele, um link poderia levar a um
endereço da rede local. A solução restringe tudo por origem, em três
pontos: o endereço de entrada, o extrator e os hosts dos fluxos. A
consequência é recusar `fb.watch`, `facebook.com/share/…` e `t.co`, que
só o genérico resolve no yt-dlp 2026.11.23; o usuário precisa copiar o
endereço completo. Revisar se o yt-dlp ganhar extratores próprios para
esses links curtos.

### Bloqueio de conexões à rede local

**Decisão: conferir o IP de cada conexão, não só os nomes.** Uma auditoria
mostrou que as três restrições acima valem para nomes, antes
da extração: um redirecionamento, uma URL indireta entregue pelo extrator
ou uma resposta DNS podiam levar o yt-dlp a `127.0.0.1`, à rede local ou a
`169.254.169.254`. `allowed_extractors` também não limita conexões, só
quais extratores rodam. Um proxy próprio ou uma rede isolada seriam
desproporcionais para um app local. A solução usa o próprio Python:
`mediaflow/services/motor/rede.py` registra um audit hook (PEP 578) que,
enquanto `somente_internet()` está ativo, recusa o `socket.connect` para
qualquer IP que não seja global (loopback, privados, link-local, CGNAT,
multicast, reservados, IPv6 que embute um desses IPv4: mapeado, 6to4,
Teredo, NAT64). Como o IP é o já resolvido, redirecionamentos e DNS
rebinding são cobertos. Vale para todas as threads do processo; a consulta
e o download (`media.py`, `download.py`) e a inspeção de codecs rodam
dentro dele. Exceções: o `socketpair` emulado do Windows (conexão interna
do asyncio) e os proxies configurados no sistema. O Android usa o mesmo
hook no `motor_android.py` e, para links diretos e miniaturas, o OkHttp com
`DnsPublico` (`Rede.kt`), que só conecta aos endereços aprovados, inclusive
em redirecionamentos. A consequência é que um app rodando atrás de um
proxy de rede local só funciona se o proxy estiver nas variáveis de
ambiente. Testes: `tests/unit/test_rede.py`, `android/tests`, `RedeTest.kt`.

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

**Decisão: inspecionar progressivos sem codec declarado.** Nos
testes, o Facebook e o Instagram entregavam o vídeo DASH em VP9 e MP4 progressivos sem codec nem dimensões. A
inspeção mostrou que alguns eram H.264 com AAC (Instagram 720×1280,
Facebook 400×224) e outros VP9 (o `hd` do Facebook). Supor H.264 levaria
a downloads recusados; ignorá-los deixaria Instagram e Facebook só com
MP3. A solução lê o cabeçalho desses fluxos antes de montar o catálogo
(até quatro fluxos, 12 s cada, só HTTPS e só da CDN da origem). No
computador (`sondagem.py`), o Python busca com `Range` o começo do arquivo
e a caixa `moov` (no início ou pelo deslocamento), sob o bloqueio de rede,
grava um arquivo esparso do mesmo tamanho e o FFprobe lê esse arquivo
local. A primeira versão passava a URL ao FFprobe; isso falhava no pacote
Linux, cujo FFmpeg não tem TLS (Instagram e Facebook ficavam só com MP3 no
AppImage), e deixava a conexão fora do bloqueio. No Android, o adaptador
devolve a lista `sondar`, o Kotlin inspeciona com o MediaExtractor e chama
`catalogar`. O download repete a inspeção para reencontrar o mesmo plano.
O custo medido foi de cerca de 0,2 s por fluxo no
computador. Depois do download, o FFprobe (computador) e o
MediaExtractor (Android) ainda conferem o arquivo segundo as regras do
formato solicitado, incluindo o caso de vídeo sem áudio.

A qualidade é o menor lado do vídeo: 1080 tanto para 1920×1080 quanto
para um Short de 1080×1920.

### Playlists

A consulta usa a extração plana do yt-dlp (`extract_flat`), que lista
os vídeos sem resolver os formatos de cada um, até 1.000 itens (dez
páginas do YouTube). Passou disso, ou se vieram menos itens que o total
informado, a resposta sai marcada como parcial e a interface avisa.

**Decisão: playlist como agrupamento de tarefas individuais.** Cada
vídeo escolhido vira uma tarefa comum, com o mesmo fluxo de preparação,
transferência, validação, publicação e recuperação; a playlist é só um
grupo (tabela `grupos` no SQLite, campos `grupo` e `posicao` nos
registros do Android). Um processo único que baixasse a playlist inteira
seria opaco para cancelamento, repetição e recuperação. A qualidade é
uma política ("melhor até Np", tarefa com formato `mp4-ate-N` no
computador ou `ate-N` no Android): na hora do download, cada vídeo usa a
maior qualidade disponível até o limite, nunca acima, e a qualidade
produzida fica gravada (`formato_efetivo`, `opcaoEfetiva`).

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
9. Atualizar README (tabela de origens e diferenças), este documento,
   `docs/transparencia/licencas.md` (ícone) e o CHANGELOG.

---

[Documentação](../README.md) · **Próximo: [compilação](compilacao.md)** · [Desenvolvimento](desenvolvimento.md)
