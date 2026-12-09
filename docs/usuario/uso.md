<sub>[Documentação](../README.md) › Utilização</sub>

# Guia de uso

Da primeira consulta à biblioteca: formatos, trechos, playlists, reprodução e armazenamento.

<sub>As capturas usam mídias de exemplo e podem diferir em detalhes da sua versão.</sub>

## Primeira abertura

O MediaFlow mostra os **termos de uso e privacidade** e, depois, o **Sobre**.
Leia, marque a declaração e escolha **Aceitar e continuar**; no Sobre, escolha
**Continuar**. O aceite dos termos é local e não exige conexão. Consultas e downloads precisam de internet.

<img src="../assets/capturas/desktop/termos.webp" width="720" alt="Computador: termos com o documento e a caixa de aceite desmarcada">

<sub>Os termos na primeira abertura, no computador.</sub>

<details>
<summary><strong>Se eu não aceitar, ou quiser rever depois</strong></summary>

Ao escolher **Não aceitar**, as consultas e os downloads ficam bloqueados; no
Android, o app fecha. A fila continua guardada, e **Recuperar arquivos existentes**
deixa copiar o que já estava na biblioteca. Uma mudança nos termos pede novo aceite.

<img src="../assets/capturas/desktop/sobre.webp" width="560" alt="Computador: Sobre com versão, termos, licenças e apoio voluntário">

<sub>A apresentação Sobre o MediaFlow.</sub>

Se marcar **Não mostrar novamente**, o Sobre deixa de abrir sozinho. Reveja em
**Ajuda → Sobre o MediaFlow** no computador ou em **Configurações → Sobre o
MediaFlow** no Android.

</details>

<details>
<summary><strong>As permissões que o Android pergunta</strong></summary>

<img src="../assets/capturas/android/permissao-notificacoes.webp" width="260" alt="Android: janela do sistema perguntando se o MediaFlow pode enviar notificações">

<sub>O pedido de notificações do Android 13 ou mais recente.</sub>

Depois dos termos e do Sobre, a versão do Android determina se o sistema mostra uma permissão:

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
abertura). Se o Android deixar de exibir a solicitação, os avisos do app oferecem
**Abrir configurações**.

No Android 8 e 9 sem a permissão de armazenamento, **Adicionar à fila**
mostra de novo a janela do Android, sem perder a consulta, o formato ou a
seleção da playlist. Permitindo, o download começa uma única vez.
Recusando, aparece "Não foi possível iniciar o download. Permita o acesso
ao armazenamento para continuar." e nenhuma tarefa é criada. A mesma
regra vale para playlists, **Tentar novamente** e a repetição dos itens de uma playlist.

</details>

## Primeiro download

<img src="../assets/ilustracoes/como-usar.svg" width="860" alt="Cole o link, escolha o formato, adicione à fila e encontre o arquivo na biblioteca">

1. **Cole o link** de YouTube, Instagram, TikTok, Facebook ou X. No
   computador, também dá para apertar <kbd>Ctrl</kbd>+<kbd>V</kbd> ou arrastar o
   link para a janela.
2. **Consulte.** A origem é identificada automaticamente no computador
   e no Android.
3. **Confira** o título, o autor, a duração e a miniatura.
4. **Escolha** vídeo (MP4) ou áudio (MP3) e a qualidade.
5. **Adicione à fila.** Quando terminar, o arquivo aparece na Biblioteca.

<img src="../assets/capturas/desktop/resultado.webp" width="720" alt="Computador: vídeo consultado, com as qualidades e o botão Adicionar à fila">

<sub>Resultado da consulta, com qualidades e o botão Adicionar à fila.</sub>

> [!TIP]
> Não sabe qual qualidade escolher? Deixe a sugerida. **1080p** fica ótimo na TV,
> **720p** economiza espaço no celular e **MP3** serve para música e podcast.

