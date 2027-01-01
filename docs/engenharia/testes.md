<a href="../../README.md#engenharia"><picture>
  <source media="(max-width: 600px)" srcset="../assets/marca/faixas/engenharia-celular.svg">
  <img src="../assets/marca/faixas/engenharia.svg" width="840" alt="Documentação: Engenharia. Voltar ao índice">
</picture></a>

# Testes e homologação

Cada versão tem o registro do que foi testado, em quais sistemas e o que faltou.

| Plataforma | Versões |
| --- | --- |
| Computador | [1.3.0](#computador-130) · [1.2.0](#computador-120) · [1.1.0](#computador-110) · [1.0.1](#candidato-101) · [1.0.0](#computador-100) |
| Android | [1.4.1](#android-141) · [1.4.0](#android-140) · [1.3.0](#android-130) · [1.2.0](#android-120) · [1.1.0](#android-110) · [1.0.1](#candidato-101) · [1.0.0](#android-100) |

Veja também os [testes automáticos](#validação-contínua), os
[ensaios antigos de ambiente e desempenho](#ambientes-e-desempenho) e
[o que não foi testado](#o-que-não-foi-testado). Os requisitos de cada aparelho
estão em [Compatibilidade](../usuario/compatibilidade.md).

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Computador 1.3.0

Ensaios locais de 31 de dezembro de 2026, no Fedora 45. Os pacotes publicados
são os mesmos arquivos ensaiados aqui, em ambientes descartáveis.

| Verificação | Resultado e alcance |
| --- | --- |
| Suítes, Fedora 45 | 1.517 testes Python aprovados, com Chromium, e 6 exclusivos do Windows ignorados. 174 testes JavaScript, Ruff e ESLint aprovados. |
| Firefox | Início, fila simulada, filtro, vídeo, música, tela cheia, consulta e Configurações, sem erro de execução. |
| Origens reais, sem conta nem cookies | Vídeos públicos baixados por inteiro do YouTube, do Instagram, do TikTok e do Facebook, pela interface, e do X, pela API do AppImage. **O X recusa boa parte dos pedidos** (HTTP 403) e libera por instantes, também com o yt-dlp sozinho. O download completou na terceira tentativa, com 40 segundos entre elas. |
| Biblioteca com 1.000 arquivos | Abertura em 1,1 s. Troca de vista, filtro e busca em até 0,35 s. |
| RPM no Fedora 45 e DEB no Debian 12 e no Ubuntu 22.04 | Atualização da 1.2.0 publicada, com o banco do schema 9 para o 10, coleção, playlist e arquivos intactos. Abertura pelo pacote e remoção sem tocar nos dados. |
| AppImage no Ubuntu 22.04 | Dependências, navegador padrão, sessão, interface e reinício, com a imagem extraída. |
| AppImage no Fedora 45, sessão real | Aberto pelo Nautilus com FUSE. A interface apareceu no Helium, em janela própria, com os dados numa pasta separada. |
| EXE no Windows 11 (26100) | Instalação limpa, janela própria pelo Edge, pasta aberta no Explorer e remoção com os dados preservados. Atualização da 1.2.0 com banco migrado, recuperação de troca interrompida e bloqueio com recuperação pendente. |
| Uso no Windows 11 | Vídeo e MP3 baixados do YouTube com o motor do pacote. Reprodução dos dois, desenho do som, consulta e escala de qualidades na janela própria. |
| Testes nativos no Windows 11 | 22 aprovados com o Python do pacote. Outros 26 foram ignorados, porque fabricam mídia com codificadores que o FFmpeg do pacote não traz. |

**Falta ensaiar.** O X em outra rede e o Windows 10. A máquina de teste não tem
placa de som, então no Windows a reprodução foi conferida pela tela, sem ouvir.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Computador 1.2.0

Ensaios locais de 20 e 21 de dezembro de 2026. As suítes e os pacotes usaram
mídias e dados sintéticos; as origens reais foram consultadas à parte. Os
pacotes da tabela são de um candidato anterior às correções descritas abaixo.

| Verificação | Resultado e alcance |
| --- | --- |
| Suítes, Fedora 45 | 1.353 testes Python aprovados, com Chromium 157, e 6 exclusivos do Windows ignorados. 130 testes JavaScript, 108 do adaptador Android, Ruff e ESLint aprovados. |
| Fedora 45, Ubuntu 22.04 e Debian 12, raízes descartáveis | RPM e DEB: instalação limpa, remoção e atualização da 1.1.0, com o banco do schema 8 para o 9 e arquivos preservados. |
| AppImage, Fedora 45 | `validar.py` aprovado, com e sem FUSE. Da 1.1.0 para a 1.2.0, biblioteca, playlist, coleção, fila, destino, aceite e sessão foram preservados. A 1.1.0 recusou o banco novo sem alterá-lo e voltou a abrir a cópia anterior. |
| Windows 11 LTSC, build 26100.9974, VM, conta comum | EXE candidato `b2a643b1…`: atualização da 1.1.0 publicada com biblioteca, playlist, coleção, fila, destino, preferência de aviso, aceite e sessão preservados; interface e reprodução no Edge 159; transferência de 6 arquivos na mesma unidade; exportação do backup; encerramento; remoção sem alterar dados; instalação limpa; 6 testes nativos aprovados. **A restauração do backup falhou** (HTTP 500, nada gravado). Com a correção aplicada à instalação de ensaio, foi aprovada. |
| Origens reais, AppImage candidato, sem conta nem cookies | Uma mídia com licença livre ou de domínio público por origem, conferida com FFprobe e decodificada por inteiro: YouTube (trecho em 2160p VP9 e M4A), Facebook, Instagram (sem áudio na origem), TikTok e X. Links `facebook.com/share/v` e `/share/r` aprovados só depois da correção abaixo. |

Tempos no servidor local, em 16 execuções por formato (i5-13420H, origem HTTP
em loopback). Não incluem a extração nem a transferência pela internet.

| Mídia | Iniciar o processo | Juntar ou converter | Total, mediana | Total, p95 |
| --- | ---: | ---: | ---: | ---: |
| MP4 1080p, 10 min, 301 MB | 0,26 s | 0,57 s | 1,32 s | 1,57 s |
| MP4 2160p em VP9, 3 min, 454 MB | 0,24 s | 0,96 s | 1,65 s | 1,83 s |
| MP3, 10 min | 0,24 s | 6,41 s | 6,85 s | 7,94 s |
| M4A, 10 min | 0,24 s | 0,35 s | 0,84 s | 0,89 s |

| Com 20.000 itens | Mediana |
| --- | --- |
| Página da biblioteca | 40 ms |
| Busca por título | 154 ms |
| Exportação do backup | 1,4 s |
| Restauração numa lista vazia | 3,1 s |

MP4 1080p, MP3 e biblioteca ficaram equivalentes à 1.1.0.

**Correções.** Os ensaios mostraram dois defeitos dos recursos novos. Os pacotes publicados contêm as
duas correções.

- A cópia feita antes da restauração era sincronizada por um descritor só de leitura, o que o Windows
  recusa.
- A resolução dos links de compartilhamento podia escolher um endereço IPv6 em rede sem essa rota.

**Pacotes publicados.** O workflow definitivo `50821716514` passou nos 9 jobs, no commit
`1c1fea7b8fc6a4dc77ea363fb5e4a62cf5347ae0`.

| Pacote definitivo | O que passou |
| --- | --- |
| RPM e DEB | Instalação, remoção e atualização da 1.1.0 no Fedora 45, no Ubuntu 22.04 e no Debian 12 |
| EXE, no Windows 11 | Atualização da 1.1.0 com os dados preservados, restauração do backup em lista vazia e no banco atualizado, e encerramento |
| AppImage, no Fedora 45 | FUSE e janela real |

Os 13 arquivos da [release](https://github.com/Jczarf/MediaFlow/releases/tag/computador-v1.2.0) tiveram
seus hashes conferidos no GitHub antes da publicação, em 21 de dezembro de 2026.

**Limites.** Não foram ensaiados o Firefox, o Windows 10, a transferência entre
unidades no Windows nem os links `fb.watch`, `instagram.com/share` e
`tiktok.com/t`, sem exemplo com licença verificável. Um link `vt.tiktok.com` foi
recusado pelo TikTok nesta rede. Links `/share/r` que levam a `story.php` não são
aceitos.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Computador 1.1.0

Validação do candidato no commit `1d3bdc9e26b0c4e9d8922f057245ff02f0a4c5e2`.

| Verificação | Resultado e alcance |
| --- | --- |
| Workflow de candidato `48674503069` | 9 de 9 jobs aprovados. Na CI Linux, 968 testes Python do computador passaram e 6 específicos do Windows foram ignorados. Também passaram 122 testes JavaScript e 57 testes Python do Android. |
| Fedora 45, Ubuntu 22.04 e Debian 12 | Instalação limpa, atualização sobre a 1.0.1 e remoção aprovadas. No Fedora 45, o AppImage passou com FUSE e em sessão gráfica Chromium/Wayland: abertura, configurações, preservação do campo de consulta e encerramento. |
| Integridade | Os quatro binários e os dois arquivos de fontes correspondiam aos artefatos exatos do candidato. O SHA-256 do ZIP e os hashes dos seis arquivos foram conferidos. |
| Windows 10 LTSC, build 19044, VM descartável | Atualização da 1.0.1 para a 1.1.0 pelo EXE, com marcador e aceite anterior preservados durante a instalação. A nova versão exigiu o aceite dos termos 1.2. O motor ficou pronto e o programa encerrou normalmente. O Edge abriu **Sobre o MediaFlow** e exibiu a versão 1.1.0. O Internet Explorer, navegador padrão da VM, exibiu o aviso de incompatibilidade. |
| Windows 11 LTSC, build 26100, VM descartável | Atualização da 1.0.1 para a 1.1.0, preservação dos dados de ensaio, novo aceite, motor e encerramento aprovados. A reinstalação com lançador bloqueado restaurou a versão anterior à tentativa. Remoção e reinstalação preservaram os hashes do marcador, banco, token e aceite; o motor voltou a funcionar sem novo aceite. A versão 1.1.0 abriu no Edge. |

**Limites.** A remoção e a recuperação sob falha foram repetidas no Windows 11,
não no Windows 10. Os ensaios locais não repetiram downloads reais nem os seis
testes exclusivos do Windows ignorados na CI Linux.

**Pacotes publicados.** A ficha AppStream foi corrigida no commit
`225b12ec3c8f5bb834b8634dc7e1c04333e7ccbc`. O workflow definitivo `48687316195` passou nos 9 jobs.

- **Comparação dos artefatos.** Confirmou a equivalência do código e das fontes, com diferenças de
  metadados de compilação, caches e caminhos de build.
- **AppImage definitivo.** Passou com FUSE.
- **EXE definitivo, no Windows 11.** Passou na reinstalação, preservação dos dados, motor e
  encerramento.
- **Hashes.** Os 13 arquivos da
  [release](https://github.com/Jczarf/MediaFlow/releases/tag/computador-v1.1.0) foram conferidos no
  GitHub antes da publicação, em 10 de dezembro de 2026.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Android 1.4.1

Ensaios locais de 31 de dezembro de 2026 da versão **1.4.1 (27)**.
A [CI](https://github.com/Jczarf/MediaFlow/actions/runs/53053840197) passou no commit `5ea32ff` da [release](https://github.com/Jczarf/MediaFlow/releases/tag/android-v1.4.1).

| Verificação | Resultado e alcance |
| --- | --- |
| JVM, Python e lint | 264 testes JVM e 124 testes Python aprovados. Lint com 0 erros e 81 avisos. |
| Testes instrumentados, emulador API 35 | 94 testes aprovados. Outros 31 são opcionais e não rodaram nessa bateria. Os de navegação, música e vídeo foram executados à parte e aprovados. |
| Atualização, emulador API 35 | APK assinado instalado sobre a 1.4.0 (26). O vídeo da biblioteca foi mantido, com o mesmo hash, e tocou. |
| Uso, emulador API 35 | Um vídeo do YouTube em 1080p e um MP3 baixados e reproduzidos. |
| Pacote | Mesmo certificado e mesmas permissões da 1.4.0. ZIP e 140 ELF alinhados a 16 KB. |

**Limites.** Não houve ensaio em aparelho físico. A nova tentativa após uma
recusa e a legenda com nome próprio foram conferidas só por testes automáticos.
Os downloads de outras plataformas não foram repetidos nesta versão. O emulador
não decodifica 2160p a 60 quadros por segundo.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Android 1.4.0

Ensaios locais de 21 e 22 de dezembro de 2026 da versão **1.4.0 (26)**.
A [CI](https://github.com/Jczarf/MediaFlow/actions/runs/51125450730) passou no commit `4c341eb` da [release](https://github.com/Jczarf/MediaFlow/releases/tag/android-v1.4.0).

| Verificação | Resultado e alcance |
| --- | --- |
| JVM, Python e lint | 263 testes JVM e 122 testes Python aprovados. Lint com 0 erros e 81 avisos. |
| Atualização, emulador API 35, 360 dp | APK assinado instalado sobre a 1.3.0 (25). Três mídias, uma coleção e o aceite dos termos preservados, com os mesmos hashes. |
| Atualização, Galaxy S25, Android 17 | APK assinado instalado sobre a 1.3.0 (25) em uso. Data da primeira instalação preservada e SHA-256 dos 297 arquivos iguais antes e depois. |
| Widget e atalhos, Galaxy S25 | O widget tocou e pausou a biblioteca com o app em segundo plano. Os três atalhos do ícone abriram a tela certa com o app já aberto. |
| Pacote | Mesmo certificado e mesmas permissões da 1.3.0. ZIP e 140 ELF alinhados a 16 KB. |
| Galaxy S25, pacote isolado | Música, navegação, vídeo, widget, notificações e downloads simultâneos aprovados. Um MP3 e um vídeo em 1080p baixados e reproduzidos. A assinatura do Android Auto instalado foi aceita. |
| Arquivo apagado fora do Android, emulador API 35 | O vídeo foi baixado de novo e salvo com `(1)` no nome. |
| Biblioteca com 1.500 mídias, emulador | Abertura em 0,99 s, com 152 MB de memória. |

**Limites**

- O Android Auto não foi testado em um carro.
- A atualização com um download em andamento não foi testada.
- O emulador usou um aceite de termos de teste.
- A correção da legenda do vídeo foi testada só no emulador.
- Um teste de retomada da música travou uma vez no Galaxy S25 e passou nas cinco repetições. A causa não
  foi encontrada.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Android 1.3.0

Ensaios locais de 19 e 20 de dezembro de 2026 da versão **1.3.0 (25)**.
A [CI](https://github.com/Jczarf/MediaFlow/actions/runs/50653482473) passou no commit `bb286bc` da [release](https://github.com/Jczarf/MediaFlow/releases/tag/android-v1.3.0).

| Verificação | Resultado e alcance |
| --- | --- |
| JVM, Python e lint | 192 testes JVM e 108 testes Python aprovados. Lint com 0 erros e 62 avisos. |
| Atualização direta, Galaxy S25 | APK da release instalado sobre a 1.2.0 (24), sem remoção. A data da primeira instalação, 498 registros de áudio e três agrupamentos foram preservados. Os nomes e SHA-256 dos 493 arquivos da pasta coincidiram antes e depois. |
| Qualidades, Galaxy S25 | A consulta de um vídeo público do YouTube ofereceu de 144p a 2160p, MP3 e M4A. Nenhum download foi iniciado nesse ensaio. |

**Limites.** A atualização foi testada em um único aparelho físico. Os
registros privados não tinham cópia, porque a exportação recusa bibliotecas
com mídias indisponíveis.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Android 1.2.0

Ensaios locais de 17 de dezembro de 2026 da versão **1.2.0 (24)**.
A [CI](https://github.com/Jczarf/MediaFlow/actions/runs/50411567856) passou no commit `19930e5` da [release](https://github.com/Jczarf/MediaFlow/releases/tag/android-v1.2.0).

| Verificação | Resultado e alcance |
| --- | --- |
| JVM, Python e lint | 173 testes JVM e 57 testes Python aprovados. Lint com 0 erros e 50 avisos. |
| Galaxy S25, pacote e pasta isolados | 34 casos instrumentados aprovados; um caso de exportação com árvore autorizada não foi executado. |
| Recuperação de vínculo | Um MP3 sintético foi movido de uma pasta depois removida. A busca pela árvore autorizada restaurou o registro, preservando ID, título, origem, coleção e SHA-256. Duas cópias idênticas exigiram revisão. |
| Navegação, Galaxy S25 | Dois testes instrumentados aprovados: retorno entre abas e configurações, preservação do rascunho e da busca, filtro e posição da Biblioteca, seleção, fila e player. Gestos pelas duas bordas confirmaram o retorno a Consultar e a saída pelo Android a partir dessa tela. |
| Consulta, Galaxy S25 | Com o campo vazio, a onda ocupou o espaço livre. Ao abrir o teclado, ela saiu e o campo continuou visível. |
| Prévia de importação, JVM e Galaxy S25 | Testes de busca vazia, ambiguidade, mídia já registrada e resultados mistos. No aparelho, duas cópias idênticas geraram uma única pendência, sem contagens zeradas nem opção de importar. |
| Busca em coleção, Galaxy S25 | Na mesma consulta, os 15 resultados foram mantidos. A tela exibiu um botão de reprodução, a seleção ao lado da contagem e os filtros completos em duas linhas. |
| Integridade durante os ensaios isolados | A instalação oficial 1.1.0 (23) manteve as datas de instalação e atualização. Os hashes dos 492 arquivos da pasta oficial coincidiram antes e depois. |
| Atualização direta, Galaxy S25 | APK assinado com o mesmo certificado instalado sobre a 1.1.0 (23), sem remoção. A data da primeira instalação, 498 registros de áudio e três agrupamentos foram preservados. |
| Recuperação em biblioteca existente | Restaurados 146 vínculos, sem adicionar registros. A segunda busca encontrou zero mídias novas ou vínculos a restaurar. Cinco duplicidades lógicas e um arquivo já reivindicado ficaram fora da seleção. Os seis arquivos estavam presentes, com hashes do manifesto anterior e entradas acessíveis em outras playlists. Reprodução de uma faixa restaurada e fila com 146 áudios acessíveis confirmadas. Os caminhos e SHA-256 dos 493 arquivos da pasta original coincidiram antes e depois; a cópia local também foi conferida. |

**Limites.** A atualização foi testada em um único aparelho físico. Os seis
registros bloqueados permaneceram intactos. A cópia dos arquivos
compartilhados não inclui os registros privados do aplicativo.


<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Android 1.1.0

Homologação local de 10 de dezembro de 2026 do candidato **1.1.0 (23)**
para a tag `android-v1.1.0`.

| Verificação | Resultado e alcance |
| --- | --- |
| JVM, Python e lint | 163 testes JVM e 57 testes Python aprovados. Lint com 0 erros e 50 avisos. |
| Instrumentados, emulador API 35, pacote isolado | 35 casos selecionados aprovados. Na primeira rodada, 33 passaram. Os dois condicionados ao acesso pelo seletor do Android passaram após conceder escrita persistente em pasta de teste para exportação e leitura para o caso de ambiguidade. |
| APK oficial, Galaxy S25 | Atualização direta da 1.0.1 com o mesmo certificado e preservação do registro da primeira instalação. Consulta real aprovada. O estado **Cancelado** apareceu 2,4 s após a confirmação. |
| Biblioteca, MP3 sintético | Importação, exportação, prevenção de duplicidade, retirada de vínculo e recuperação pela interface aprovadas. Os hashes SHA-256 do original, da cópia e do manifesto permaneceram iguais após a recuperação. A exportação também conferiu a organização e a origem dos registros. |

No Galaxy S25, a coleção tinha 159 mídias (7 vídeos, 152 áudios, 1,4 GB).

| Uso | Jank medido | Quadros | P95 |
| --- | --- | --- | --- |
| Navegação | 2,47% | 405 | — |
| Consulta | 0,42% | 953 | — |
| Rolagem de áudios | 3,46% | 665 | 10 ms |
| Expandir, rolar e recolher | 2,09% | 430 | 8 ms |

Na amostra de rolagem, o Perfetto registrou 17 apresentações atrasadas por `App Deadline Missed`.

**Limites.** A biblioteca oficial não foi contada antes da atualização.
Os ensaios cobrem uma seleção de cenários e origens. As medições de fluidez
valem para o aparelho e a taxa de atualização ensaiados.

A versão foi publicada na tag `android-v1.1.0`, no commit
`a24358002e4d9a4bc84382e0e97bb76bc673cca2`. A CI Linux
`48665669357` foi aprovada. O aviso de atualização real foi confirmado
no emulador com a versão 1.0.1 instalada.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Candidato 1.0.1

Registro de 9 e 10 de dezembro de 2026. Os binários da release correspondem ao
commit `06a6b19f18f9028ff5fc8dd77838da9a705b11e8`, anterior a esta revisão
documental.

| Verificação | Resultado e alcance |
| --- | --- |
| Desktop, execução `48348486296` do workflow de candidato | Nove jobs aprovados, incluindo CI, geração dos quatro instaladores, conferência da composição e instalação limpa e remoção na matriz Fedora 45, Debian 12 e Ubuntu 22.04. A compilação Windows ocorreu em Linux. |
| Windows 10 LTSC, build 19041, VM | Instalação da 1.0.0 e atualização com o EXE exato da 1.0.1; preservação de dados sintéticos e aceite dos termos, motor pronto e encerramento normal. Interface aberta no Edge 158. |
| Android | Build release, 162 testes JVM e lint (0 erros e 50 avisos); atualização da 1.0.0 (21) para a 1.0.1 (22) e abertura do APK assinado no Galaxy S25 ARM64. Download aprovado em teste manual pelo mantenedor. |
| Integridade | Os hashes dos instaladores e arquivos de fontes conferiram com os arquivos locais enviados aos rascunhos das releases. |

**Limites**

- **Linux.** A matriz desta execução não testou atualização de uma release base. Foi usado o modo de
  primeira publicação.
- **Windows.** O ensaio 1.0.1 não incluiu download real nem repetiu a matriz Windows 11.
- **Android.** O emulador não iniciou. O ensaio físico confirmou instalação, abertura e download, sem
  registro independente da reprodução da mídia.

A CI do commit documental `132edbb`
([execução 48570911502](https://github.com/Jczarf/MediaFlow/actions/runs/48570911502)) também foi
aprovada. Os resultados históricos mantêm seu alcance original.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Reorganização do código

A reorganização que moveu o aplicativo do computador para `desktop/` entrou no commit `1abe7e8` do repositório original. A rodada abaixo foi registrada em 8 de dezembro de 2026, antes da geração dos novos artefatos da 1.0.1.

| Verificação | Resultado |
| --- | --- |
| Testes Python (computador e adaptador Android) | 1.019 aprovados, 6 ignorados (específicos do Windows) |
| Testes JavaScript | 122 aprovados |
| Ruff, ESLint, links e documentos embarcados | Sem erros |
| Android JVM | 162 aprovados |
| Android instrumentados (8 classes, Android 15 x86_64) | 37 aprovados, 1 ignorado (condicional) |
| Android lint | 0 erros e 50 avisos, os mesmos da versão publicada |
| APK | Mesmas entradas e componentes do manifesto; bibliotecas nativas idênticas às do APK publicado |
| Wheel e sdist | Mesmos arquivos do pacote anterior; wheel instalada e executada fora do código-fonte |
| AppImage (Ubuntu 22.04) | `validar.py` aprovado, com FUSE; aberto na sessão gráfica real com o navegador padrão |
| RPM (Fedora 45) e DEB (Debian 12) | Atualização da 0.8.2 e substituição da 1.0.0 publicada, com dados preservados e reabertos |
| Windows 11 LTSC e Windows 10 LTSC 2021, VMs, conta comum | Atualização da 0.8.2, substituição da 1.0.0 publicada com dados e termos aceitos, execução, recusa da desinstalação com o programa aberto, encerramento e desinstalação preservando os dados |

### Limites da rodada

- **Android.** A execução instrumentada cobriu oito classes. O Gradle
  pode mostrar `Finished 39` para 38 casos porque a suposição JUnit que
  ignora um teste gera um evento extra. Use o relatório XML como referência.
- **AppImage.** A abertura gráfica foi inferida pelos registros do servidor
  e pelos arquivos gerados pela interface, sem captura de tela.
- **Windows 10.** O Internet Explorer era o navegador padrão da VM e recebeu
  o aviso de navegador antigo. A licença de avaliação estava expirada.
- **Artefatos.** Builds funcionalmente equivalentes podem ter hashes
  diferentes. Os instaladores ensaiados nessa rodada tinham hashes
  diferentes dos publicados.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Validação contínua

| Verificação atual | O que executa |
| --- | --- |
| [CI Linux](../../.github/workflows/testes.yml) | Ruff, ESLint, documentação e suítes Python e JavaScript, com Chromium e testes do adaptador Python do Android. |
| [Candidato desktop](../../.github/workflows/candidato-desktop.yml) | Reusa a CI, gera quatro pacotes e confere hashes e composição. A matriz Linux faz instalação limpa e remoção, e testa atualização quando há release base. A etapa Windows compila e inspeciona o instalador no Linux. |
| [Validação em Windows](distribuicao.md#validação-no-windows) | Executa o instalador em Windows, incluindo integração gráfica e verificações nativas. |
| [Validação Android](desenvolvimento.md#testes-do-android) | Compila o APK, executa lint e testes JVM, e roda os instrumentados em emulador ou aparelho dedicado. |

Para comparar binários com os resultados, consulte a versão ou o commit
registrado em cada rodada.

### Contratos verificados pelas suítes

Os exemplos abaixo identificam as asserções que protegem comportamentos
críticos. Os resultados de cada execução estão nos registros por versão;
a presença de um teste não comprova sua execução em todos os ambientes.

| Risco | Critério de aprovação | Teste |
| --- | --- | --- |
| Criação duplicada após resposta perdida | A mesma chave e o mesmo pedido recuperam a identidade; outro corpo recebe 409 e uma tarefa excluída recebe 410 sem recriação. | [test_downloads_api.py](../../desktop/tests/integration/test_downloads_api.py), `test_download_idempotente_reabre_e_nao_recria_excluido` |
| Reserva simultânea da fila | Duas conexões concorrentes reservam somente a tarefa mais antiga; a segunda permanece pendente. | [test_repositorio_tarefas.py](../../desktop/tests/integration/test_repositorio_tarefas.py), `test_reserva_concorrente` |
| Interrupção entre publicação e confirmação no banco | A recuperação remove a saída não confirmada e preserva o arquivo com estado concluído. Os casos usam arquivos sintéticos. | [test_supervisor.py](../../desktop/tests/integration/test_supervisor.py), `test_recuperacao_arquivo_publicado_sem_commit` e `test_recuperacao_preserva_concluido` |
| Consulta indevida de dados locais | Sem sessão, as rotas privadas retornam 401; tokens inválidos são recusados. | [test_sessao.py](../../desktop/tests/integration/test_sessao.py), `test_sem_sessao_nada_e_exposto` e `test_cookie_ou_bearer_invalidos_sao_recusados` |
| Acesso à rede local pelo motor desktop | Redirecionamentos e nomes que resolvem para loopback têm a conexão bloqueada. | [test_rede.py](../../desktop/tests/unit/test_rede.py), `test_redirecionamento_para_outro_endereco_local_e_bloqueado` e `test_host_da_lista_que_resolve_para_loopback_e_bloqueado` |
| Publicação incompleta no Android | A saída parcial é removida, a tarefa fica interrompida e a cópia pendente conserva seu hash e tamanho. | [ArmazenamentoTest.kt](../../android/app/src/androidTest/java/com/mediaflow/android/ArmazenamentoTest.kt), `publicacaoExternaIncompletaNaoApagaCopiaPendenteValida` |
| Autorização de pasta recusada no Android | A operação falha sem registrar uma autorização inexistente; uma árvore sem permissão persistida não pode ser enumerada. | [RecuperacaoBibliotecaTest.kt](../../android/app/src/androidTest/java/com/mediaflow/android/RecuperacaoBibliotecaTest.kt), `autorizacaoRecusadaNaoDeixaRastreamentoFicticio` e `arvoreSemPermissaoPersistidaNaoPodeSerEnumerada` |

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Computador 1.0.0

Publicada em 6 de dezembro de 2026, a partir do
build `35e3f80` (CI 47677226718 do repositório original),
que passou nos nove jobs da CI, gerou os quatro instaladores e os dois arquivos de
fontes. A CI do candidato anterior `40072c3` (47592764504)
registrou 963 testes Python aprovados (6 ignorados, específicos do Windows),
122 JavaScript, 19 do adaptador Android, Ruff, ESLint e documentação.

| Ambiente | Ensaios aprovados |
| --- | --- |
| Fedora 45, Ubuntu 22.04 e Debian 12, x86_64 | Instalação limpa, atualização da 0.8.2, migração e remoção preservando os dados, em contêineres; AppImage com FUSE no Fedora |
| Windows 11 LTSC x64, VM, conta comum | EXE da CI: instalação limpa, atualização, recuperação e remoção preservando os dados |
| Windows 10 LTSC 2021 x64 (build 19044), VM | Candidato anterior ao build publicado: instalador, 38 testes nativos e três testes no Edge |
| Linux, carga prolongada | 7.200 s, cerca de 1,4 milhão de leituras e 25 mil escritas, SQLite íntegro, 600 arquivos intactos e seis reinícios |
| Windows 11, carga prolongada | 7.201 s de carga acumulada, 928.638 leituras, 23.495 escritas, 600 arquivos intactos e seis reinícios; p95 de 138,8 ms e RSS de 87,7 a 92,2 MiB. O host suspendeu duas vezes: não foi um ensaio ininterrupto |

Os seis artefatos e seus checksums foram conferidos de novo no rascunho da
release, byte a byte, antes da publicação. O atualizador da 0.8.2 reconheceu os
instaladores pela API pública. Em 8 de dezembro de 2026, o EXE publicado também
foi instalado e executado no Windows 10 LTSC 2021, como etapa da validação da
[reorganização do código](#reorganização-do-código).

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Android 1.0.0

Publicada em 8 de dezembro de 2026. O APK foi gerado do commit
`344300c` do repositório original; a tag `android-v1.0.0` aponta para
`6fddbcd`. Entre esses commits, as alterações em `android/` e
`packaging/android/` se limitam ao README do Android.

### APK publicado

- **Código.** 162 testes JVM aprovados. Lint release com 0 erros e 50 avisos.
- **Pacote.** APK release assinado, com conferência de 140 binários ELF
  (70 por ABI), das licenças e das fontes do motor.

<details>
<summary><strong>O que o lint sinalizou</strong></summary>

46 avisos sugerem extensões KTX. Os demais tratam de gravação síncrona
de preferências (para persistir a autorização), atributo de API recente,
ChromeOS (o APK contém x86_64) e serviço musical exportado, com acesso
limitado ao app e aos controladores confiáveis do sistema.

</details>

### Emuladores

A rodada instrumentada completa foi no commit `c8e2565`. Foram
63 testes aprovados no Android 15, com nove condicionais fora da regressão.
A compatibilidade usou sete classes, num emulador por vez.

| Ambiente | Executados sem falha | Condicionais não executados |
| --- | ---: | ---: |
| Android 8 (API 26), x86_64 | 49 | 7 |
| Android 10 (API 29), x86_64 | 55 | 1 |
| Android 15 (API 35), x86_64 | 63 | 9 |
| Android 16 (API 36), x86_64, páginas de 16 KiB | 55 | 1 |

### Aparelho físico

Samsung Galaxy S25 (SM-S931B), ARM64, API 37, com o APK release assinado com a
chave definitiva:

- **Atualização da 0.8.1:** feita por cima, sem desinstalar. A data da primeira
  instalação, os 151 áudios da biblioteca, a pasta autorizada e a permissão de
  notificações foram preservados. A reprodução retomou uma fila de 150 itens.
- **Backup:** o manifesto gerado tem os 151 arquivos com SHA-256, e todos
  conferiram com os arquivos da pasta autorizada.
- **Interface:** inspecionada em 1080 × 2340, 480 dpi e fonte a 130%. Seletor
  parcialmente visível, títulos truncados e textos densos no backup ficaram como
  melhorias não críticas.
- **Recuperação:** a busca reconheceu os 151 arquivos já registrados, sem
  duplicar. Não houve restauração de arquivos ausentes no aparelho físico.
- **Cancelamento:** um download de 1h01min em 1080p cancelado pela interface
  terminou como **Cancelado**, sem arquivo final.

| Origem | Resultado | Arquivo conferido com FFprobe |
| --- | --- | --- |
| YouTube | Download concluído | H.264/AAC, 256 × 144, 161,47 s |
| X | Download concluído | H.264/AAC, 720 × 1280, 18,75 s |
| Instagram | Download concluído | H.264/AAC, 720 × 1280, 44,93 s |
| TikTok | Download concluído | H.264/AAC, 720 × 1280, 108,03 s |
| Playlist do YouTube | 10 itens listados; um selecionado e publicado | H.264/AAC, 640 × 360, 29,81 s |
| Facebook | A primeira amostra exigiu login. Depois da correção dos links compartilhados, um link real foi resolvido e baixado | MP4 de 4,2 MB, não analisado com FFprobe |

As amostras foram publicações da NASA. Os links compartilhados do Instagram e
do TikTok (`/share/...` e `/t/...`) foram confirmados pelo mantenedor no
aparelho, em validação manual relatada, sem nova inspeção dos arquivos. Uma
amostra por origem não garante o funcionamento de todos os links.

### Ensaios condicionais

Os condicionais rodam mediante um argumento explícito em emulador ou
perfil descartável. Os resultados abaixo são do Android 15 x86_64, com
mídias sintéticas e respostas HTTP controladas.

- **`BenchmarkLocalTest#perfilLocal`** (`benchmark_local 1`): inicialização do
  Python com mediana de 441 ms; recortes MP3 e MP4 de cerca de 100 ms; PSS de
  101,8 para 144,5 MiB. Não cobre interface, rede nem aparelhos ARM64.
- **`EnduranceLocalTest#recortesRepetidos`** (`endurance_local 1`,
  `ciclos 240`): 240 recortes em 27,5 s, sem crescimento contínuo de PSS nem de
  descritores. Não cobre estabilidade por horas nem picos do FFmpeg.
- **`EnduranceFilaTest#publicarEmSequenciaComReproducao`** (`endurance_fila 1`,
  `tarefas 120`): 120 mídias publicadas com hashes conferidos enquanto um player
  tocava, sem erro do player. Não cobre extratores Python nem o serviço musical
  real.
- **`CicloMusicaTest`** (`ciclo_musica 1`): reconexões do controlador sem
  interromper a faixa nem executar comando antigo. Não cobre morte do serviço
  nem continuidade sonora.
- **`EncerramentoFilaTest`** (condicional): após `am force-stop`, a tarefa ativa
  fica interrompida, a parcial é removida e a fila continua. Não cobre retomada
  por faixa HTTP nem falta de memória.

```sh
adb shell am instrument -w -e class 'com.mediaflow.android.<Teste>' -e <argumento> 1 \
  com.mediaflow.android.test/androidx.test.runner.AndroidJUnitRunner
```

Os resultados de cada ensaio são registrados no logcat (`MF-Benchmark`,
`MF-Endurance` e `MF-EnduranceFila`). Ensaios de interação aleatória (Monkey,
520 eventos em três sementes) não registraram crash nem ANR, mas não medem
cobertura de telas.

**Regressão de interrupção.** `InterrupcaoFilaTest` confirma que cancelamento e interrupção encerram a
tarefa em estados distintos e deixam a seguinte publicar. Não cobre latência em
rede real.

**Fila sem gravar em Downloads.** Com `-e armazem_isolado 1`, `EnduranceFilaTest`,
`InterrupcaoFilaTest` e `AntecipacaoFilaTest` publicam em `cache/` do pacote de
teste, e não em `Download/MediaFlow`. Exige Android 10 ou posterior e não
exercita o MediaStore.

**Instagram, Facebook, TikTok e X (Android 1.3.0).** Em 2026-12-19, `RedesRedeTest`
consultou e baixou uma publicação de cada rede num Galaxy SM-S931B com Android 17.
As licenças foram conferidas no Wikimedia Commons.

| Rede | Publicação | Baixado e validado |
| --- | --- | --- |
| Instagram | [Wikimedia Foundation](https://www.instagram.com/p/DaYVdwCB27U/), CC BY-SA 4.0 | MP4 360p, MP3 e M4A |
| Facebook | [Embaixada dos EUA na Guiana](https://www.facebook.com/USEmbassyGeorgetown/videos/1024077889206287/), domínio público | MP4 360p e MP3 |
| TikTok | [Governo dos EUA](https://www.tiktok.com/@cabinet/video/7644628485444586782), domínio público | MP4 576p, MP3 e M4A |
| X | [NOAA Fisheries](https://x.com/NOAAFisheries/status/1876783672105267506), domínio público | MP4 320p e MP3 |

Um vídeo por rede não mostra quais qualidades ela oferece. `AudioDoVideoInstrumentadoTest`
confere, com o extrator instalado e duas faixas locais diferentes, que o M4A do
TikTok tem os mesmos quadros AAC do vídeo e que o MP3 dura o vídeo inteiro.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Ambientes e desempenho

Medições das versões 0.6.0 a 0.8.2. As mais recentes estão na seção de cada versão.

<details>
<summary><strong>Ver ambientes, tempos e consumo de versões anteriores</strong></summary>

| Sistema | Ambiente | Versão |
| --- | --- | --- |
| Linux | AppImage no Fedora 45 (Intel i5-13420H), de 96 MB a 2 GB de RAM e de 25% de um núcleo a todos | 0.8.0 |
| Linux | RPM e DEB no Fedora 45, Ubuntu 22.04 e Debian 12, em VM; RPM pela loja do Fedora 45, com **Abrir** | 0.8.0 e 0.8.2 |
| Linux | AppImage extraído no Ubuntu 22.04 e 24.04, Debian 12 e 13, Fedora 43, AlmaLinux 10, openSUSE Leap 15.6 e Arch | 0.8.0 |
| Windows | Windows 11 26H2 em VM, instalação limpa, com 4 GB e 4 núcleos e com 2 GB e 2 núcleos | 0.8.1 |
| Processadores antigos | Emulação de Opteron G1, Conroe, Nehalem e Haswell | 0.8.0 |
| Android | Emuladores Android 8 e 9; Android 12, 15 e 16; Android 15 com páginas de 16 KB | 0.8.0, 0.8.1 e 0.6.0 |
| Interface web | Chromium com processador até 20 vezes mais lento e até 20.000 itens | 0.8.1 |

Os vídeos de teste são do filme livre Big Buck Bunny. Os registros não informam
repetição e dispersão de todas as medidas, e os tempos de rede dependem da origem.

Os tempos e consumos abaixo são medições históricas, não previsões para
um aparelho ou conexão diferentes.

### Computador

| Recursos | Abrir | Consultar | MP4 360p, 10 min | MP3, 10 min |
| --- | --- | --- | --- | --- |
| Sem limite | 1,4 s | 4,8 s | 14,6 s | 35 s |
| 1 GB, metade de um núcleo | 2,7 s | 7,5 s | 13,3 s | 74 s |
| 512 MB, um quarto de núcleo | 5,4 a 6,5 s | 13,1 s | 22,9 s | 217 s |
| 256 MB, um quarto de núcleo | 5,5 a 8,5 s | 16,8 s | Não recomendado | Não recomendado |
| Windows, 4 GB e 4 núcleos | 14 a 18 s na 1ª vez; depois 1 s | — | 14 s | 30 s |
| Windows, 2 GB e 2 núcleos | 3,6 a 4,6 s | — | 13 s | 45 s |

| Medida | Resultado |
| --- | --- |
| Memória parado | Linux 81 MB; Windows 94 MB |
| Processador parado | 0,5% a 1%; com a janela aberta, 0,9% (500 itens) a 4,2% (20.000) |
| Pico baixando e convertendo | Cerca de 450 MB no Linux, 337 MB no Windows |
| Conversão para MP3 | 41 vezes mais rápida que a duração com um núcleo; 16 com metade; 6 com um quarto |
| Rolagem da biblioteca com 20.000 itens | 60 quadros por segundo |
| Busca em 20.000 itens | 0,13 s; 0,95 s com 512 MB e um quarto de núcleo |

### Android

| Emulador | Abrir | Com 1.000 itens | Memória parado |
| --- | --- | --- | --- |
| Android 8, 1 núcleo, 1,5 GB, 480 × 800 | 0,15 s | 0,23 s | 43 MB |
| Android 9, 2 núcleos, 1,5 GB | 0,4 a 0,5 s | 0,7 a 0,8 s | 44 MB |
| Android 12, 2 núcleos, 2 GB | 0,95 s | 0,95 s | 50 MB |
| Android 15, 2 núcleos, 2,5 GB | 1,0 s | 1,0 s | 51 MB |
| Android 16, 4 núcleos, 4 GB, 1600 × 2560 | 1,0 a 1,4 s | 1,0 a 1,1 s | 47 MB |
| 1 GB, com um quarto de núcleo | 5 a 8 s | — | — |

Baixar 288 MB em 1080p levou cerca de 1 minuto num núcleo. Com 1 GB de RAM,
consulta e download funcionaram, com preparo de alguns minutos. O emulador
desenha a tela por software; a fluidez medida nele não vale para um aparelho.

</details>

### Situações adversas

Desde o Computador 1.3.0 e o Android 1.4.0, uma queda de internet devolve o
download à fila, que tenta de novo.

| Situação provocada | Computador | Android |
| --- | --- | --- |
| Fechar a janela durante o download | Continua | Continua até o fim |
| Encerrar o programa ou o processo à força | **Interrompido** ao reabrir | **Interrompido** ao reabrir |
| Reiniciar no meio | **Interrompido**, pelas suítes | **Interrompido** |
| Cortar a internet | Falha com o motivo, pelas suítes | Falha com o motivo |
| Tela apagada, com economia profunda de energia (Doze) | — | Concluiu (Android 15, modo `IDLE`) |
| Passar do limite de 6 horas do Android 15, reduzido para 60 s | — | **Interrompido**, "pelo Android" |
| Disco quase cheio | "Espaço insuficiente" | Pelas suítes |
| Marcador de execução vazio ou corrompido | Abre; **Interrompido** | Não se aplica |
| Lista de downloads zerada ou cortada | Abre, guarda a antiga e avisa | Pelas suítes |
| Pasta de downloads ausente | Abre e avisa | Pelas suítes |
| Pasta em exFAT | Recusada, com aviso | Não se aplica |

No Android, os cenários rodaram no 8, no 9 e no 12; no 15, todos menos tirar dos
recentes; no 16, encerrar à força, forçar parada e o limite de 6 horas. O
comportamento esperado está em [Fechar, suspender ou desligar](../usuario/uso.md#fechar-suspender-ou-desligar).

<details>
<summary><strong>Falhas encontradas na 0.8.0 e nos candidatos de teste</strong></summary>

Foram encontradas falhas de abertura com:

- arquivos adicionais no perfil
- permissões Windows após execução elevada
- marcador de execução corrompido
- banco ilegível
- destino desconectado

As correções preservam dados e distinguem a prontidão do motor da abertura da interface. O watchdog
passou a considerar alterações de arquivos e suspensão do sistema. O encerramento ativo passou a
registrar interrupção, em vez de cancelamento.

No Android, a falta de `PARTIAL_WAKE_LOCK` foi identificada em revisão, sem reprodução da falha. Os
contratos vigentes estão em [Arquitetura](arquitetura.md).

A ficha AppStream ausente na 0.8.1 foi corrigida na 0.8.2; veja o
[histórico de mudanças](../../CHANGELOG.md).

</details>

<details>
<summary><strong>Como reproduzir</strong></summary>

Os comandos das suítes ficam em [Desenvolvimento](desenvolvimento.md#testes-do-computador). Os limites
foram simulados assim:

| Situação | Comando |
| --- | --- |
| Memória e processador no Linux | `systemd-run --user --scope -p MemoryMax=512M -p CPUQuota=25%` |
| Doze no emulador | `dumpsys deviceidle force-idle` |
| Limite de 6 horas | `device_config put activity_manager data_sync_fgs_timeout_duration 60000` |

A preparação dos testes Android está em [Desenvolvimento](desenvolvimento.md#testes-do-android).

</details>

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## O que não foi testado

- Outros aparelhos Android físicos e a economia de bateria de cada fabricante.
- Consumo de bateria e aquecimento.
- Windows em ARM e máquinas Windows físicas.
- Placas e processadores antigos reais e discos rígidos lentos.
- Suspensão real do computador durante um download (só nas suítes).
- TV com Android, Chromebook e Android Go.
- Música em segundo plano por horas e durante a economia de energia.

Testou num desses? [Conte como foi](https://github.com/Jczarf/MediaFlow/issues/new/choose).

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

**Veja também**

[![Desenvolvimento: desktop com Python e FastAPI](../assets/marca/cartoes/desenvolvimento.svg)](../engenharia/desenvolvimento.md)
[![Preparar uma versão: compilar, homologar e publicar](../assets/marca/cartoes/distribuicao.svg)](../engenharia/distribuicao.md)
[![Compatibilidade: requisitos e ambientes testados](../assets/marca/cartoes/compatibilidade.svg)](../usuario/compatibilidade.md)
