<div align="center">

# Desenvolvimento

Para quem vai manter o MediaFlow: código, execução, testes, diagnóstico e dependências.

[Estrutura](#estrutura-do-projeto) ·
[Executar](#computador-executar-a-partir-do-código) ·
[Testes do computador](#testes-do-computador) ·
[Testes do Android](#testes-do-android) ·
[Diagnóstico](#diagnóstico) ·
[Dependências](#manutenção-das-dependências) ·
[Termos e endereços](#manutenção-dos-termos-e-endereços-oficiais)

</div>

> **Visão geral:** crie um ambiente com Python 3.12 ou mais recente, instale com
> `pip install -e ".[dev]"` e rode `mediaflow`. As decisões estão em
> [Arquitetura](arquitetura.md); os pacotes, em [Compilação](compilacao.md).

## Estrutura do projeto

| Caminho | O que contém |
| --- | --- |
| `mediaflow/__main__.py` | Comando `mediaflow`: diagnóstico, porta, abertura do navegador com a sessão. |
| `mediaflow/app.py` | Montagem do FastAPI: diretório de dados, ciclo de vida, middleware, rotas. |
| `mediaflow/api/middleware.py` | Proteção da API local: loopback, `Host`, `Origin`, sessão, CSP. |
| `mediaflow/api/rotas/` | Rotas: `midia` (consulta), `downloads`, `playlists`, `sistema`, `pagina`. |
| `mediaflow/schemas/` | Contratos da API (Pydantic, `strict`, `extra="forbid"`). |
| `mediaflow/domain/` | Tarefa, estados e transições permitidas. |
| `mediaflow/repositories/tarefas.py` | SQLite: schema, migrações, fila, biblioteca, playlists. |
| `mediaflow/services/execucao/` | Supervisor (fila sequencial, um worker por vez) e worker em subprocesso; Job Objects no Windows. |
| `mediaflow/services/motor/origens.py` | Registro das cinco origens e validação dos endereços. |
| `mediaflow/services/motor/media.py` | Consulta de metadados e playlists com o yt-dlp. |
| `mediaflow/services/motor/formatos.py` | Catálogo de formatos: MP4 H.264+AAC por qualidade, MP3. |
| `mediaflow/services/motor/sondagem.py` | Inspeção de MP4 sem codec declarado. |
| `mediaflow/services/motor/download.py` | Download, verificação do arquivo e publicação. |
| `mediaflow/services/motor/recorte.py` | Trecho: validação, conferência com a duração real e recorte com o FFmpeg. |
| `mediaflow/services/motor/rede.py` | Bloqueio de conexões à rede local. |
| `mediaflow/services/motor/falhas.py` | Classificação de erros em mensagens para o usuário. |
| `mediaflow/static/` | Interface web (HTML, CSS e JavaScript sem build). |
| `android/app/src/main/java/com/mediaflow/android/` | App Android: `Biblioteca.kt` (fila, registros, publicação e recuperação), `Motor.kt` (ponte com o Python e FFmpeg), `Trecho.kt` (regras do trecho), `Pastas.kt` (pasta do MediaFlow e pastas escolhidas), `Abertura.kt`, `Rede.kt`, `Origens.kt` e as telas Compose. |
| `android/app/src/main/python/motor_android.py` | Adaptador do yt-dlp no Android (Chaquopy). |
| `packaging/` | Receitas de Linux, Windows e do motor nativo Android. |
| `tests/` | Testes Python (unit, integração, navegador) e JavaScript (`tests/frontend`). |
| `android/tests`, `android/app/src/test`, `android/app/src/androidTest` | Adaptador Python, testes JVM e instrumentados. |

### Fluxo do computador, em uma frase por etapa

1. `mediaflow` cria o diretório de dados, o token de sessão e sobe o
   Uvicorn em `127.0.0.1`; abre o navegador com o token na URL, que vira
   cookie.
2. A interface chama `POST /api/media/info`; `origens.identificar()`
   valida e normaliza o endereço; `media.py` extrai com o yt-dlp (só os
   extratores da origem, dentro de `somente_internet()`), inspeciona os
   MP4 sem codec e monta o catálogo.
3. `POST /api/downloads` ou `POST /api/playlists` gravam tarefas
   `pendente` no SQLite.
4. O supervisor pega a mais antiga e inicia um worker em subprocesso
   (sessão isolada no Linux, Job Object no Windows); o worker extrai de
   novo, escolhe o plano, baixa em pasta temporária, confere com FFprobe,
   recorta o trecho, se houver (`recorte.py`), e publica em
   `<destino>/<uuid>/`.
5. O supervisor grava o resultado; a interface consulta `/api/fila` e
   `/api/biblioteca`.

### Fluxo do Android

1. `MainActivity` consulta pelo `Motor.kt`, que chama o
   `motor_android.consultar` (Python) e inspeciona os MP4 sem codec com o
   MediaExtractor.
2. `Biblioteca.adicionar` grava a tarefa em `registros.json` (gravação
   atômica) antes de mostrá-la.
3. `ServicoFila` (serviço em primeiro plano) roda `executarFila`: grava
   `Preparando`, chama `motor_android.preparar`/`baixar`, converte com o
   FFmpeg nativo e valida com o MediaExtractor; com trecho, guarda o
   inteiro em `pendentes/`, recorta e confere; e publica na pasta do
   MediaFlow (Download › MediaFlow, pelo MediaStore no Android 10+) ou na
   pasta escolhida, relendo a cópia pelo SHA-256.
4. Ao abrir, `Recuperacao` reconcilia registros e arquivos e marca como
   interrompido o que estava em andamento; `recuperarRecortes` devolve à
   fila os recortes interrompidos e apaga os inteiros que não servem mais.

## Computador: executar a partir do código

Requisitos: Python 3.12 ou mais recente (validado com 3.14 e 3.15),
Node.js 22 ou mais recente no `PATH` (desafios JavaScript do extrator) e
FFmpeg com FFprobe e o encoder `libmp3lame`.

```bash
python3 -m venv .venv
source .venv/bin/activate
python -m pip install -e ".[dev]"
mediaflow --diagnostico
mediaflow
```

O `pyproject.toml` exige uma versão mínima do yt-dlp para que a instalação
por pip possa ser atualizada; `requirements.txt` fixa a versão usada nos
testes e nos instaladores. Para atualizar o extrator numa instalação por
Python: `python -m pip install -U yt-dlp` e reinicie o MediaFlow.
Quando a versão instalada tem mais de 60 dias, a interface avisa (a
verificação usa a data da versão, sem acessar a rede).

### No Windows

Em uma máquina Windows descartável, use o Python 3.14 x64 e coloque
`ffmpeg.exe`, `ffprobe.exe` e `node.exe` no `PATH` da sessão. O
FFmpeg precisa do encoder `libmp3lame` e o Node.js deve ser 22 ou superior.

Na raiz do projeto, execute:

```powershell
py -3.14 -m venv .venv
.\.venv\Scripts\python.exe -m pip install -e ".[dev]"
.\.venv\Scripts\mediaflow.exe --diagnostico
.\.venv\Scripts\mediaflow.exe
```

O comando inicia o servidor em `127.0.0.1` e solicita ao Windows a abertura
da interface no navegador padrão. Use `--sem-navegador` para receber o
endereço autorizado no terminal. Pressione Ctrl+C para encerrar.

O banco e o token de sessão ficam em `%LOCALAPPDATA%\MediaFlow`. Para
isolar uma execução, passe `--dados` com uma pasta NTFS dedicada ao
MediaFlow. O destino dos downloads deve oferecer hard links.

### Opções do comando

| Opção | Efeito |
| --- | --- |
| `--porta N` | Porta local (padrão 8000 ou `MEDIAFLOW_PORT`) |
| `--dados DIR` | Diretório de dados (padrão `MEDIAFLOW_DATA_DIR`, `~/.local/share/mediaflow` ou `%LOCALAPPDATA%\MediaFlow`) |
| `--sem-navegador` | Mostra o endereço autorizado no terminal sem abrir o navegador |
| `--diagnostico` | Verifica FFmpeg, FFprobe, o encoder MP3 e o Node.js sem iniciar o servidor |
| `--versao` | Mostra a versão |

O servidor escuta só em `127.0.0.1`. Se o MediaFlow já estiver ativo na
porta, uma nova execução só abre o navegador nele; se a porta for de
outro programa, o comando explica e sai com código 2. Depois de alterar
o código Python, reinicie o servidor.

### Dados locais

No diretório de dados ficam `tarefas.sqlite3` (fila e histórico),
`sessao.token` (permissão restrita ao usuário), `configuracao.json`
(pasta de downloads escolhida), `logs/mediaflow.log` e, por padrão,
`downloads/`. Cada download é salvo em
`<destino>/<uuid>/<título sanitizado>.<extensão>`. O destino precisa ser
um diretório absoluto do usuário, com suporte a hard links; a troca só é
aceita com a fila ociosa, e os arquivos antigos continuam onde estavam.

O registro `logs/mediaflow.log` gira a cada 1 MiB, com cinco arquivos
anteriores. Contém início e fim com versões, transições de tarefas,
falhas classificadas e reinícios do supervisor. Não contém URLs, títulos
nem caminhos de arquivos baixados; exceções são gravadas pelo tipo e
pela pilha, sem a mensagem.

### API local

| Método | Endpoint | Descrição |
| --- | --- | --- |
| GET | `/` | Interface web |
| GET | `/api/health` | Verificação de vida (não indica prontidão do motor) |
| GET | `/api/info` | Nome e versão |
| GET | `/api/motor` | Supervisor, dependências, encoder MP3 e acesso ao destino |
| GET, POST | `/api/configuracoes` | Ler ou alterar o destino (fila ociosa) |
| POST | `/api/destino/abrir` | Abre o destino no gerenciador de arquivos |
| GET, POST | `/api/termos` | Documento e situação do aceite; aceite explícito com versão, hash e confirmação |
| GET, POST | `/api/sobre` | Versão, links oficiais e preferência local de exibição |
| GET | `/api/licencas/{mediaflow,terceiros}` | Avisos embarcados do aplicativo e dos componentes |
| GET | `/api/origens` | Origens aceitas, na ordem do seletor |
| POST | `/api/media/info` | Consulta (`url`, `origem`, `modo`): mídia, playlist ou escolha; 409 se o link for de outra origem |
| POST | `/api/playlists` | Cria a playlist e uma tarefa por vídeo escolhido (202) |
| POST | `/api/playlists/existentes` | Vídeos da seleção já baixados num formato equivalente |
| GET | `/api/grupos/{id}` | Playlist e seus itens |
| POST | `/api/grupos/{id}/cancelar` | Cancela a tarefa ativa e as pendentes da playlist |
| POST | `/api/grupos/{id}/repetir` | Nova tentativa para os itens sem sucesso |
| POST | `/api/downloads` | Cria uma tarefa (202; 507 sem espaço mínimo) |
| GET | `/api/downloads` | Histórico completo, sem paginação |
| GET | `/api/fila` | Fila paginada, ordem de chegada (`pagina`, `limite` ≤ 100) |
| GET | `/api/biblioteca` | Concluídos, mais recentes primeiro (`busca`, `origem`, `pagina`, `limite` ≤ 100) |
| GET | `/api/atividade` | Concluídos, falhas e interrupções recentes, com avisos do motor |
| GET | `/api/downloads/{id}` | Tarefa e progresso |
| POST | `/api/downloads/{id}/cancelar` | Pede o cancelamento |
| POST | `/api/downloads/{id}/repetir` | Nova tentativa (202); arquiva a original |
| POST | `/api/downloads/{id}/arquivar` | Arquiva um concluído (204; 409 nos demais estados) |
| POST | `/api/downloads/arquivar-concluidos` | Arquiva todos os concluídos, sem excluir arquivos |
| GET | `/api/downloads/{id}/arquivo` | Arquivo final; `?reproduzir=true` para o player |
| GET | `/openapi.json` | Especificação OpenAPI (as páginas `/docs` e `/redoc` do FastAPI ficam desligadas porque carregam scripts de uma CDN) |

Só clientes loopback com `Host` local são atendidos. As rotas protegidas
aceitam o cookie de sessão aberto pelo comando `mediaflow` ou o token em
`Authorization: Bearer`. Requisições que alteram estado exigem também
`Content-Type: application/json` e `X-MediaFlow: 1`. `/api/health`,
`/api/info` e `/static/` são públicos em loopback. As operações de
consulta, enfileiramento e nova tentativa devolvem 403 antes do aceite.
A biblioteca e os arquivos existentes continuam recuperáveis com a
sessão local.

## Análise estática

Ruff verifica erros de sintaxe, nomes indefinidos e imports ou variáveis
não utilizados. ESLint aplica verificações equivalentes aos módulos web
e aos testes JavaScript. As ferramentas são dependências de desenvolvimento;
não integram os pacotes distribuídos. Para o lint JavaScript, use Node.js
22.13 ou posterior de uma linha compatível (22.x ou 24+).

```bash
python -m ruff check .
npm ci --ignore-scripts
npm run lint
```

A CI executa as mesmas verificações. Mantenha a formatação existente;
não há imposição de formatador automático ou limite de comprimento de linha.

## Testes do computador

```bash
python -m pytest -q
node --test --test-isolation=none tests/frontend/test_*.mjs
```

A CI Linux executa a suíte Python com Chromium, os testes JavaScript e
o adaptador Android. Localmente, sem `MEDIAFLOW_BROWSER`, os três testes
de navegador são ignorados. Os seis testes específicos de Windows exigem
Job Objects e NTFS. O teste de recuperação local cobre a página de erro,
o relatório anonimizado, o encerramento e as decisões do lançador.
O recorte é coberto por testes de regras, API, worker e FFmpeg com mídia
sintética.

Os testes de navegador usam um Chromium headless via DevTools:

```bash
MEDIAFLOW_BROWSER=/caminho/do/chrome-headless-shell python -m pytest -q tests/integration/test_navegador*.py
```

Com `MEDIAFLOW_SCREENSHOT=/caminho/captura.png`, ele salva uma captura do
fluxo. O cenário usa catálogo simulado, origem HTTP local e FFmpeg e
SQLite reais; cobre MP4 e MP3, player, menus por teclado, notificações,
tema, atalhos, cancelamento, nova tentativa, troca de destino, busca,
arquivamento, movimento reduzido, zoom de 200% e larguras de 320 a
1536 px. `test_navegador_playlist.py` percorre a playlist pela interface:
escolha entre vídeo e playlist, selecionar e desmarcar todos, seleção
parcial, qualidade, confirmação, fila agrupada em ordem, repetição da
falha, expansão do grupo, biblioteca filtrada, player, vídeos já baixados
pulados e cancelamento coletivo sem afetar uma tarefa avulsa. O terceiro
cenário verifica o encerramento pela interface. Todos registram violações
da Content-Security-Policy.

Os testes de integração do motor geram mídia sintética e precisam de
FFmpeg e FFprobe com encoders H.264 (libx264 ou OpenH264), AAC, Opus e
libmp3lame. Os de persistência usam bancos SQLite temporários reais; os
de supervisão usam processos reais.

## Testes do Android

O adaptador Python do yt-dlp roda no Python do computador:

```bash
python -m pytest -q android/tests
```

Os testes Kotlin precisam do ambiente descrito em
[compilacao.md](compilacao.md#android-apk):

```bash
cd android
./gradlew :app:testDebugUnitTest          # regras, persistência e recuperação (JVM)
./gradlew :app:connectedDebugAndroidTest  # MediaExtractor, arquivos, pasta sem acesso e sessão de música, com emulador ou aparelho
./gradlew :app:lintDebug
```

Os testes instrumentados usam uma pasta própria em `cache/` e mídias
sintéticas de `app/src/androidTest/assets`. O Gradle desinstala o app ao
final, o que apaga os dados do app no aparelho de teste: não rode esses
testes num aparelho com uma biblioteca que você queira manter.

`FilaMusicalTest` (JVM) cobre a fila de reprodução que acompanha a
biblioteca. `TrechoTest`
(JVM) cobre a máscara, a leitura, a validação dos campos, a conferência
com a duração real, o nome do arquivo e o registro; `RecorteTest`
(instrumentado) recorta MP3 e MP4 com o FFmpeg do APK
(`sintetico-20s.*`, quadro-chave a cada 2 s), retoma um recorte
interrompido sem rede e publica, falha com o motivo num trecho fora da
mídia e confere a limpeza dos arquivos inteiros ao abrir. `PoliticaTest`
(JVM) cobre a regra de bloqueio (a pasta do MediaFlow libera sem
permissão no Android 10+ e bloqueia sem ela no 8 e 9; a área interna
nunca libera), os endereços aceitos nos registros e a conclusão sobre a
janela de notificações; `PoliticaDownloadTest` (instrumentado) chama a
Biblioteca diretamente: instalação nova liberada na pasta do MediaFlow,
nada criado nem transferido sem a permissão do Android 8 e 9 (simulada),
pasta escolhida sem permissão real, falha ao gravar a pasta escolhida,
volta à pasta do MediaFlow, atualização da 0.5.3 e gravação real pelo
MediaStore sem sobrescrever (só arquivos sintéticos do próprio teste). Os testes instrumentados usam
preferências próprias, nunca as do app. `MigracaoTest` cobre a
transferência entre pastas. O lint terminou sem erros, com 47 avisos
revisados e mantidos de propósito: 11 de versões mais novas de
dependências e do Gradle (atualizar só com motivo; o OkHttp segue a
versão que o Coil traz), 34 de estilo KTX (`Uri.parse` e
`SharedPreferences.edit()`, o estilo do resto do código), 1 falso positivo de ABI para
ChromeOS (as ABIs vêm de uma variável; o APK tem `x86_64`) e o serviço de
música exportado sem permissão, que é intencional (a sessão de mídia
recebe comandos do sistema e filtra os controladores em `onConnect`). O ícone da abertura tem 240 dp, o tamanho que o Android define para ele, com `VectorRaster` suprimido no próprio arquivo.
Nenhum é de segurança, acessibilidade ou compatibilidade.

Para criar um emulador descartável (a imagem x86_64 precisa de KVM):

```bash
sdkmanager "emulator" "system-images;android-35;google_apis;x86_64"
avdmanager create avd -n mediaflow -k "system-images;android-35;google_apis;x86_64" -d pixel_6
emulator -avd mediaflow -no-window -no-audio -gpu swangle_indirect
```

Com `-gpu swiftshader_indirect`, o emulador 36 terminou com falha de
segmentação no Fedora 45 usado no desenvolvimento; `swangle_indirect`
funcionou.

## Diagnóstico

| Sintoma | Onde olhar | O que procurar |
| --- | --- | --- |
| Interface não abre no computador | `mediaflow --relatorio`; `mediaflow --diagnostico`; `<dados>/logs/aviso.html`; no Windows, `<dados>/logs/abertura.log`; `<dados>/logs/mediaflow.log` | Dependência ausente, outra instância que não pôde ser encerrada, portas ocupadas, banco de versão mais nova. |
| Consulta falha numa origem | Log do servidor (terminal com `--sem-navegador`) | Mensagem `ERROR: [extrator]` do yt-dlp; `falhas.py` decide a mensagem. Login exigido, bloqueio de IP e extrator desatualizado são os casos comuns. |
| Origem só oferece MP3 | Rode `sondagem.inspecionar` sobre os formatos (ver abaixo) | Se o fluxo for VP9 é esperado; se a inspeção falhar, a CDN pode ter mudado cabeçalhos ou recusado `Range`. |
| Download falha no meio | `mediaflow.log` (transições e código de falha) | Código `REDE`, `DISCO`, `CODEC`, `LIMITE`, `LOGIN`, `BLOQUEIO`. URLs não vão ao log. |
| Android: falha numa tarefa | Configurações → Diagnóstico (compartilhável) | Só o host das URLs é registrado; credenciais e cabeçalhos são omitidos. |
| "Endereços da rede local não são aceitos" | Diagnóstico | Esperado para IP privado ou nome que resolve para a rede local. |

Para reproduzir uma consulta fora da interface, com o mesmo código:

```bash
.venv/bin/python -c "
from mediaflow.services.motor.media import extrair_metadados
m = extrair_metadados('https://www.youtube.com/watch?v=...', 'youtube')
print(m['titulo'], [f['id'] for f in m['formatos']])"
```

Para ver os formatos crus que o yt-dlp recebe (com as mesmas
restrições), use `yt_dlp.YoutubeDL(media.opcoes_extrator(origem))`
dentro de `rede.somente_internet()`.

## Manutenção das dependências

Atualize só com motivo: correção de segurança, extrator quebrado por
mudança da plataforma, ou necessidade demonstrada. Uma dependência por
vez, com o pacote reconstruído e testado.

### Onde cada versão é definida

| Componente | Computador | Android |
| --- | --- | --- |
| yt-dlp, yt-dlp-ejs | `requirements.txt` (exato), `pyproject.toml` (mínimo), `packaging/linux/requirements-x86_64.lock` e `packaging/windows/requirements-x86_64.lock` (exato com hash) | `install(...)` no bloco `chaquopy` de `android/app/build.gradle.kts` |
| Demais pacotes Python | Mesmos arquivos | — |
| Python | `packaging/linux/fontes-x86_64.txt` (python-build-standalone), `packaging/windows/fontes-x86_64.txt` (embeddable) | `chaquopy { defaultConfig { version } }` e plugin `com.chaquo.python` |
| Node.js | `fontes-x86_64.txt` de Linux e Windows | — (QuickJS-NG) |
| FFmpeg, FFprobe, LAME | `packaging/linux/fontes-midias.txt`, `packaging/windows/fontes-midias.txt` e as receitas `compilar-midias.sh` | `packaging/linux/fontes-midias.txt` (mesmos fontes) e `packaging/android/compilar-midias.sh` |
| QuickJS-NG | — | `packaging/android/fontes-midias.txt` |
| AppImage (ferramenta e runtime) | `packaging/linux/fontes-x86_64.txt` | — |
| NSIS, LLVM-MinGW | `packaging/windows/fontes-x86_64.txt` | — |
| Kotlin, Compose, Coil, OkHttp, AGP | — | `android/app/build.gradle.kts` |
| Gradle | — | `android/gradle/wrapper/gradle-wrapper.properties` |

Cada linha dos arquivos `fontes-*.txt` é `SHA-256 nome URL`. As receitas
recusam um insumo cujo hash não confira.

### yt-dlp (o caso mais frequente)

1. Leia as notas da versão nova do yt-dlp, procurando mudanças nos
   extratores das cinco origens (`youtube`, `instagram`, `tiktok`,
   `facebook`, `twitter`) e em `allowed_extractors`.
2. Atualize `requirements.txt` e o `.venv`; rode `python -m pytest -q`
   e `python -m pytest -q android/tests`.
3. Faça uma consulta e um download real por origem.
4. Gere os hashes das wheels novas para os locks:
   `pip download --only-binary=:all: --platform manylinux2014_x86_64
   --python-version 3.14 --no-deps yt-dlp==X -d /tmp/w` e
   `pip hash /tmp/w/*.whl` (no Windows, `--platform win_amd64`).
   Substitua as linhas no lock. Não use o extra `[default]`: ele traz o
   mutagen (GPL-2.0).
5. Atualize o `install(...)` do Android e rode os testes JVM e
   instrumentados.
6. Suba a versão de CORREÇÃO e registre no CHANGELOG.

### FFmpeg, LAME, QuickJS-NG

1. Baixe o tarball novo, confira a assinatura do projeto quando houver, e
   troque nome e SHA-256 em `fontes-midias.txt`.
2. Reconstrua o motor (`packaging/android/compilar-midias.sh` ou as
   receitas de Linux e Windows) e confira:
   `ffmpeg -buildconf` sem `--enable-gpl`, `--enable-nonfree` e
   `--enable-version3`, e sem caminhos da máquina
   (`strings -a <binário> | grep /home/`).
3. Rode os testes de integração do motor e as validações de pacote.
4. Gere o arquivo de fontes correspondente com o pacote e atualize
   `docs/transparencia/licencas.md` e os `terceiros.md`.

### Python e Node.js dos pacotes

Troque URL e hash em `fontes-x86_64.txt`, reconstrua e rode
`packaging/linux/validar.py` nos três sistemas e a matriz do Windows.
Mudança de versão menor do Python (3.14 → 3.15) exige regenerar os locks
(as wheels compiladas mudam).

### Dependências Android

Atualize uma por vez no `build.gradle.kts`, rode
`./gradlew :app:testDebugUnitTest :app:connectedDebugAndroidTest
:app:lintDebug` e um fluxo completo no emulador. O OkHttp fica na mesma
versão que o Coil traz, para não carregar duas.

### Depois de qualquer atualização

- Testes: Python, JavaScript, navegador, adaptador Android, JVM,
  instrumentados e lint (comandos nas seções de testes acima).
- Pacotes: reconstruir a partir de árvore limpa, conferir hashes, buscar
  caminhos pessoais, rodar `validar.py` e um download real por origem.
- Licenças: conferir o texto no artefato final.
- Regressões típicas: extrator que passa a exigir login (mensagem nova
  em `falhas.py`), CDN nova (acrescentar em `hosts_midia` do registro de
  origens, nos dois apps), formato novo sem codec declarado.


## Manutenção dos termos e endereços oficiais

Edite [termos-e-privacidade.md](../transparencia/termos-e-privacidade.md) e incremente a
versão do documento quando as condições mudarem de forma substancial.
Mantenha títulos e parágrafos em blocos separados por uma linha em branco.
Rode `python packaging/gerar-documentos.py` na raiz para regerar o conteúdo
empacotado, as cópias da MIT e os avisos de terceiros no desktop. O comando
com `--conferir` verifica os arquivos do repositório e a CI o executa. O
aceite depende da versão e do hash do texto. A versão do aplicativo segue
seu próprio ciclo.

Preencha `mediaflow/documentos/links-oficiais.json` somente com os
endereços HTTPS aprovados pelo titular: perfil do desenvolvedor, repositório
e perfil no GitHub Sponsors (`apoio`). O endereço de relatos é o do
repositório com `/issues`. Use
`null` enquanto não houver destino. Os dois aplicativos utilizam
essa configuração empacotada e só abrem o destino por ação do usuário.

---

[Documentação](../README.md) · **Próximo: [arquitetura](arquitetura.md)** · [Contribuição](../../CONTRIBUTING.md)