Um link do YouTube com vídeo e playlist pergunta qual dos dois você quer.

**Só no Android:** links HTTPS diretos para arquivos de mídia (MP4, MP3,
M4A, WebM, OGG, WAV). O Android também resolve links de compartilhamento
oficiais do Facebook e Instagram quando há destino público, e aceita
`tiktok.com/t/…`.

O botão **×** no campo de link limpa o endereço. **Cancelar consulta** interrompe a espera
e, no computador, mantém o link no campo para você corrigir ou tentar de novo.

## Downloads e fila

No computador, após adicionar uma mídia ou playlist com sucesso, o campo
de endereço e a consulta são limpos. A fila mostra os novos itens; para
baixar outro formato, consulte o endereço novamente. Em caso de falha,
a consulta permanece disponível para tentar de novo. Uma playlist sem
itens novos permanece na consulta. No Android, ao adicionar uma playlist,
a tela Downloads abre; volte a Consultar para recuperar a seleção.

Uma playlist encerrada com itens cancelados ou com falha oferece
**Retirar da fila**. Os arquivos concluídos permanecem na biblioteca.

O MediaFlow oferece MP4 com vídeo H.264 e, quando presente, áudio AAC.
A reprodução depende do suporte do aparelho e do player. Se não houver vídeo H.264 compatível, pode restar apenas a opção MP3.
O MediaFlow não recodifica vídeo. No Android, a qualidade máxima é 1080p; no computador, a maior em
H.264 que a origem oferecer.

A fila executa uma transferência por vez, na ordem de chegada, com
progresso, cancelamento e **Tentar novamente**. Um download interrompido
(computador desligado, app encerrado pelo Android) aparece como
"Interrompido" e recomeça do início ao tentar de novo. O que acontece ao
fechar, apagar a tela ou reiniciar está em [Segundo plano](segundo-plano.md).

**No computador**, a fila fica ao lado da biblioteca, em seções: **Em
andamento**, **Na fila**, **Playlists** e **Com problema**.

- Um download concluído fica 5 segundos em verde e sai da fila; ele já está na
  biblioteca. Com o MediaFlow em outra aba ou minimizado, um aviso do sistema
  diz que terminou, se você permitir no convite que aparece na fila. O ícone da
  aba mostra quantos downloads faltam.
- Falhas, cancelados e interrompidos ficam em **Com problema** até você tentar
  de novo ou usar **Remover da fila**, no menu do item. **Tentar todos** repete
  o que falhou ou foi interrompido (não o que você cancelou), e **Limpar** tira
  todos; os dois têm **Desfazer**. **Mostrar mais** traz o restante de uma seção.
- Quando o mesmo link falha pela segunda vez em 24 horas, a fila pergunta se
  quer removê-lo; na terceira, ele sai sozinho. Falhas de internet, de limite
  temporário da origem, de disco ou do próprio programa não contam.
- As mensagens de erro aparecem em cartões no canto da janela, com o motivo e o
  próximo passo. Os avisos temporários duram 12 segundos, com pausa durante a interação;
  as falhas continuam no sino e em **Com problema**.

**No Android**, a fila fica na aba **Downloads**, e a notificação mostra o
progresso em segundo plano, quando as notificações estão autorizadas.

## Baixar só um trecho

<img src="../assets/capturas/desktop/trecho.webp" width="720" alt="Computador: Opções de download com Trecho escolhido, início 2:30, fim 9:00 e o resumo do trecho">

<sub>Opções de download com um trecho de 2:30 a 9:00.</sub>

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

Quando a origem não informa a duração, o recorte fica indisponível.
Transmissões ao vivo não são suportadas. Playlists e links diretos do Android são sempre
baixados inteiros.

