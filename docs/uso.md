# Uso do MediaFlow

[Diferenças entre as plataformas](#diferenças-entre-as-plataformas) ·
[Instalação](#instalação) ·
[Primeira utilização](#primeira-utilização) ·
[Downloads individuais](#downloads-individuais) ·
[Baixar só um trecho](#baixar-só-um-trecho) ·
[Playlists do YouTube](#playlists-do-youtube) ·
[Biblioteca](#biblioteca) ·
[Configurações](#configurações) ·
[Armazenamento](#armazenamento) ·
[Atualização e desinstalação](#atualização-e-desinstalação) ·
[Solução de problemas](#solução-de-problemas)

As capturas usam mídias de teste e podem diferir em detalhes da versão
atual. As versões e os requisitos estão em [Distribuição](distribuicao.md).

## Diferenças entre as plataformas

As versões de computador e Android não têm exatamente os mesmos recursos:

| Recurso | Computador | Android |
| --- | --- | --- |
| Cinco origens, Shorts e playlists do YouTube | Sim | Sim |
| Qualidade máxima do MP4 | A maior em H.264 que a origem oferecer | 1080p |
| Download por link HTTPS direto (MP4, MP3, M4A, WebM, OGG, WAV) | Não | Sim |
| Exportar cópias para outra pasta | Não | Sim |
| Escolher a pasta de downloads | Sim | Sim (pelo seletor de pastas do Android) |
| Player de música com fila e controles do sistema | Não | Sim |
| Reprodução de vídeo | Player embutido | No player de vídeo do aparelho |
| Baixar só um trecho | Sim | Sim |
| Recorte interrompido recomeça sem baixar de novo | Não (a tarefa fica interrompida) | Sim |
| Abrir a pasta de downloads no gerenciador de arquivos | Sim (**Abrir pasta**) | Sim (**Abrir pasta** e **Abrir local do arquivo**) |

## Instalação

Os instaladores incluem Python, FFmpeg e os demais componentes de
execução. Baixe os pacotes em [Releases](https://github.com/Jczarf/MediaFlow/releases)
ou [compile pelo código](compilacao.md).

### Windows

1. Baixe o instalador e o `.sha256` correspondente.
2. Opcional, mas recomendado: confira a integridade no PowerShell, na
   pasta do download, e compare com o conteúdo do `.sha256`:
   ```powershell
   Get-FileHash .\MediaFlow-0.8.0-windows-x86_64-Setup.exe -Algorithm SHA256
   ```
3. Abra o instalador e siga o assistente. A instalação é só para a sua
   conta e não pede senha de administrador.
   Requisito: Windows 10 versão 1809 ou mais recente, ou Windows 11, de 64
   bits. Em computadores ARM, só o Windows 11. Nos demais casos, o
   instalador explica o motivo e para.
4. Abra **MediaFlow** pelo menu Iniciar. A interface abre no navegador
   padrão; o ícone na bandeja tem a opção **Encerrar MediaFlow**.

> [!NOTE]
> O instalador **não tem assinatura digital** (Authenticode), e o SmartScreen
> pode mostrar "O Windows protegeu o computador". O aviso indica que o Windows
> não conhece o editor, não que um vírus foi encontrado. Só prossiga (**Mais
> informações → Executar assim mesmo**) se o arquivo veio da página oficial e o
> SHA-256 conferiu. Não desative o SmartScreen nem o antivírus.

Se o MediaFlow não abrir, a mensagem mostra a causa, e o registro fica em
`%LOCALAPPDATA%\MediaFlow\logs\abertura.log`.

Pelo PowerShell, a instalação silenciosa e o comando do aplicativo:

```powershell
Start-Process .\MediaFlow-0.8.0-windows-x86_64-Setup.exe -ArgumentList '/S' -Wait
$mediaflow = Join-Path $env:LOCALAPPDATA 'Programs\MediaFlow\mediaflow.cmd'
& $mediaflow --diagnostico
& $mediaflow --sem-navegador
```

O último comando mostra o endereço autorizado no terminal, em vez de
abrir o navegador; Ctrl+C encerra o servidor.

### Linux

Escolha um dos três formatos. Todos são para x86_64 e incluem o motor
completo.

| Formato | Quando usar |
| --- | --- |
| AppImage | Qualquer distribuição compatível, sem instalar nada no sistema |
| RPM | Fedora e derivados: entra no menu de aplicativos e cria o comando `mediaflow` |
| DEB | Ubuntu, Debian e derivados: idem |

**AppImage.** No gerenciador de arquivos, abra as propriedades do arquivo,
marque **Permitir executar como programa** e abra com dois cliques. Pelo
terminal, na pasta do download:

```bash
sha256sum -c MediaFlow-0.8.0-linux-x86_64.AppImage.sha256
chmod +x MediaFlow-0.8.0-linux-x86_64.AppImage
./MediaFlow-0.8.0-linux-x86_64.AppImage
```

Se aparecer um erro sobre FUSE, use
`./MediaFlow-0.8.0-linux-x86_64.AppImage --appimage-extract-and-run`.

**RPM ou DEB.** Abra o pacote com o instalador de programas da
distribuição ou use o terminal:

```bash
sha256sum -c mediaflow-0.8.0-1.x86_64.rpm.sha256 && sudo dnf install ./mediaflow-0.8.0-1.x86_64.rpm
sha256sum -c mediaflow_0.8.0-1_amd64.deb.sha256 && sudo apt install ./mediaflow_0.8.0-1_amd64.deb
```

Depois, abra **MediaFlow** no menu de aplicativos ou rode `mediaflow`
como usuário comum.

Requisito: Linux x86_64 com glibc 2.35 ou mais recente (Ubuntu 22.04,
Debian 12, Fedora 36 ou posteriores). ARM64 e distribuições com musl não
são suportados.

### Android

1. Baixe o APK no próprio celular.
2. Abra o arquivo. Na primeira vez, o Android pede para autorizar o app
   usado para abrir o APK (navegador ou gerenciador de arquivos) a
   instalar aplicativos. Autorize só esse app e só se o APK veio da
   página oficial do projeto. Não desative o Play Protect; se ele exibir
   um aviso, leia com atenção antes de continuar. O app não vem de uma
   loja nem tem desenvolvedor verificado, então o Android pode mostrar
   avisos adicionais ou exigir o fluxo avançado de instalação. Confira a
   [assinatura](distribuicao.md#integridade-e-assinatura).
3. Abra o MediaFlow e siga a sequência de [primeira utilização](#primeira-utilização).

**Requisitos:** Android 8.0 (API 26) ou mais recente. O APK contém código
nativo para `arm64-v8a` e `x86_64`; aparelhos ARM de 32 bits não são
compatíveis.

**Permissões:**

| Permissão | Para quê |
| --- | --- |
| Internet | Consultar e baixar mídias |
| Serviço em primeiro plano (sincronização de dados) | Manter a fila rodando com o app em segundo plano |
| Serviço em primeiro plano (reprodução de mídia) | Continuar tocando música com a tela desligada ou em outro app |
| Manter o aparelho ativo | Não interromper a música com a tela desligada |
| Notificações (Android 13 ou mais recente) | Mostrar o progresso dos downloads (opcional) |
| Armazenamento (só Android 8 e 9) | Gravar os downloads em Download › MediaFlow. No Android 10 ou mais recente, o próprio Android dispensa essa permissão |
| Acesso a uma pasta escolhida por você (opcional) | Gravar os downloads em outra pasta, se você trocar em Configurações (concedido no seletor de pastas do Android, só para aquela pasta) |

O app não pede acesso a todos os seus arquivos, às suas fotos, músicas ou
vídeos, nem localização, contatos, câmera, microfone ou exceção de
bateria. Uma pasta escolhida por você e a exportação usam o seletor do
próprio Android, que dá acesso só à pasta ou ao arquivo escolhido. Em **Configurações → Permissões e
acessos** aparecem os estados reais e um atalho para as configurações do
app no Android.

## Primeira utilização

Na primeira abertura, **Termos de uso e privacidade** apresenta o documento
integral com rolagem e funciona sem acesso à internet. Para continuar, leia
as condições, marque a declaração e escolha **Aceitar e continuar**. O
MediaFlow grava localmente qual documento foi aceito. Uma mudança nos
termos exige novo aceite.

Se escolher **Não aceitar**, feche a aba do MediaFlow no computador ou
reveja os termos na tela bloqueada. No Android, a atividade é encerrada.
Nos dois casos, a fila continua guardada. **Recuperar arquivos existentes**
permite obter uma cópia de mídias disponíveis da biblioteca sem consultar
ou baixar novos conteúdos.

Depois do aceite, **Sobre o MediaFlow** apresenta a versão, as licenças,
o acesso aos termos e as informações sobre apoio voluntário. Se marcar
**Não mostrar novamente** e confirmar com **Continuar**, o aplicativo
guarda a preferência. Você pode rever a tela em **Ajuda → Sobre o MediaFlow**
no computador ou **Configurações → Sobre o MediaFlow** no Android, e
reativar a apresentação automática pelo próprio diálogo.

No Android, as janelas de permissão aparecem depois da animação de
abertura e das telas iniciais do MediaFlow.

<img src="capturas/desktop/termos.png" width="480" alt="Desktop: termos com área de leitura e caixa de aceite desmarcada">
<img src="capturas/desktop/sobre.png" width="480" alt="Desktop: Sobre com versão, licenças, termos e apoio voluntário">

<img src="capturas/android/termos.png" width="240" alt="Android: termos na primeira abertura, com aceite desativado e opção para recuperar arquivos">
<img src="capturas/android/sobre.png" width="240" alt="Android: Sobre com versão, licenças e preferência de exibição">

<img src="capturas/android/permissao-notificacoes.png" width="200" align="right" alt="Android: janela do sistema perguntando se o MediaFlow pode enviar notificações">

<img src="capturas/android/abertura.png" width="200" align="right" alt="Android: tela de abertura com a marca do MediaFlow num círculo granada sobre o fundo claro">

**No Android**, o app abre com a marca do MediaFlow se desenhando
(Android 12 ou mais recente; no 8 a 11, a marca parada)
enquanto os dados locais são carregados. Depois dos diálogos do MediaFlow,
a versão do Android determina se o sistema mostra uma permissão:

- **Android 13 ou mais recente:** só a janela de **notificações**
  (opcional). Elas servem para acompanhar o progresso enquanto você usa
  outros apps; sem elas, os downloads continuam e o progresso fica na tela
  Downloads.
- **Android 10 a 12:** nenhuma janela. Não há pergunta de notificações e
  o Android não exige permissão para o app gravar na pasta dele.
- **Android 8 e 9:** a janela de **armazenamento** do Android ("Permitir
  que o MediaFlow acesse fotos, mídia e arquivos?"). Nessas versões ela é
  a única forma de gravar em Download › MediaFlow; o MediaFlow só cria e
  usa a própria pasta.

Os downloads vão sozinhos para **Download › MediaFlow**, sem seletor e
sem pergunta. A pasta é criada no primeiro download e fica depois de
desinstalar o app. Para usar outra pasta, troque em **Configurações**
(veja [Pasta de downloads no Android](#pasta-de-downloads-no-android)).

Recusar não trava o app: consultar links, ver formatos e escolher itens
de playlists continuam funcionando. Enquanto faltar uma permissão, a
janela volta em cada nova abertura (girar a tela não conta como nova
abertura). Depois de duas recusas, o Android para de mostrar a janela;
aí os avisos do app oferecem **Abrir configurações**.

<br clear="right">

1. Escolha a origem no seletor (YouTube, Instagram, TikTok, Facebook ou
   X). O MediaFlow lembra a última escolha.
2. Cole o link e toque em **Consultar**. Se o link for de outra origem,
   o MediaFlow avisa ("Este link pertence ao …") e oferece consultar
   nela. Um link do YouTube com vídeo e playlist pergunta qual dos dois
   consultar.
3. A consulta mostra título, autor, duração e miniatura. Vídeos verticais
   (Shorts, Reels, TikTok) aparecem na proporção original.

No computador, a interface abre no navegador padrão, servida pelo próprio
computador. Atalhos: `/` ou `Ctrl+K` focam o campo de endereço, `?` abre
a ajuda e `Esc` fecha menus e painéis.

No Android 8 e 9 sem a permissão de armazenamento, **Adicionar à fila**
mostra de novo a janela do Android, sem perder a consulta, o formato ou a
seleção da playlist. Permitindo, o download começa uma única vez.
Recusando, aparece "Não foi possível iniciar o download. Permita o acesso
ao armazenamento para continuar." e nenhuma tarefa é criada. A mesma
regra vale para playlists, **Tentar novamente** e **Repetir falhas**.

## Downloads individuais

1. Escolha **Vídeo (MP4)** ou **Áudio (MP3)** e a qualidade. O tamanho
   com "≈" é uma estimativa da origem.
2. Toque em **Adicionar à fila**.

Adicionada a mídia (ou a playlist), a consulta volta ao começo: o link,
o resultado e o trecho saem da tela, prontos para o próximo. No Android,
o app vai para Downloads; no computador, a confirmação aparece abaixo do
campo de link e a fila, ao lado. Para baixar o mesmo vídeo em outro
formato, cole o link de novo.

O MP4 é sempre H.264 com AAC, o formato que os players abrem sem
depender do aparelho. Quando a origem só publica o vídeo em outro codec
(VP9, por exemplo), o MediaFlow oferece apenas o MP3; ele não converte
vídeo. No Android, a qualidade máxima é 1080p; no computador, a maior em
H.264 que a origem oferecer.

A fila executa uma transferência por vez, na ordem de chegada, com
progresso, cancelamento e **Tentar novamente**. Um download interrompido
(computador desligado, app encerrado pelo Android) aparece como
"Interrompido" e recomeça do início ao tentar de novo.

**Só no Android:** links HTTPS diretos para arquivos de mídia (MP4, MP3,
M4A, WebM, OGG, WAV). A importação de arquivos do aparelho saiu na 0.5.0;
o que foi importado antes continua na biblioteca.

O botão **×** no campo de link limpa o endereço. Uma consulta que termina
depois de o link ter mudado é descartada.

## Baixar só um trecho

Em vez da mídia inteira, você pode baixar só uma parte, em vídeo (MP4) ou
em áudio (MP3), das cinco origens. Depois de escolher o formato e a
qualidade, em **O que baixar** escolha **Trecho** e informe o início e o
fim:

- Digite só os números: `230` vira **2:30**, `13000` vira **1:30:00**.
  Apagar volta a **0:00**. Os segundos e os minutos vão de 00 a 59.
- **Do início** e **Até o fim (duração)** preenchem os campos; no Android,
  a barra também ajusta os dois pontos.
- Cada campo diz o que está errado enquanto você digita: "Os segundos vão
  de 00 a 59.", "Passa da duração da mídia (1:04).", "O fim precisa ser
  depois do início.". Com o trecho errado, nada vai para a fila e o motivo
  aparece ao tocar em **Adicionar à fila**.
- O resumo mostra a duração do trecho e o tamanho estimado. Do início ao
  fim é a mídia inteira, baixada sem recorte.

Quando a origem não informa a duração (transmissões, alguns links), o
trecho fica indisponível. Playlists e links diretos do Android são sempre
baixados inteiros.

O MediaFlow baixa a mídia inteira, confere o arquivo, recorta o trecho no
próprio aparelho ou computador, confere o recorte (formato e duração) e só
então o coloca na pasta de downloads. O arquivo inteiro é apagado em
seguida: não sobra nada para você limpar. O nome do arquivo leva o trecho,
como "Aula (2m30s–9m00s).mp3", e a fila e a biblioteca mostram "trecho
2:30–9:00".

- **Áudio (MP3):** o recorte é exato, no segundo escolhido.
- **Vídeo (MP4):** o vídeo não é recodificado (a qualidade fica a mesma),
  então ele começa no quadro-chave anterior ao início, em geral de 0 a 2
  segundos antes. Nada do trecho pedido fica de fora.

Se algo der errado:

| Situação | O que acontece |
| --- | --- |
| A mídia baixada é mais curta do que a origem informou e não tem o trecho | A tarefa falha com o motivo (no Android, com as durações); o arquivo inteiro é apagado. Consulte de novo e escolha um trecho dentro da duração. |
| O recorte não sai ou não passa na conferência | A tarefa falha e o arquivo inteiro é apagado. **Tentar novamente** baixa de novo. |
| Falta de espaço para o recorte | No Android, o arquivo inteiro fica guardado e **Tentar novamente** recorta sem baixar de novo (tirar a tarefa do histórico apaga o arquivo). No computador, a tarefa falha por espaço, sem deixar arquivos. |
| Android: app fechado, encerrado pelo sistema ou celular desligado durante o recorte | Ao abrir de novo, o recorte recomeça sozinho, sem baixar de novo, e a tarefa termina. |
| Computador desligado ou MediaFlow encerrado durante o recorte | A pasta temporária é apagada na próxima abertura e a tarefa aparece como "Interrompido"; **Tentar novamente** baixa de novo. |

<br clear="right">

![Computador: Opções de download com Trecho escolhido, início 0:10, fim 0:30 e o resumo do trecho](capturas/desktop/trecho.png)

## Playlists do YouTube

1. Cole o link da playlist e consulte. A consulta lista até 1.000 vídeos;
   se a playlist tiver mais, a lista sai marcada como parcial.
2. Desmarque o que não quiser. Por padrão, todos os vídeos disponíveis
   vêm marcados, uma vez cada; repetidos e indisponíveis (privados,
   removidos) ficam desmarcados.
3. Escolha MP4 com uma qualidade máxima ("melhor até 720p", por
   exemplo) ou MP3. Cada vídeo sai na maior qualidade compatível até o
   limite; um vídeo sem essa qualidade não é ampliado.
4. Confirme. A confirmação mostra quantos vídeos foram escolhidos,
   quantos estão indisponíveis e quantos já estão na biblioteca no mesmo
   formato, que são pulados, a menos que você marque **Baixar de novo**.

Na fila, a playlist aparece recolhida em **Playlists**, com a contagem de concluídos, em
andamento, com falha e aguardando. **Cancelar restantes** cancela o item
em andamento e os pendentes dessa playlist, sem tocar nos concluídos nem
em outras tarefas. **Repetir falhas** tenta de novo só os itens que
falharam, foram cancelados ou interrompidos.

## Biblioteca

<img src="capturas/desktop/principal-claro.webp" width="720" alt="Computador: fila em seções e biblioteca com mídias de exemplo">
<img src="capturas/android/biblioteca-sintetica.png" width="240" alt="Android: biblioteca de áudio com uma faixa sintética">

A biblioteca reúne os downloads concluídos de todas as origens, com
busca, filtro por tipo (vídeos ou áudios) e por origem, e ordem (mais
recentes, nome ou maior tamanho). O trecho buscado aparece realçado.

### No computador

A biblioteca fica na coluna principal, abaixo da consulta, em lista ou
grade (botões ao lado de **Abrir pasta**); a escolha, o tipo e a ordem
ficam guardados. Os filtros ficam presos ao topo ao rolar, e mais itens
carregam sozinhos ao chegar no fim. Cada item mostra quando terminou
("há 3 minutos") e pode ser reproduzido no player embutido; as teclas de
mídia do teclado funcionam com o player aberto.

- **Selecionar vários:** o círculo no canto da miniatura, Ctrl+clique
  (⌘ no Mac) ou Shift+clique para uma faixa; **Ctrl+A** marca tudo o que
  está carregado e **Esc** desmarca.
- **Excluir:** pelo menu **⋮** do item, pela barra de seleção ou com a
  tecla **Delete**. Os itens somem e o aviso **Desfazer** (ou **Ctrl+Z**)
  fica alguns segundos; sem desfazer, o arquivo é apagado da pasta de
  downloads. Um arquivo alterado ou trocado fora do MediaFlow não é
  apagado: ele só sai da biblioteca, e um aviso diz isso.
- **Mensagens de erro:** aparecem em cartões no canto da janela, com o motivo
  e o próximo passo, como **Tentar novamente**. Somem sozinhas em 12
  segundos; as falhas continuam no sino e em **Com problema**.
- **Seções da fila:** **Em andamento**, **Na fila**, **Playlists** e **Com
  problema**. Em **Com problema**, **Tentar todos** repete o que falhou ou
  foi interrompido (não o que você cancelou) e **Limpar** tira todos da
  fila, com **Desfazer**. **Mostrar mais** traz o restante de uma seção.
- **Vídeos e Áudios:** em **Todos**, a biblioteca mostra os primeiros de
  cada tipo e **Ver todos**; com busca ou filtro, a lista é única.
- **Fila:** um download concluído fica 5 segundos em verde e sai sozinho;
  ele já está na biblioteca. Falhas, cancelados e interrompidos permanecem
  até você tentar de novo ou usar **Remover da fila**, no menu do item
  (com **Desfazer**). Quando o mesmo link falha pela segunda vez em 24
  horas, a fila pergunta se quer removê-lo; na terceira, ele sai sozinho.
  Falhas de internet, de limite temporário da origem, de disco ou do próprio
  programa não contam.
- **Colar ou arrastar um link:** Ctrl+V fora de um campo, ou soltar um
  link na janela, preenche a consulta e consulta na hora.
- **Fim do download:** a linha da fila fica verde por alguns segundos.
  Com o MediaFlow em outra aba ou minimizado, um aviso do sistema avisa
  que terminou, se você permitir no convite que aparece na fila (dá para
  dispensar). O ícone da aba mostra quantos downloads faltam.

### No Android

Vídeos e áudios se distinguem pela imagem: o vídeo mostra a miniatura
(ou um quadro do próprio arquivo) e o áudio, a capa com a nota musical.
Os dois têm o botão de reproduzir, e tocar na linha faz o mesmo.

- **Vídeo:** abre no player de vídeo que você usa no Android (ou o
  Android pergunta qual usar). O outro app recebe só a leitura daquele
  arquivo, temporariamente. Se nenhum app abrir o formato, use
  **Compartilhar** ou **Exportar para pasta…**.
- **Áudio:** toca no próprio MediaFlow. **Reproduzir tudo** toca os
  áudios mostrados, na ordem e com a busca e os filtros atuais. Tocando a
  biblioteca inteira (sem busca nem filtro de origem), os áudios que
  terminarem de baixar entram no fim da fila sozinhos. Com música
  tocando, o menu **⋮** tem **Tocar a seguir** e **Adicionar à fila de
  reprodução**.
- **Selecionar vários:** segure um item (ou **Selecionar** no **⋮**) e
  toque nos outros, ou segure e arraste para marcar vários de uma vez. A
  barra de seleção compartilha, exclui e toca os áudios marcados.
- **Excluir:** um item sai na hora, com **Desfazer** por alguns segundos;
  vários pedem confirmação antes. O arquivo só é apagado quando o aviso
  some.
- **Listas longas:** em **Todos**, cada seção mostra os primeiros itens e
  **Ver todos**; os filtros e a seção atual ficam presos ao topo; na
  ordem por nome, um índice de letras à direita leva direto à letra.
- **Novidades:** os downloads concluídos desde a última visita têm um
  ponto na capa, e a aba Biblioteca mostra quantos são. Com o app fora de
  cena, a notificação de concluído tem **Tocar** ou **Reproduzir**.
- **Onde estão os arquivos:** **Abrir pasta**, ao lado da quantidade de
  itens, abre a pasta de downloads no gerenciador de arquivos do aparelho
  (se houver mais de um, o Android pergunta qual usar). No menu **⋮** de
  cada item, **Abrir local do arquivo** abre a pasta daquele arquivo. No
  Android 8 e 9, o app Arquivos do sistema só abre o armazenamento
  inteiro: o MediaFlow abre ali e mostra o caminho a seguir (por exemplo,
  Download › MediaFlow). Arquivos de versões antigas que ainda estejam na
  área interna do app não abrem em gerenciadores; o app explica como
  trazê-los para a pasta.

<br clear="right">

<img src="capturas/android/player.png" width="260" align="right" alt="Android: player expandido com a faixa atual, posição, anterior, pausar, próxima, aleatório e repetição">

A música em reprodução aparece num miniplayer acima da navegação; tocar
nele abre o player, com posição, anterior e próxima, aleatório e
repetição (todas ou só a faixa). **Fila de reprodução** mostra as faixas:
tocar numa vai para ela, arrastar pela alça (≡) muda a ordem e o **×** a
tira da fila (o arquivo não é apagado). No Android 14 ou mais recente, o
gesto de voltar encolhe o player enquanto você arrasta.
A música continua com a tela desligada ou em outro app, com controles na
notificação, na tela de bloqueio e em fones Bluetooth; desconectar os
fones pausa. Para parar de vez, toque no **×** do miniplayer, em
**Encerrar reprodução** no menu do player ou no **×** dos controles de
mídia da notificação (no Android 13 ou mais recente, o próprio Android
desenha esses controles e mostra o **×** ao lado dos outros botões):
a música para, a fila de música esvazia e o miniplayer e a notificação
somem. Nenhum arquivo é apagado, e a fila de música é separada da fila de
downloads. O player usa só o título e a origem que a
mídia já tem: não busca capas nem artistas na internet.

<br clear="right">

| Ação | Computador | Android |
| --- | --- | --- |
| Abrir a pasta ou o arquivo | **Abrir pasta** | **Abrir pasta** e **Abrir local do arquivo**; vídeo: **Abrir em outro app**; áudio: **Tocar** |
| Copiar para outra pasta | O arquivo já está na pasta de downloads | **Exportar para pasta…** (não substitui arquivos existentes) |
| Compartilhar | — | **Compartilhar** |
| Apagar o arquivo | **Excluir**, na biblioteca | **Excluir** |

## Configurações

- **Computador:** pasta de downloads (só com a fila parada; os arquivos
  antigos ficam onde estavam), tema claro, escuro ou do sistema, estado do
  motor e caminho do registro de diagnóstico.
- **Android:** pasta de downloads (veja abaixo), **Permissões e
  acessos**, tema, licenças de componentes e **Diagnóstico** (estado do
  motor e registro de falhas, que pode ser compartilhado).

## Armazenamento

| Plataforma | Histórico e configurações | Downloads |
| --- | --- | --- |
| Windows | `%LOCALAPPDATA%\MediaFlow` | `%LOCALAPPDATA%\MediaFlow\downloads`, ou a pasta escolhida em Configurações |
| Linux | `~/.local/share/mediaflow` | `~/.local/share/mediaflow/downloads`, ou a pasta escolhida em Configurações |
| Android | Área privada do app | Download › MediaFlow, ou a pasta escolhida em Configurações; arquivos de versões até a 0.5.2 podem continuar na área interna do app (`files/midia`) |

No computador, cada download fica numa subpasta própria dentro da pasta
de downloads, e a remoção do programa não apaga nada disso.

### Pasta de downloads no Android

<img src="capturas/android/armazenamento.png" width="260" align="right" alt="Android: Configurações com a pasta de downloads, o espaço disponível e a seção Permissões e acessos">

Em **Configurações → Armazenamento** aparecem a pasta de downloads (de
início, **Pasta do MediaFlow**, em Download › MediaFlow), a localização
informada pelo Android e o espaço disponível (quando o sistema o
informa). Ali mesmo:

- **Escolher outra pasta** (ou **Trocar de pasta**) abre o seletor de
  pastas do Android: escolha ou crie uma pasta, toque em **Usar esta
  pasta** e confirme em **Permitir**. O Android não deixa escolher a raiz
  do armazenamento nem a pasta Download inteira. Cancelar o seletor não
  muda nada.
- **Voltar para a pasta do MediaFlow** volta para Download › MediaFlow.
- **Trazer N arquivos para esta pasta** aparece quando há mídias da
  biblioteca em outra pasta (ou na área interna do app) e as transfere
  para a pasta atual.

A pasta de downloads só muda quando você escolhe. A área interna do app
guarda apenas temporários, registros e os arquivos de versões anteriores;
ela nunca recebe downloads.

> **Atenção:** arquivos que ainda estejam na área interna do app (de
> versões até a 0.5.2) são apagados se o MediaFlow for desinstalado ou se
> os dados dele forem limpos. Para guardá-los, use **Trazer N arquivos
> para esta pasta** ou **Exportar para pasta…**. Na pasta de downloads, os
> arquivos ficam depois de desinstalar o app (mas a biblioteca do
> MediaFlow, não). Instalado de novo, o app não reconhece os arquivos que
> a instalação anterior gravou em Download › MediaFlow (o Android trata
> como de outro app); eles continuam lá, no gerenciador de arquivos.

<br clear="right">

<img src="capturas/android/pasta.png" width="260" align="right" alt="Android: confirmação da troca de pasta com a pasta atual, a nova, a quantidade e o tamanho dos arquivos">

Se já há mídias na biblioteca, a confirmação mostra a pasta atual, a
nova, quantos arquivos e quanto espaço (ao trazer arquivos para a pasta
atual, só a pasta e os arquivos):

- **Transferir arquivos** copia um por vez. Cada cópia é relida e
  conferida (tamanho e SHA-256) antes de a biblioteca passar a usá-la.
  Um arquivo com o mesmo nome na pasta nova nunca é substituído: a cópia
  recebe outro nome, como "nome (1).mp3".
- Os originais só são apagados se você marcar **Apagar cada original
  depois que a cópia for conferida**; sem marcar, ficam onde estão.
- **Usar só para novos downloads** troca a pasta sem mover nada.
- Durante a transferência, os downloads esperam e a música é encerrada.
  Se a transferência parar (falta de espaço, app encerrado), o que já foi
  conferido vale na pasta nova, o restante continua na anterior, e
  Configurações oferece **Retomar**.

Um download só aparece na biblioteca depois que o arquivo foi gravado na
pasta e conferido.

<br clear="right">

<img src="capturas/android/permissoes.png" width="260" align="right" alt="Android: seção Permissões e acessos com acesso ao armazenamento não necessário, disponibilidade da pasta e notificações autorizadas">

Em **Configurações → Permissões e acessos**, cada item mostra o estado
real, lido de novo ao voltar das configurações do Android:

| Item | O que significa |
| --- | --- |
| Acesso ao armazenamento | Na pasta do MediaFlow: **Não necessário** (Android 10 ou mais recente) ou o estado da permissão do Android 8 e 9, com o botão que a pede. Numa pasta escolhida por você: Autorizado (pelo seletor, só para aquela pasta), Não autorizado (acesso revogado) ou Indisponível. **Retirar autorização** devolve o acesso à pasta escolhida ao Android: novos downloads ficam bloqueados até você escolher uma pasta ou voltar para a pasta do MediaFlow (o app não volta sozinho), e os arquivos daquela pasta deixam de abrir no app, sem ser apagados; registros e fila ficam. |
| Disponibilidade da pasta | Se a pasta existe e aceita gravação agora. |
| Notificações de downloads | Autorizado, Não autorizado ou Desativado nas configurações do Android, com o botão que resolve (a janela do Android enquanto ela puder aparecer; depois, as configurações). |

Os controles de música aparecem na notificação e na tela de bloqueio
mesmo com as notificações recusadas: no Android 13 ou mais recente, as
sessões de mídia têm uma exceção própria do sistema. Com a permissão
recusada, o MediaFlow não publica notificações de downloads.

Se o MediaFlow perder o acesso à pasta escolhida (pasta renomeada,
apagada ou movida, cartão removido, acesso revogado), ele avisa: "O
MediaFlow não possui mais acesso à pasta de downloads selecionada.
Restabeleça o acesso ou escolha outro diretório para continuar." Os
downloads esperam e os arquivos daquela pasta aparecem como
**Indisponível**; nada é gravado na área interna do app no lugar dela. Um
download que já tinha terminado quando o acesso caiu fica guardado e
aparece como "Baixado; aguardando a pasta de downloads": quando a pasta
voltar, ele é gravado lá sem ser baixado de novo. Para resolver, toque em
**Resolver** (abre Configurações) e devolva a pasta ao lugar, escolha-a
de novo, escolha outra ou volte para a pasta do MediaFlow.

<br clear="right">

No Android, a transferência em segundo plano tem limites do sistema: o
Android 15 encerra serviços desse tipo após cerca de 6 horas somadas em
24 horas, e alguns fabricantes encerram apps em segundo plano mais cedo.
Tarefas interrompidas ficam marcadas e podem ser tentadas de novo.

## Atualização e desinstalação

| Plataforma | Atualizar | Desinstalar |
| --- | --- | --- |
| Windows | Feche pelo ícone da bandeja e execute o instalador novo | Configurações → Aplicativos → MediaFlow → Desinstalar; histórico e downloads ficam |
| AppImage | Substitua o arquivo; os dados ficam fora dele | Apague o arquivo; os dados ficam em `~/.local/share/mediaflow` |
| RPM / DEB | Instale o pacote novo do mesmo jeito; ao abrir, a versão nova encerra a antiga que tenha ficado aberta | `sudo dnf remove mediaflow` ou `sudo apt remove mediaflow`; os dados ficam |
| Android | Instale o APK novo por cima (exige a mesma assinatura) | Desinstalar **apaga a biblioteca**: exporte antes |

O MediaFlow avisa quando há uma versão nova e mostra o que mudou. **Baixar
atualização** abre o arquivo no navegador e a tela explica como instalar:

- **Agora não** lembra de novo em 7 dias; **Ignorar esta versão** só avisa da
  próxima.
- Quem baixou e não instalou é lembrado no dia seguinte.
- Sem internet ou com o GitHub fora do ar, nada aparece, e o MediaFlow funciona
  normalmente.
- Se um download falhar porque a versão ficou antiga, a mensagem de erro oferece
  a atualização.
- Em **Configurações → Atualizações**, verifique na hora ou desative o aviso.

Ao atualizar, arquivos, registros, fila, preferências e a pasta escolhida
ficam.

> [!WARNING]
> O Android só aceita uma atualização com a mesma assinatura. Um APK de teste,
> anterior à 0.8.0, não é atualizado pela versão publicada: exporte as mídias,
> desinstale e instale a versão nova.

O banco de dados é migrado automaticamente para a versão nova. Uma versão
antiga não abre um banco de versão mais nova.

## Solução de problemas

| Situação | O que fazer |
| --- | --- |
| "Este link pertence ao …" | O link é de outra origem suportada. Use o botão "Consultar no …" ou troque a origem no seletor. |
| "Este link corresponde a um Mix automático do YouTube" | Mixes (listas `RD…` geradas pelo YouTube) ainda não são suportados. Use uma playlist convencional ou o link de um vídeo; um link de vídeo aberto dentro de um Mix baixa só esse vídeo. |
| "Este link corresponde a uma lista pessoal do YouTube" | "Gostei" e "Assistir mais tarde" só abrem com login, que o MediaFlow não usa. |
| "Este link corresponde a um canal…" ou "…a um perfil…" | Canais e perfis inteiros não são baixados. Use o link de um vídeo, Reel ou publicação, ou uma playlist convencional. |
| "Informe o link de…" | O endereço não foi reconhecido como vídeo, Reel, publicação ou playlist da origem (uma foto, uma página de busca, um link incompleto). Copie o link de um único conteúdo. |
| Links fb.watch ou t.co | Não são aceitos porque só um redirecionamento revelaria o destino. Abra o vídeo no navegador e copie o endereço completo. |
| "… só libera este conteúdo com login" | A origem exige uma conta para mostrar o vídeo. O MediaFlow não usa contas nem cookies. |
| "… bloqueou o acesso a partir da sua rede" | A origem recusou a sua rede (já visto no TikTok). Tente mais tarde ou em outra rede. |
| "O conteúdo está indisponível ou tem acesso restrito" | Privado, removido, restrito por idade, região ou exclusivo para membros. O MediaFlow não contorna essas restrições. |
| Só aparece a opção MP3 | A origem publica o vídeo só em VP9 ou outro codec que não é H.264. O MediaFlow não converte vídeo; o áudio pode ser baixado. |
| "Esta publicação tem vários itens" | Carrosséis com várias fotos ou vídeos não são suportados. |
| "…codec incompatível com o MP4 do MediaFlow" | A origem não informava o codec e entregou outro. Tente outra qualidade ou o MP3. |
| "Nenhuma qualidade compatível até …p" | Na playlist, o vídeo não tem nenhuma versão em H.264 até o limite escolhido. Escolha um limite maior. |
| "Não foi possível conectar…" | Confira a internet. Se outros sites abrem, a origem pode estar fora do ar. |
| "…o extrator pode estar desatualizado" | A plataforma mudou e o yt-dlp incluído precisa de atualização. Instale a versão mais recente do MediaFlow; na instalação por Python, atualize o yt-dlp. |
| "Endereços da rede local não são aceitos" | O link (ou o endereço para onde ele leva) aponta para a sua rede local ou para o próprio computador. O MediaFlow só baixa da internet pública. |
| "O endereço não disponibilizou o arquivo" | No Android, o link direto retornou erro (por exemplo, 404) ou exige login. |
| "Espaço insuficiente" | Libere espaço e use **Tentar novamente**. No computador, também é possível trocar a pasta de downloads. |
| Download interrompido | Aparece como "Interrompido" no histórico. Use **Tentar novamente**; a transferência recomeça do início. |
| "O arquivo recebido não é uma mídia compatível" | O servidor entregou outra coisa (uma página, por exemplo) ou um arquivo corrompido. Nada é adicionado à biblioteca. |
| O computador não abre a interface | Feche e abra de novo pelo menu: uma versão antiga que tenha ficado aberta é encerrada e a instalada assume (um download em andamento nela não é interrompido; o aviso diz para reabrir depois). Se a porta 8000 estiver com outro programa, o MediaFlow usa uma das seguintes. Persistindo, rode `mediaflow --diagnostico` (ou o AppImage com `--diagnostico`). Com `--sem-navegador`, o endereço autorizado aparece no terminal. |
| "Algo deu errado no MediaFlow" no navegador | A página diz o que fazer: feche e abra o MediaFlow de novo; se continuar, gere o relatório de problema. |
| A aba mostra o ícone antigo depois de atualizar | Recarregue a página com **Ctrl+Shift+R**. |
| "Sessão não autorizada" no navegador | Abra o MediaFlow pelo atalho ou pelo comando `mediaflow`, que já abre a sessão autorizada. |
| Android 8 e 9: "Não foi possível iniciar o download. Permita o acesso ao armazenamento para continuar." | Toque de novo em **Adicionar à fila** (ou em **Permitir**) e permita na janela do Android. A consulta e a seleção continuam na tela. |
| Android: a janela de notificações ou de armazenamento não aparece mais | Depois de duas recusas, o Android não mostra mais a janela. Use **Abrir configurações** e ative a permissão do MediaFlow. |
| Android: "A pasta MediaFlow ainda não existe" | Ela é criada em Download no primeiro download. |
| Android: "Nenhum app instalado abre este tipo de arquivo" | O aparelho não tem player de vídeo para o formato. Instale um player ou use **Compartilhar** ou **Exportar para pasta…**. |
| Android: "O MediaFlow não possui mais acesso à pasta de downloads selecionada…" | Veja [Pasta de downloads no Android](#pasta-de-downloads-no-android). |
| Android: item "Indisponível" na biblioteca | O arquivo foi apagado, renomeado ou movido fora do MediaFlow, ou a pasta ficou inacessível. **Informações do arquivo** mostra o motivo. |
| Android: a música para ao desconectar os fones | É o comportamento esperado; toque em reproduzir para continuar no alto-falante. |

Para relatar um problema no Android, use **Configurações → Diagnóstico →
Compartilhar registro de falhas**. No computador, use **Ajuda → Gerar
relatório de problema**, que baixa um arquivo de texto com a versão, o
sistema, as dependências do motor e o fim do registro, sem dados pessoais
(a pasta pessoal vira `~`, e o token de sessão e os endereços consultados
são omitidos). Se a interface não abrir, o mesmo relatório sai no
terminal com `mediaflow --relatorio`. O registro completo fica em
`<pasta de dados>/logs/mediaflow.log`, e o caminho aparece em
Configurações. O MediaFlow não envia nada sozinho: o relatório só sai do
computador se você o enviar.
