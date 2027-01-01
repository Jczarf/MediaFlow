<a href="../../README.md#engenharia"><picture>
  <source media="(max-width: 600px)" srcset="../assets/marca/faixas/engenharia-celular.svg">
  <img src="../assets/marca/faixas/engenharia.svg" width="840" alt="Documentação: Engenharia. Voltar ao índice">
</picture></a>

# Desenvolvimento

Para mudar o desktop, rode o app pelo código, reproduza o comportamento e
execute os testes da área alterada. Para o Android, use o ambiente do APK
para compilar, testar e abrir o app em um aparelho ou emulador dedicado.

| Área | Rode ou consulte | Valide com |
| --- | --- | --- |
| Desktop | [Execução local](#computador-executar-a-partir-do-código) | [Testes do computador](#testes-do-computador) |
| Android | [Projeto Android](../../android/README.md) | [Testes do Android](#testes-do-android) |
| API e persistência | [API local](#api-local) | [Contratos e invariantes](arquitetura.md#contratos-e-invariantes) |
| Dependências | [Onde cada versão é definida](#onde-cada-versão-é-definida) | [Verificações após atualizar](#depois-de-qualquer-atualização) |

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Estrutura do projeto

| Área | Onde encontrar |
| --- | --- |
| Desktop | [Código e testes](../../desktop/); [mapa dos componentes](arquitetura.md#componentes-atuais) |
| Android | [Projeto Android](../../android/README.md); [ciclo de uma tarefa](arquitetura.md#ciclo-de-uma-tarefa) |
| Empacotamento | [Receitas e verificações](../../packaging/); [preparar uma versão](distribuicao.md) |
| Qualidade | [CI](../../.github/workflows/testes.yml), [configuração Python](../../pyproject.toml) e [ESLint](../../desktop/eslint.config.mjs) |
| Recursos visuais | [Logo, botões, cards e prévia social](../assets/marca/), [capturas](../assets/capturas/) e [ilustrações](../assets/ilustracoes/) |

**Capturas.** Não use uma biblioteca pessoal. No computador, use mídias de exemplo
e `--dados` numa pasta temporária. No Android, use obras de licença livre, inclua-as
nos [créditos](../transparencia/licencas.md#mídias-das-capturas) e capture num
emulador em português, a 1080 × 2400. Salve em WebP.

**Marca.** O app usa a fonte Roboto, o vermelho `#b4232c` e, no logotipo,
`#8e1c2a`. Na documentação:

| Peça | Medida | Onde |
| --- | --- | --- |
| Cabeçalho dos guias e divisor | 840 px, com versão de 330 px para celular | `docs/assets/marca/faixas/` |
| Botões de baixar e de notas | 416 × 68 | `docs/assets/marca/botoes/` |
| Cartão de guia | 275 × 60 | `docs/assets/marca/cartoes/` |
| Recursos e plataformas | 275 × 132, 416 × 188 e 163 × 52 | `docs/assets/marca/recursos/` |

Use o divisor antes de cada seção `##` e do **Veja também**.

Os SVGs usam a fonte do sistema, traço de 1,6 px, contorno de 1 px e cores para os
temas claro e escuro. Deixe folga no texto, porque a fonte muda em cada aparelho.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Computador: executar a partir do código

Use Python 3.12 ou mais recente, conforme o
[`pyproject.toml`](../../pyproject.toml). O motor precisa de Node.js 22 ou
mais recente no `PATH`, FFmpeg com `libmp3lame` e FFprobe. A
[CI Linux](../../.github/workflows/testes.yml) usa Python 3.14 e Node.js 22.

Da raiz, prepare um ambiente com as mesmas versões Python da CI:

```bash
python3 -m venv .venv
source .venv/bin/activate
python -m pip install -r desktop/requirements-dev.txt
python -m pip install -e . --no-deps
mediaflow --diagnostico
mediaflow
```

Use `python -m pip install -e ".[dev]"` se preferir instalar pelos limites
do projeto. Em ambos os casos, `mediaflow --diagnostico` verifica o motor
sem abrir o servidor. Os instaladores usam locks próprios, com hashes por
plataforma. Confira [onde cada versão é definida](#onde-cada-versão-é-definida).

Em um ambiente de desenvolvimento, atualize o extrator com
`python -m pip install -U yt-dlp` e reinicie o MediaFlow. A interface
avisa quando a versão do extrator tem mais de 60 dias, consultando a data
da versão instalada.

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
da interface pelo navegador padrão. Use `--sem-navegador` para receber o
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
| `--relatorio` | Gera o relatório de problema no terminal |
| `--versao` | Mostra a versão |

- O servidor escuta só em `127.0.0.1`.
- Uma instância saudável da mesma versão é reaproveitada.
- Sem `--porta` ou `MEDIAFLOW_PORT`, o lançador procura uma porta livre entre `8000` e
  `8019`. Uma porta escolhida explicitamente deve estar disponível ou pertencer ao
  MediaFlow.
- Depois de mudar o código Python, reinicie o servidor.

### Dados locais

| Arquivo ou pasta | Conteúdo |
| --- | --- |
| `tarefas.sqlite3` | Fila e histórico |
| `tarefas.sqlite3.antes-da-restauracao` | Cópia da lista feita antes da última restauração de backup |
| `sessao.token` | Credencial da sessão local, com permissões restritas |
| `configuracao.json` | Pasta de downloads escolhida |
| `preferencia-janela.json` | Abrir em janela própria ou numa aba |
| `logs/mediaflow.log` | Eventos operacionais |
| `legendas/` | Legendas dos vídeos baixados. Se forem apagadas, só voltam com um novo download |
| `capas/`, `ondas/` | Capas e desenho do som das mídias baixadas. Podem ser apagados com o MediaFlow fechado: são refeitos |
| `downloads/` | Destino padrão |

**Destino.** Cada mídia vai para `<destino>/<uuid>/<título sanitizado>.<extensão>`.
A pasta precisa ser absoluta, do usuário e aceitar hard links. Troque com
a fila ociosa. Os arquivos que já existiam continuam na pasta anterior até
uma [transferência](arquitetura.md#destino-e-arquivos) explícita.

**Registro.** Rotação a cada 1 MiB, com até cinco arquivos anteriores.
Anota versões, início e fim, transições, falhas classificadas e reinícios.
Evita URLs, títulos, caminhos de mídias e a mensagem bruta das exceções.
Revise o relatório antes de compartilhar.

### API local

Só clientes loopback com `Host` local são atendidos.

| Rota | O que exige |
| --- | --- |
| `/api/health`, `/api/info` e `/static/` | Nada. São públicos em loopback |
| Rotas protegidas | O cookie de sessão aberto pelo comando `mediaflow` ou o token em `Authorization: Bearer` |
| Requisições que alteram estado | Também `Content-Type: application/json` e `X-MediaFlow: 1` |
| Consulta, enfileiramento e nova tentativa | Também o aceite. Antes dele, devolvem 403 |

A biblioteca e os arquivos existentes continuam recuperáveis com a sessão local.

Com o MediaFlow aberto, acesse `/openapi.json` na sessão autorizada
para conferir o contrato gerado pela aplicação. As implementações
estão em [`api/rotas/`](../../desktop/src/mediaflow/api/rotas/).

<details>
<summary><strong>Sessão, diagnóstico e configurações</strong></summary>

| Método | Endpoint | Descrição |
| --- | --- | --- |
| GET | `/` | Interface web |
| GET | `/api/health` | Verificação de vida (não indica prontidão do motor) |
| GET | `/api/info` | Nome e versão |
| GET | `/api/motor` | Supervisor, dependências, encoder MP3 e acesso ao destino |
| GET | `/api/diagnostico` | Relatório de problema |
| POST | `/api/encerrar` | Solicita encerramento do servidor (202) |
| GET, POST | `/api/atualizacao` | Estado e preferências de atualização |
| POST | `/api/atualizacao/verificar` | Verificação de versão, com aceite vigente |
| GET, POST | `/api/configuracoes` | Ler ou alterar o destino (fila ociosa) |
| POST | `/api/destino/abrir` | Abre o destino no gerenciador de arquivos |
| GET, POST | `/api/termos` | Documento e situação do aceite; aceite explícito com versão, hash e confirmação |
| GET, POST | `/api/janela` | Abrir em janela própria ou numa aba, e se o navegador padrão permite |
| GET, POST | `/api/sobre` | Versão, links oficiais e preferência local de exibição |
| GET | `/api/licencas/mediaflow` | Licença MIT embarcada |
| GET | `/api/licencas/terceiros` | Avisos embarcados dos componentes |
| GET | `/openapi.json` | Especificação OpenAPI (as páginas `/docs` e `/redoc` do FastAPI ficam desligadas porque carregam scripts de uma CDN) |

</details>

<details>
<summary><strong>Consulta, fila e playlists</strong></summary>

| Método | Endpoint | Descrição |
| --- | --- | --- |
| GET | `/api/origens` | Origens aceitas, na ordem do seletor |
| POST | `/api/media/info` | Consulta (`url`, `origem`, `modo`): mídia, playlist ou escolha; 409 se o link for de outra origem |
| GET | `/api/media/previa` | Título e autor de um link do YouTube ou do TikTok, antes da consulta completa |
| GET | `/api/media/capa` | Imagem da publicação consultada, só dos domínios de imagem da origem |
| POST | `/api/playlists` | Cria a playlist e uma tarefa por vídeo escolhido (202) |
| POST | `/api/playlists/existentes` | Vídeos da seleção já baixados num formato equivalente |
| GET | `/api/grupos/{grupo_id}` | Playlist e seus itens |
| POST | `/api/grupos/{grupo_id}/cancelar` | Cancela a tarefa ativa e as pendentes da playlist |
| POST | `/api/grupos/{grupo_id}/repetir` | Nova tentativa para os itens sem sucesso |
| POST | `/api/grupos/{grupo_id}/remover` | Retira da fila uma playlist encerrada com problemas |
| POST | `/api/downloads` | Cria uma tarefa (202; 507 sem espaço mínimo) |
| GET | `/api/downloads` | Histórico completo, sem paginação |
| GET | `/api/fila` | Fila paginada, ordem de chegada (`pagina`, `limite` ≤ 100) |
| GET | `/api/fila/secoes` | Resumo e itens das seções da fila |
| POST | `/api/fila/tentar-agora` | Dispensa a espera depois de uma queda de rede |
| POST | `/api/fila/problemas/remover` | Arquiva problemas encerrados até o instante informado |
| POST | `/api/fila/problemas/repetir` | Repete falhas e interrupções fora de playlists |
| GET | `/api/atividade` | Concluídos, falhas e interrupções recentes, com avisos do motor |
| GET | `/api/downloads/{tarefa_id}` | Tarefa e progresso |
| POST | `/api/downloads/{tarefa_id}/cancelar` | Pede o cancelamento |
| POST | `/api/downloads/{tarefa_id}/repetir` | Nova tentativa (202); arquiva a original |
| POST | `/api/downloads/{tarefa_id}/arquivar` | Arquiva um concluído (204; 409 nos demais estados) |
| POST | `/api/downloads/arquivar-concluidos` | Arquiva todos os concluídos, sem excluir arquivos |
| POST | `/api/downloads/desarquivar` | Desarquiva concluídos por ID |
| POST | `/api/downloads/remover` | Arquiva tarefas com problema por ID |

</details>

<details>
<summary><strong>Biblioteca e arquivos</strong></summary>

| Método | Endpoint | Descrição |
| --- | --- | --- |
| GET | `/api/biblioteca` | Concluídos (`busca`, `origem`, `tipo`, `ordem`, `pagina`, `limite` ≤ 100) |
| GET | `/api/biblioteca/do-link` | Arquivos e pedidos na fila do mesmo endereço (`url`) |
| GET, POST | `/api/biblioteca/grupos` | Lista agrupamentos ou cria uma coleção (201) |
| GET | `/api/biblioteca/grupos/{grupo}/membros` | Lista os membros do agrupamento |
| POST | `/api/biblioteca/grupos/{grupo}/renomear` | Altera o nome (204) |
| POST | `/api/biblioteca/grupos/{grupo}/mover` | Move mídias para o agrupamento (204) |
| POST | `/api/biblioteca/grupos/{grupo}/retirar` | Retira mídias do agrupamento (204) |
| POST | `/api/biblioteca/grupos/{grupo}/desagrupar` | Desfaz o agrupamento (204) |
| POST | `/api/biblioteca/nomes` | Edita nome e artista de até 1.000 arquivos; sem `nome`, volta ao da origem (204) |
| GET | `/api/biblioteca/composicao` | Contagem de áudio e vídeo para a visão da biblioteca |
| GET | `/api/biblioteca/reproducao` | Página de áudios acessíveis, geral ou por agrupamento; `busca`, `origem` e `ordem` restringem ao recorte exibido |
| GET, POST | `/api/biblioteca/recuperacao` | Prévia dos arquivos movidos para dentro do destino; restaura os vínculos confirmados |
| GET, POST | `/api/biblioteca/transferencia` | Prévia da transferência para a pasta atual; início com a assinatura da prévia (202) |
| GET | `/api/biblioteca/transferencia/andamento` | Fase, contagens e bytes da transferência |
| POST | `/api/biblioteca/transferencia/cancelar` | Pede o cancelamento da transferência (204) |
| GET | `/api/biblioteca/backup` | Exporta os registros da biblioteca em JSON, sem as mídias |
| POST | `/api/biblioteca/backup/previa` | Confere um backup e mostra o que seria acrescentado |
| POST | `/api/biblioteca/backup/restaurar` | Acrescenta os registros que faltam, com a assinatura da prévia |
| POST | `/api/biblioteca/excluir` | Exclui registros concluídos e os arquivos reconhecidos |
| GET | `/api/downloads/{tarefa_id}/arquivo` | Arquivo final; `?reproduzir=true` para o player |
| GET | `/api/downloads/{tarefa_id}/capa` | Capa guardada; 404 sem imagem |
| GET | `/api/downloads/{tarefa_id}/legendas` | Idiomas das legendas guardadas com o vídeo |
| GET | `/api/downloads/{tarefa_id}/legendas/{idioma}` | Legenda em WebVTT; 404 se não houver nesse idioma |
| GET | `/api/downloads/{tarefa_id}/onda` | Volume de cada pedaço de um áudio; 404 sem medição |

</details>

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Análise estática

Ruff analisa Python e ESLint analisa os módulos web e seus testes.
O [manifesto JavaScript](../../desktop/package.json) aceita Node.js 20.19+
na linha 20, 22.13+ na linha 22 ou a partir da 24. Para rodar o motor e
o lint no mesmo ambiente, use 22.13+ na linha 22 ou uma versão a partir
da 24.

```bash
python -m ruff check .
npm ci --ignore-scripts --prefix desktop
npm run lint --prefix desktop
```

A CI executa as mesmas verificações. Não há formatador automático: mantenha o estilo do
arquivo que estiver editando.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Testes do computador

```bash
python -m pytest -q
npm test --prefix desktop
```

A CI Linux executa a suíte Python com Chromium, os testes JavaScript e o adaptador Android.

| Testes | Do que precisam |
| --- | --- |
| Navegador | `MEDIAFLOW_BROWSER`. Sem ele, são ignorados |
| Windows | Job Objects e NTFS |
| Motor | FFmpeg e FFprobe com encoders H.264 (libx264 ou OpenH264), AAC, Opus e libmp3lame. Geram mídia sintética |
| `test_qualidades_integracao.py` | Também VP9 (libvpx) e AV1 (SVT-AV1 ou libaom). Sem eles, é pulado |

Os testes de persistência usam bancos SQLite temporários reais, e os de supervisão usam processos
reais. O recorte é coberto por testes de regras, API, worker e FFmpeg com mídia sintética. O teste de
recuperação local cobre a página de erro, o relatório com redução de dados identificáveis, o
encerramento e as decisões do lançador.

Os testes de navegador usam um Chromium headless via DevTools:

```bash
MEDIAFLOW_BROWSER=/caminho/do/chrome-headless-shell python -m pytest -q desktop/tests/integration/test_navegador*.py
```

Com `MEDIAFLOW_SCREENSHOT=/caminho/captura.png`, o teste salva uma captura do fluxo.

<details>
<summary><strong>O que os cenários de navegador cobrem</strong></summary>

O cenário principal usa catálogo simulado, origem HTTP local e FFmpeg e SQLite reais. Cobre:

- MP4 e MP3, player, notificações, tema e atalhos
- cancelamento, nova tentativa e troca de destino
- busca, arquivamento e paginação com 1.000 registros adicionais
- menus por teclado, retorno de foco, movimento reduzido e zoom de 200%
- larguras de 320 a 1536 px

| Arquivo | O que percorre |
| --- | --- |
| `test_navegador_playlist.py` | Escolha entre vídeo e playlist, selecionar e desmarcar todos, seleção parcial, qualidade, confirmação, fila agrupada em ordem, repetição da falha, expansão do grupo, biblioteca filtrada, player, vídeos já baixados pulados e cancelamento coletivo sem afetar uma tarefa avulsa |
| `test_navegador_qualidades.py` | Escolha e aviso de VP9 e AV1, preferência salva, M4A da fila ao player e playlist na maior qualidade |
| `test_navegador_historico.py` | Voltar e Avançar nos grupos (busca, filtros, páginas, rolagem e player preservados; botão, Esc, diálogo aberto, recarga e grupo desfeito) e reprodução contínua do recorte exibido |
| `test_navegador_recuperacao.py` | Busca de arquivos movidos em 1280 e 360 px |
| `test_navegador_transferencia.py` | Transferência da biblioteca (prévia, dupla confirmação para apagar originais, andamento, reabertura e cancelamento) |
| `test_navegador_backup.py` | Exportar e restaurar um backup (prévia, Esc, confirmação, fila ocupada e arquivo inválido) |
| `test_navegador_mesa.py` | As duas metades da janela, com rolagem, botão de colar, player na mesa e na barra, prévia com o ponteiro e coleções |
| `test_navegador_fluxos.py` | Todos os controles visíveis de cada tela, exclusão com `Ctrl+Z`, tela cheia, fila de músicas, vídeos em sequência, retomada do vídeo, link repetido e vários links colados |
| `test_navegador_colecoes.py` | Coleções |

Outro cenário verifica o encerramento pela interface. Todos registram violações da
Content-Security-Policy.

</details>



<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Testes do Android

O adaptador Python do yt-dlp roda no Python do computador:

```bash
python -m pytest -q android/tests
```

Os testes Kotlin precisam do ambiente descrito em
[Preparar uma versão](distribuicao.md#android-apk):

```bash
cd android
./gradlew :app:testDebugUnitTest          # regras, persistência e recuperação (JVM)
./gradlew :app:connectedDebugAndroidTest  # MediaExtractor, arquivos, pasta sem acesso e sessão de música, com emulador ou aparelho
./gradlew :app:lintDebug
```

<details>
<summary><strong>Ensaios opcionais com a internet</strong></summary>

**`ConsultaRedeTest`** acessa um vídeo público do YouTube e um MP4 por HTTPS. Use um pacote de teste
separado.

- `-e consulta_rede 1` libera o teste.
- `-e repeticoes 3` mede a primeira consulta e duas repetições.
- Os tempos e formatos ficam no Logcat sob `MF-Consulta`.

**`RedesRedeTest`** consulta uma publicação e baixa para o cache o menor vídeo e os áudios oferecidos.

- `-e redes_rede 1 -e url <publicação>` libera o teste.
- `-e qualidade 1080` baixa só essa opção e decodifica o primeiro quadro.
- Os resultados ficam no Logcat sob `MF-Redes`.

Use só conteúdo de licença conferida. A disponibilidade das origens pode variar.

</details>

Estes testes precisam de uma instalação limpa e só rodam com o argumento:

| Argumento | O que libera |
| --- | --- |
| `-e retomada 1` | `MusicaRetomadaTest`: fila entre aberturas, aleatório, timer, widget e Android Auto |
| `-e navegacao 1`, `-e navegacao_colecao 1`, `-e navegacao_player 1` | Percursos de `NavegacaoTest` |
| `-e atalhos 1` | Atalhos do ícone com o app já aberto |
| `-e exploracao <semente>` | `ExploracaoTest`: toques ao acaso, com semente repetível |

> [!WARNING]
> Sem o argumento, o teste é pulado e o resultado ainda é `OK`. Rode com `-r`: o
> código `-4` indica teste pulado.

Os testes instrumentados usam uma pasta própria em `cache/` e mídias sintéticas de
`app/src/androidTest/assets`.

- **Use um emulador ou aparelho dedicado**, sem biblioteca pessoal. A instalação e a remoção do app
  durante os testes podem apagar os dados locais.
- **Para não alterar um emulador preparado**, inicie-o com `-read-only`. As mudanças são descartadas
  ao fechar.
- **Se a instalação falhar com `INSTALL_FAILED_UPDATE_INCOMPATIBLE`**, o emulador tem um APK assinado
  com outra chave. Desinstale o app nessa sessão antes dos testes.

| Suíte | Cobertura |
| --- | --- |
| JVM (`app/src/test`) | Regras de mídia, trechos, persistência, recuperação, fila musical, atualização e permissões. |
| Instrumentados (`app/src/androidTest`) | MediaExtractor, recorte com FFmpeg, armazenamento e permissões, migração e sessão de mídia. |
| Lint Android | Diagnósticos do Gradle/Android, incluindo compatibilidade e acessibilidade. |

Os resultados por versão e as limitações da validação estão em
[Testes e homologação](testes.md#validação-contínua).

Para criar um emulador descartável (a imagem x86_64 precisa de KVM):

```bash
sdkmanager "emulator" "system-images;android-35;google_apis;x86_64"
avdmanager create avd -n mediaflow -k "system-images;android-35;google_apis;x86_64" -d pixel_6
QEMU_AUDIO_DRV=wav QEMU_WAV_PATH=/dev/null \
  emulator -avd mediaflow -no-window -audio wav -gpu swangle_indirect
```

O áudio vai para `/dev/null`. Com `-no-audio`, testes de música e vídeo podem falhar.

Com `-gpu swiftshader_indirect`, o emulador 36 terminou com falha de
segmentação no Fedora 45 usado no desenvolvimento; `swangle_indirect`
funcionou.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Diagnóstico

| Sintoma | Onde olhar | O que procurar |
| --- | --- | --- |
| Interface não abre no computador | `mediaflow --relatorio`; `mediaflow --diagnostico`; `<dados>/logs/aviso.html`; no Windows, `<dados>/logs/abertura.log`; `<dados>/logs/mediaflow.log` | Dependência ausente, outra instância que não pôde ser encerrada, portas ocupadas, banco de versão mais nova. |
| Consulta falha numa origem | Log do servidor (terminal com `--sem-navegador`) | Mensagem `ERROR: [extrator]` do yt-dlp; `falhas.py` decide a mensagem. Login exigido, bloqueio de IP e extrator desatualizado são os casos comuns. |
| Origem só oferece MP3 | Rode `sondagem.inspecionar` sobre os formatos (ver abaixo) | VP9 com áudio que não seja AAC, no mesmo arquivo, fica fora do catálogo. Se a inspeção falhar, a CDN pode ter mudado cabeçalhos ou recusado `Range`. |
| Download falha no meio | `mediaflow.log` (transições e código de falha) | Código `REDE`, `DISCO`, `CODEC`, `LIMITE`, `RECUSA`, `LOGIN`, `BLOQUEIO`. Revise o registro antes de compartilhá-lo. |
| Android: falha numa tarefa | Configurações → Diagnóstico (compartilhável) | O diagnóstico limita o registro de URLs a hosts; revise o arquivo antes de compartilhá-lo. |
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

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Manutenção das dependências

Atualize só com motivo: correção de segurança, extrator quebrado por
mudança da plataforma, ou necessidade demonstrada. Uma dependência por
vez, com o pacote reconstruído e testado.

### Onde cada versão é definida

| Componente | Computador | Android |
| --- | --- | --- |
| yt-dlp, yt-dlp-ejs e pacotes Python | [Deps da CI](../../desktop/requirements.txt), [instalação Python](../../pyproject.toml), locks de [Linux](../../packaging/linux/requirements-x86_64.lock) e [Windows](../../packaging/windows/requirements-x86_64.lock) | Bloco `chaquopy` no [Gradle do app](../../android/app/build.gradle.kts) |
| Python e Node.js | Listas de runtimes de [Linux](../../packaging/linux/fontes-x86_64.txt) e [Windows](../../packaging/windows/fontes-x86_64.txt) | Python e versão do plugin Chaquopy no [Gradle do app](../../android/app/build.gradle.kts) |
| FFmpeg, FFprobe e LAME | Insumos de [Linux](../../packaging/linux/fontes-midias.txt) e [Windows](../../packaging/windows/fontes-midias.txt) | Usa os mesmos [fontes do Linux](../../packaging/linux/fontes-midias.txt) na [receita Android](../../packaging/android/compilar-midias.sh), com FFprobe desabilitado |
| QuickJS-NG | — | [Insumos Android](../../packaging/android/fontes-midias.txt) |
| AppImage, NSIS e LLVM-MinGW | Listas de ferramentas de [Linux](../../packaging/linux/fontes-x86_64.txt) e [Windows](../../packaging/windows/fontes-x86_64.txt) | — |
| Kotlin, Compose, Coil, OkHttp e AGP | — | [Gradle do app](../../android/app/build.gradle.kts) |
| Gradle | — | [Configuração do Wrapper](../../android/gradle/wrapper/gradle-wrapper.properties) |
| Ferramentas de análise | `pyproject.toml` e `desktop/requirements-dev.txt` (Ruff); `desktop/package.json` e `desktop/package-lock.json` (ESLint) | Lint do Android Gradle Plugin |

Cada linha dos arquivos `fontes-*.txt` é `SHA-256 nome URL`. As receitas
recusam um insumo cujo hash não confira.

### yt-dlp (o caso mais frequente)

1. Leia as notas da versão nova do yt-dlp, procurando mudanças nos
   extratores das cinco origens (`youtube`, `instagram`, `tiktok`,
   `facebook`, `twitter`) e em `allowed_extractors`.
2. Atualize `desktop/requirements.txt` e o `.venv`; rode `python -m pytest -q`
   e `python -m pytest -q android/tests`.
3. Faça uma consulta e um download real por origem.
4. Gere os hashes das wheels novas e substitua as linhas nos locks:

   ```bash
   pip download --only-binary=:all: --platform manylinux2014_x86_64 \
     --python-version 3.14 --no-deps yt-dlp==X -d /tmp/w
   pip hash /tmp/w/*.whl
   ```

   No Windows, use `--platform win_amd64`. Não use o extra `[default]`, que traz o mutagen
   (GPL-2.0).
5. Atualize o `install(...)` do Android e rode os testes JVM e instrumentados.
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
Mudança da versão minor do Python (3.14 → 3.15) exige regenerar os locks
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

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Manutenção dos termos e endereços oficiais

### Alterar os termos

1. Edite [termos-e-privacidade.md](../transparencia/termos-e-privacidade.md).
   Preserve uma linha em branco entre títulos e parágrafos. Incremente
   a versão do documento se as condições mudarem de forma substancial.
2. Na raiz, rode `python packaging/gerar-documentos.py` para gerar o
   texto empacotado, as cópias da MIT e os avisos de terceiros do desktop.
3. Confira os arquivos com `python packaging/gerar-documentos.py --conferir`,
   a mesma verificação usada na CI.

O aceite identifica a versão e o hash do texto. A versão do aplicativo
segue o ciclo de lançamento da plataforma.

### Configurar links oficiais

Informe em `desktop/src/mediaflow/documentos/links-oficiais.json`
os destinos HTTPS aprovados pelo titular para perfil, repositório e
GitHub Sponsors (`apoio`). O canal de relatos usa o repositório com `/issues`.
Use `null` para um destino ainda indisponível. Os dois apps leem a
configuração empacotada e abrem os destinos por ação do usuário.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

**Veja também**

[![Arquitetura: componentes e contratos](../assets/marca/cartoes/arquitetura.svg)](../engenharia/arquitetura.md)
[![Testes e homologação: resultados por versão](../assets/marca/cartoes/testes.svg)](../engenharia/testes.md)
[![Contribuição: relatos e envio de código](../assets/marca/cartoes/contribuicao.svg)](../../CONTRIBUTING.md)