O MediaFlow baixa a mídia inteira, confere o arquivo, recorta o trecho no
próprio aparelho ou computador, confere o recorte (formato e duração) e só
então o coloca na pasta de downloads. O arquivo inteiro é apagado em
seguida, após a validação do recorte. O nome do arquivo leva o trecho,
como "Aula (2m30s–9m00s).mp3", e a fila e a biblioteca mostram "trecho
2:30–9:00".

- **Áudio (MP3):** o recorte busca os tempos escolhidos, com tolerância de duração.
- **Vídeo (MP4):** o vídeo não é recodificado (a qualidade fica a mesma),
  então pode começar no quadro-chave anterior ao início. A diferença depende
  da mídia; o MediaFlow confere a duração obtida, não cada quadro do trecho.

<details>
<summary><strong>Se algo der errado no recorte</strong></summary>

| Situação | O que acontece |
| --- | --- |
| A mídia baixada é mais curta do que a origem informou e não tem o trecho | A tarefa falha com o motivo (no Android, com as durações); o arquivo inteiro é apagado. Consulte de novo e escolha um trecho dentro da duração. |
| O recorte não sai ou não passa na conferência | A tarefa falha e o arquivo inteiro é apagado. **Tentar novamente** baixa de novo. |
| Falta de espaço para o recorte | No Android, o arquivo inteiro fica guardado e **Tentar novamente** recorta sem baixar de novo (tirar a tarefa do histórico apaga o arquivo). No computador, a tarefa falha por espaço, sem deixar arquivos. |
| Android: app fechado, encerrado pelo sistema ou celular desligado durante o recorte | Ao reabrir, o recorte pode ser retomado sem nova transferência se o arquivo intermediário estiver íntegro. |
| Computador desligado ou MediaFlow encerrado durante o recorte | A pasta temporária é apagada na próxima abertura e a tarefa aparece como "Interrompido"; **Tentar novamente** baixa de novo. |

</details>

## Playlists do YouTube

<img src="../assets/capturas/desktop/playlist.webp" width="720" alt="Computador: confirmação da playlist com a quantidade de vídeos, os indisponíveis e o formato">

<sub>Confirmação de uma playlist antes de adicionar à fila.</sub>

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
   No computador, só arquivos inteiros disponíveis contam
   como já baixados; no computador, uma falha de verificação é informada
   e a seleção é conferida novamente ao adicionar.

Na fila, a playlist aparece recolhida em **Playlists**, com a contagem de concluídos, em
andamento, com falha e aguardando. **Cancelar restantes** cancela o item
em andamento e os pendentes dessa playlist, sem tocar nos concluídos nem
em outras tarefas. **Repetir itens** (antes, **Repetir falhas**) tenta de
novo só os itens que falharam, foram cancelados ou interrompidos.
No computador, a barra do grupo representa itens concluídos,
não os bytes transferidos. Se a fila do computador perder a conexão com o
programa, os últimos itens ficam visíveis, identificados como desatualizados,
e as ações de alteração ficam bloqueadas até a reconexão.

## Biblioteca

### Organização em agrupamentos

No computador e no Android, cada arquivo pertence a no máximo um agrupamento
visual. As playlists de download formam grupos automaticamente; arquivos
individuais permanecem avulsos. Selecione arquivos e use **Adicionar à coleção**
para criar uma coleção ou mover os selecionados para um grupo existente.

Abra o agrupamento para reproduzir seus áudios, selecionar arquivos, adicionar
mídias ou acessar as ações de renomear e desagrupar. Retirar um arquivo ou
desagrupar preserva os arquivos físicos; excluir arquivos é uma ação separada,
com confirmação e possibilidade de desfazer. A procedência original do download
permanece registrada. Agrupamentos vazios deixam de aparecer.

**Reproduzir todos os áudios** na biblioteca desktop toca os áudios
acessíveis, inclusive os avulsos, sem duplicar arquivos nem incluir vídeos.
Dentro de um agrupamento, a ação toca somente seus áudios; grupos mistos
pedem confirmação. Grupos exclusivamente de vídeo não oferecem reprodução
contínua: abra um vídeo individualmente. A seleção tem reprodução
própria. Os filtros não limitam a reprodução global.

A biblioteca reúne os downloads concluídos, com busca, filtros de tipo e
origem e ordenação por data, nome ou tamanho. O trecho buscado é realçado.

### No computador

<img src="../assets/capturas/desktop/principal-claro.webp" width="720" alt="Computador: fila em seções e biblioteca com mídias de exemplo">

<sub>Biblioteca em grade, ao lado da fila de downloads.</sub>

A biblioteca fica na coluna principal, abaixo da consulta, em lista ou
grade (botões ao lado de **Abrir pasta**); a escolha, o tipo e a ordem
ficam guardados. Os filtros ficam presos ao topo ao rolar, e mais itens
carregam sozinhos ao chegar no fim.

Cada item mostra quando terminou ("há 3 minutos") e pode ser reproduzido no
player embutido, que permanece disponível durante outras consultas; as teclas
de mídia do teclado funcionam com o player aberto.
**Minimizar** recolhe os controles nativos sem encerrar a mídia; **Expandir**
os traz de volta. **Encerrar reprodução** libera o arquivo. Uma falha
oferece **Tentar novamente**. Em telas estreitas, os comandos usam ícones
com nomes acessíveis, e o título recolhido ocupa uma única linha. Excluir
uma mídia em reprodução nesta aba
pede confirmação e encerra a sessão quando a exclusão for efetivada.

- **Selecionar vários:** o círculo no canto da miniatura, Ctrl+clique
  (⌘ no Mac) ou Shift+clique para uma faixa; **Ctrl+A** marca tudo o que
  está carregado e **Esc** desmarca. No computador,
  **Selecionar exibidos** marca apenas os itens apresentados; mudar a
  busca, o filtro ou a ordem encerra a seleção anterior.
- **Excluir:** pelo menu **⋮** do item, pela barra de seleção ou com a tecla **Delete**.
  No computador, confirme as exclusões coletivas, com até 100 arquivos por operação. Os
  itens somem e o aviso **Desfazer** (ou **Ctrl+Z**) fica alguns segundos; sem desfazer, o
  arquivo é apagado da pasta de downloads. No computador, ações sucessivas não encerram o
  prazo anterior, e fechar a página preserva exclusões ainda pendentes.
- **Exclusão que não apaga o arquivo:** um arquivo alterado ou trocado fora do MediaFlow só
  sai da biblioteca, com um aviso. Se o programa for interrompido durante a exclusão, o
  arquivo pode continuar no disco; use **Abrir pasta** para localizá-lo e removê-lo, se
  quiser. O MediaFlow não tenta apagá-lo sozinho ao reiniciar.
- **Arquivo indisponível:** no computador, a biblioteca
  revalida os arquivos enquanto a página está ativa. Se um arquivo não
  estiver disponível, a linha informa isso e desabilita a reprodução.
  Se a consulta falhar, as ações sobre a lista anterior ficam bloqueadas
  até a atualização dos resultados.
- **Vídeos e Áudios:** em **Todos**, a biblioteca mostra os primeiros de
  cada tipo e **Ver todos**; com busca ou filtro, a lista é única.

### No Android

<img src="../assets/capturas/android/biblioteca.webp" width="260" alt="Android: biblioteca de áudio com uma faixa sintética">

<sub>Biblioteca de áudio com uma faixa de demonstração.</sub>

Vídeos e áudios se distinguem pela imagem: o vídeo mostra a miniatura
(ou um quadro do próprio arquivo) e o áudio, a capa com a nota musical.
Os dois têm o botão de reproduzir, e tocar na linha faz o mesmo.

- **Vídeo:** abre no player de vídeo que você usa no Android (ou o
  Android pergunta qual usar). O outro app recebe só a leitura daquele
  arquivo, temporariamente. Se nenhum app abrir o formato, use
  **Compartilhar** ou **Exportar para pasta…**.
- **Áudio:** toca no próprio MediaFlow. **Reproduzir tudo** toca os
  áudios acessíveis de toda a biblioteca, independentemente da busca e dos
  filtros. Tocando a biblioteca inteira, os áudios que
  terminarem de baixar entram no fim da fila sozinhos. Com música
  tocando, o menu **⋮** tem **Tocar a seguir** e **Adicionar à fila de
  reprodução**.
- **Selecionar vários:** segure um item (ou **Selecionar** no **⋮**) e
  toque nos outros, ou segure e arraste para marcar vários de uma vez. A
  barra de seleção compartilha, exclui e toca os áudios marcados. A seleção
  fica restrita aos itens apresentados; mudar a busca, a origem, o tipo ou a
  ordem desmarca os itens.
- **Excluir:** um item sai na hora, com **Desfazer** por alguns segundos;
  vários pedem confirmação antes. Cada ação recebe seu prazo de recuperação
  sem ser dispensada por outro aviso; o cancelamento da tela antes do prazo
  preserva os arquivos. A exclusão de
  uma faixa da fila musical também pede confirmação; se efetivada, pode
  mudar ou encerrar a reprodução.
- **Listas longas:** em **Todos**, cada seção mostra os primeiros itens e
  **Ver todos**; os filtros e a seção atual ficam presos ao topo; na
  ordem por nome, um índice de letras à direita leva direto à letra.
- **Novidades:** os downloads concluídos desde a última visita têm um
  ponto na capa, e a aba Biblioteca mostra quantos são. Em segundo plano, quando autorizada,
  a notificação de conclusão tem **Tocar** ou **Reproduzir**.
- **Onde estão os arquivos:** **Abrir pasta**, ao lado da quantidade de
  itens, abre a pasta de downloads no gerenciador de arquivos do aparelho
  (se houver mais de um, o Android pergunta qual usar). No menu **⋮** de
  cada item, **Abrir local do arquivo** abre a pasta daquele arquivo. No
  Android 8 e 9, o app Arquivos do sistema só abre o armazenamento
  inteiro: o MediaFlow abre ali e mostra o caminho a seguir (por exemplo,
  Download › MediaFlow).

<img src="../assets/capturas/android/player.webp" width="260" alt="Android: player expandido com a faixa atual, posição, anterior, pausar, próxima, aleatório e repetição">

<sub>Player expandido no Android.</sub>

A música em reprodução aparece num miniplayer acima da navegação; tocar nele abre o
player, com posição, anterior e próxima, aleatório e repetição (todas ou só a faixa).
**Fila de reprodução** mostra as faixas: tocar numa vai para ela, arrastar pela alça (≡)
muda a ordem e o **×** a tira da fila (o arquivo não é apagado). No Android 14 ou mais
recente, o gesto de voltar encolhe o player enquanto você arrasta.

A música continua com a tela desligada ou em outro app, com controles na notificação, na
tela de bloqueio e em fones Bluetooth; desconectar os fones pausa.

Para parar de vez, toque no **×** do miniplayer, em **Encerrar reprodução** no menu do
player ou no **×** dos controles de mídia da notificação (no Android 13 ou mais recente,
o próprio Android desenha esses controles e mostra o **×** ao lado dos outros botões): a
música para, a fila de música esvazia e o miniplayer e a notificação somem. Nenhum
arquivo é apagado, e a fila de música é separada da fila de downloads. O player usa só o
título e a origem que a mídia já tem: não busca capas nem artistas na internet.

| Ação | Computador | Android |
| --- | --- | --- |
| Abrir a pasta ou o arquivo | **Abrir pasta** | **Abrir pasta** e **Abrir local do arquivo**; vídeo: **Abrir em outro app**; áudio: **Tocar** |
| Copiar para outra pasta | O arquivo já está na pasta de downloads | **Exportar para pasta…** (não substitui arquivos existentes) |
| Compartilhar | — | **Compartilhar** |
| Apagar o arquivo | **Excluir**, na biblioteca | **Excluir** |

## Configurações

<img src="../assets/capturas/desktop/configuracoes.webp" width="720" alt="Computador: painel de Configurações com pasta, aparência, formato preferido e atualizações">

<sub>Painel de Configurações no computador.</sub>

| Opção | Computador | Android |
| --- | --- | --- |
| Pasta de downloads | Sim, com a fila parada; os arquivos antigos ficam onde estavam | Sim, pelo seletor do Android |
| Tema claro, escuro ou do sistema | Sim | Sim |
| Formato preferido | Marque **Salvar como padrão** ao escolher a qualidade | Idem |
| Aviso de versão nova | Sim | Sim |
| Permissões e acessos | — | Estado de cada uma, com atalho |
| Encerrar o MediaFlow | Sim; com um download em andamento, pede confirmação | Cancele as tarefas pendentes e ativas e encerre a reprodução antes de fechar |
| Detalhes técnicos | Em **Detalhes técnicos** | Em **Diagnóstico** |

### Atalhos do computador

| Tecla | Ação |
| --- | --- |
| <kbd>Ctrl</kbd>+<kbd>V</kbd> | Cola um link e consulta |
| <kbd>/</kbd> ou <kbd>Ctrl</kbd>+<kbd>K</kbd> | Vai para o campo do link |
| <kbd>?</kbd> | Abre a Ajuda |
| <kbd>Esc</kbd> | Fecha menus e painéis, ou desmarca |
| <kbd>Ctrl</kbd>+<kbd>A</kbd> | Marca os arquivos carregados na Biblioteca |
| <kbd>Delete</kbd> | Exclui os marcados |
| <kbd>Ctrl</kbd>+<kbd>Z</kbd> | Desfaz a exclusão |

## Armazenamento

| Sistema | Histórico e configurações | Downloads |
| --- | --- | --- |
| Windows | `%LOCALAPPDATA%\MediaFlow` | `%LOCALAPPDATA%\MediaFlow\downloads`, ou a pasta escolhida em Configurações |
| Linux | `~/.local/share/mediaflow` | `~/.local/share/mediaflow/downloads`, ou a pasta escolhida em Configurações |
| Android | Área privada do app | Download › MediaFlow, ou a pasta escolhida em Configurações |

No computador, cada download fica numa subpasta própria dentro da pasta
de downloads, e a remoção do programa não apaga nada disso.

### Pasta de downloads no Android

<details>
<summary><strong>Escolher, trocar e recuperar a pasta</strong></summary>

<img src="../assets/capturas/android/armazenamento.webp" width="260" alt="Android: Configurações com a pasta de downloads, o espaço disponível e a seção Permissões e acessos">

<sub>Pasta de downloads e espaço disponível no Android.</sub>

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
  biblioteca em outra pasta e as transfere
  para a pasta atual.

A pasta de downloads só muda quando você escolhe. A área interna guarda registros e arquivos intermediários; não substitui
a pasta de publicação escolhida.

> [!WARNING]
> Desinstalar o app apaga os registros locais da biblioteca, mas os arquivos
> da pasta de downloads permanecem no armazenamento compartilhado. Uma nova
> instalação pode precisar de autorização explícita para ler os arquivos anteriores.
>
> Em **Configurações → Biblioteca → Backup e recuperação**, salve ou abra um
> manifesto dos registros, ou procure mídias sem backup nas pastas autorizadas.
> Os vínculos são recuperados sem mover ou apagar os arquivos. Sem manifesto,
> títulos são inferidos dos nomes dos arquivos; links e agrupamentos perdidos
> não são reconstruídos.
>
> No Android 10 ou superior, **Salvar cópia em Backups** grava um novo manifesto
> em Download › MediaFlow › Backups. O backup automático é opcional e desativado
> inicialmente: verifica alterações ao ativar ou abrir o app, com intervalo
> mínimo de 24 horas entre cópias automáticas. As cópias anteriores não são
> apagadas. O manifesto contém metadados, não os arquivos de mídia.

<img src="../assets/capturas/android/pasta.webp" width="260" alt="Android: confirmação da troca de pasta com a pasta atual, a nova, a quantidade e o tamanho dos arquivos">

<sub>Confirmação da troca de pasta.</sub>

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

<img src="../assets/capturas/android/permissoes.webp" width="260" alt="Android: seção Permissões e acessos com acesso ao armazenamento não necessário, disponibilidade da pasta e notificações autorizadas">

<sub>Estado das permissões e acessos.</sub>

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

Se o MediaFlow perder o acesso à pasta escolhida (pasta renomeada, apagada ou movida,
cartão removido, acesso revogado), ele avisa: "O MediaFlow não possui mais acesso à
pasta de downloads selecionada. Restabeleça o acesso ou escolha outro diretório para
continuar." Os downloads esperam e os arquivos daquela pasta aparecem como
**Indisponível**; nada é gravado na área interna do app no lugar dela.

Um download que já tinha terminado quando o acesso caiu fica guardado e aparece como
"Baixado; aguardando a pasta de downloads": quando a pasta voltar, ele é gravado lá sem
ser baixado de novo. Para resolver, toque em **Resolver** (abre Configurações) e devolva
a pasta ao lugar, escolha-a de novo, escolha outra ou volte para a pasta do MediaFlow.

</details>

## Atualização e desinstalação

Com a verificação habilitada, o MediaFlow avisa quando há versão nova.
**Baixar atualização** abre o arquivo da release no navegador; o aplicativo não
instala nada sozinho. Encerre o MediaFlow no computador e instale a versão nova
sobre a anterior. No Android, instale por cima: a assinatura é a mesma.

- **Agora não** lembra de novo em 7 dias; **Ignorar esta versão** só avisa da próxima.
- No computador, abrir o download não conta como atualização feita: se a versão
  antiga continuar em uso, o lembrete volta no dia seguinte.
- Uma falha na verificação não bloqueia o uso. Se um download de mídia falhar
  porque a versão ficou antiga, a mensagem oferece a atualização.
- Em **Configurações → Atualizações**, verifique na hora ou desative o aviso.

Como atualizar e desinstalar em cada sistema, e o que fica guardado:
[Windows](instalar-windows.md#atualizar-e-desinstalar),
[Android](instalar-android.md#atualizar-e-desinstalar) e
[Linux](instalar-linux.md#atualizar-e-desinstalar).

## Diferenças entre computador e Android

As versões de computador e Android não têm exatamente os mesmos recursos:

| Recurso | Computador | Android |
| --- | --- | --- |
| Cinco origens, Shorts e playlists do YouTube | Sim | Sim |
| Qualidade máxima do MP4 | A maior em H.264 que a origem oferecer | 1080p |
| Download por link HTTPS direto (MP4, MP3, M4A, WebM, OGG, WAV) | Não | Sim |
| Exportar cópias para outra pasta | Não | Sim |
| Escolher a pasta de downloads | Sim | Sim (pelo seletor de pastas do Android) |
| Reprodução contínua de áudio | Sim | Sim |
| Controles de música do sistema | Teclas de mídia com player aberto | Sim |
| Reprodução de vídeo | Player embutido | No player de vídeo do aparelho |
| Baixar só um trecho | Sim | Sim |
| Recorte interrompido recomeça sem baixar de novo | Não (a tarefa fica interrompida) | Sim |
| Abrir a pasta de downloads no gerenciador de arquivos | Sim (**Abrir pasta**) | Sim (**Abrir pasta** e **Abrir local do arquivo**) |
