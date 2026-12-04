<div align="center">

# Como usar o MediaFlow

Do primeiro link à sua biblioteca.

<img src="ilustracoes/como-usar.svg" width="860" alt="Cole o link, escolha o formato, adicione à fila e aproveite na Biblioteca">

</div>

| Quero… | Vá para |
| --- | --- |
| Instalar | [Guia de instalação](instalacao.md), com passo a passo por aparelho |
| Baixar meu primeiro vídeo | [Primeiro download](#primeiro-download) |
| Baixar só uma parte | [Baixar só um trecho](#baixar-só-um-trecho) |
| Baixar uma playlist inteira | [Playlists do YouTube](#playlists-do-youtube) |
| Achar o que já baixei | [Biblioteca](#biblioteca) e [Armazenamento](#armazenamento) |
| Ouvir música no celular | [Biblioteca no Android](#biblioteca) |
| Saber se continua quando eu fecho | [Segundo plano](segundo-plano.md) |
| Mudar a pasta, o tema ou os avisos | [Configurações](#configurações) |
| Atualizar ou remover | [Atualização e desinstalação](#atualização-e-desinstalação) |
| Resolver um problema | [Solução de problemas](solucao-de-problemas.md) |

<sub>As capturas usam mídias de exemplo e podem diferir em detalhes da sua versão.</sub>

## Instalação

| Aparelho | Guia |
| --- | --- |
| Windows 10 e 11 | [Instalar no Windows](instalar-windows.md) |
| Celular ou tablet | [Instalar no Android](instalar-android.md), com guia por marca |
| Fedora, Ubuntu, Debian e outros | [Instalar no Linux](instalar-linux.md) |

## Primeiro download

<img src="capturas/desktop/inicio.webp" width="720" alt="Computador: tela inicial com o campo do link, as cinco plataformas e os três passos">

1. **Escolha a plataforma:** YouTube, Instagram, TikTok, Facebook ou X. O
   MediaFlow lembra a última.
2. **Cole o link** e toque em **Consultar**. No computador, também dá para apertar
   <kbd>Ctrl</kbd>+<kbd>V</kbd> ou arrastar o link para a janela.
3. **Confira** o título, o autor, a duração e a miniatura.
4. **Escolha** vídeo (MP4) ou áudio (MP3) e a qualidade.
5. **Adicione à fila.** Quando terminar, o arquivo aparece na Biblioteca.

<img src="capturas/desktop/resultado.webp" width="720" alt="Computador: vídeo consultado, com as qualidades e o botão Adicionar à fila">

> [!TIP]
> Não sabe qual qualidade escolher? Deixe a sugerida. **1080p** fica ótimo na TV,
> **720p** economiza espaço no celular e **MP3** serve para música e podcast.

Se o link for de outra plataforma, o MediaFlow avisa e oferece consultar nela. Um
link do YouTube com vídeo e playlist pergunta qual dos dois você quer.

### Na primeira abertura

O MediaFlow mostra os **termos de uso e privacidade** e, depois, o **Sobre**.
Leia, marque a declaração e escolha **Aceitar e continuar**; no Sobre, escolha
**Continuar**. Funciona sem internet, e o aceite fica só no seu aparelho.

<img src="capturas/desktop/termos.webp" width="720" alt="Computador: termos com o documento e a caixa de aceite desmarcada">

<details>
<summary><strong>Se eu não aceitar, ou quiser rever depois</strong></summary>

Ao escolher **Não aceitar**, as consultas e os downloads ficam bloqueados; no
Android, o app fecha. A fila continua guardada, e **Recuperar arquivos existentes**
deixa copiar o que já estava na biblioteca. Uma mudança nos termos pede novo aceite.

<img src="capturas/desktop/sobre.webp" width="560" alt="Computador: Sobre com versão, termos, licenças e apoio voluntário">

Se marcar **Não mostrar novamente**, o Sobre deixa de abrir sozinho. Reveja em
**Ajuda → Sobre o MediaFlow** no computador ou em **Configurações → Sobre o
MediaFlow** no Android.

</details>

<details>
<summary><strong>As permissões que o Android pergunta</strong></summary>

<img src="capturas/android/permissao-notificacoes.png" width="200" align="right" alt="Android: janela do sistema perguntando se o MediaFlow pode enviar notificações">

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
abertura). Depois de duas recusas, o Android para de mostrar a janela;
aí os avisos do app oferecem **Abrir configurações**.

No Android 8 e 9 sem a permissão de armazenamento, **Adicionar à fila**
mostra de novo a janela do Android, sem perder a consulta, o formato ou a
seleção da playlist. Permitindo, o download começa uma única vez.
Recusando, aparece "Não foi possível iniciar o download. Permita o acesso
ao armazenamento para continuar." e nenhuma tarefa é criada. A mesma
regra vale para playlists, **Tentar novamente** e **Repetir falhas**.

<br clear="right">

</details>

## Downloads e fila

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
"Interrompido" e recomeça do início ao tentar de novo. O que acontece ao
fechar, apagar a tela ou reiniciar está em [Segundo plano](segundo-plano.md).

**Só no Android:** links HTTPS diretos para arquivos de mídia (MP4, MP3,
M4A, WebM, OGG, WAV).

O botão **×** no campo de link limpa o endereço. Uma consulta que termina
depois de o link ter mudado é descartada.

## Baixar só um trecho

<img src="capturas/desktop/trecho.webp" width="720" alt="Computador: Opções de download com Trecho escolhido, início 2:30, fim 9:00 e o resumo do trecho">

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

<details>
<summary><strong>Se algo der errado no recorte</strong></summary>

| Situação | O que acontece |
| --- | --- |
| A mídia baixada é mais curta do que a origem informou e não tem o trecho | A tarefa falha com o motivo (no Android, com as durações); o arquivo inteiro é apagado. Consulte de novo e escolha um trecho dentro da duração. |
| O recorte não sai ou não passa na conferência | A tarefa falha e o arquivo inteiro é apagado. **Tentar novamente** baixa de novo. |
| Falta de espaço para o recorte | No Android, o arquivo inteiro fica guardado e **Tentar novamente** recorta sem baixar de novo (tirar a tarefa do histórico apaga o arquivo). No computador, a tarefa falha por espaço, sem deixar arquivos. |
| Android: app fechado, encerrado pelo sistema ou celular desligado durante o recorte | Ao abrir de novo, o recorte recomeça sozinho, sem baixar de novo, e a tarefa termina. |
| Computador desligado ou MediaFlow encerrado durante o recorte | A pasta temporária é apagada na próxima abertura e a tarefa aparece como "Interrompido"; **Tentar novamente** baixa de novo. |

</details>

## Playlists do YouTube

<img src="capturas/desktop/playlist.webp" width="720" alt="Computador: confirmação da playlist com a quantidade de vídeos, os indisponíveis e o formato">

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

<details open>
<summary><h3>No computador</h3></summary>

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

</details>

<details>
<summary><h3>No Android</h3></summary>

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

</details>

| Ação | Computador | Android |
| --- | --- | --- |
| Abrir a pasta ou o arquivo | **Abrir pasta** | **Abrir pasta** e **Abrir local do arquivo**; vídeo: **Abrir em outro app**; áudio: **Tocar** |
| Copiar para outra pasta | O arquivo já está na pasta de downloads | **Exportar para pasta…** (não substitui arquivos existentes) |
| Compartilhar | — | **Compartilhar** |
| Apagar o arquivo | **Excluir**, na biblioteca | **Excluir** |

## Configurações

<img src="capturas/desktop/configuracoes.webp" width="720" alt="Computador: painel de Configurações com pasta, aparência, formato preferido e atualizações">

| Opção | Computador | Android |
| --- | --- | --- |
| Pasta de downloads | Sim, com a fila parada; os arquivos antigos ficam onde estavam | Sim, pelo seletor do Android |
| Tema claro, escuro ou do sistema | Sim | Sim |
| Formato preferido | Marque **Salvar como padrão** ao escolher a qualidade | Idem |
| Aviso de versão nova | Sim | Sim |
| Permissões e acessos | — | Estado de cada uma, com atalho |
| Encerrar o MediaFlow | Sim; com um download em andamento, pede confirmação | Feche o app |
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

| Plataforma | Histórico e configurações | Downloads |
| --- | --- | --- |
| Windows | `%LOCALAPPDATA%\MediaFlow` | `%LOCALAPPDATA%\MediaFlow\downloads`, ou a pasta escolhida em Configurações |
| Linux | `~/.local/share/mediaflow` | `~/.local/share/mediaflow/downloads`, ou a pasta escolhida em Configurações |
| Android | Área privada do app | Download › MediaFlow, ou a pasta escolhida em Configurações; arquivos de versões até a 0.5.2 podem continuar na área interna do app (`files/midia`) |

No computador, cada download fica numa subpasta própria dentro da pasta
de downloads, e a remoção do programa não apaga nada disso.

### Pasta de downloads no Android

<details>
<summary><strong>Escolher, trocar e recuperar a pasta</strong></summary>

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
Tarefas interrompidas ficam marcadas e podem ser tentadas de novo. Veja
[Segundo plano](segundo-plano.md#no-android).

</details>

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
> anterior à primeira versão pública, não é atualizado pela versão publicada: exporte as mídias,
> desinstale e instale a versão nova.

O banco de dados é migrado automaticamente para a versão nova. Uma versão
antiga não abre um banco de versão mais nova.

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

## Solução de problemas

As mensagens mais comuns, por assunto, estão em
[Solução de problemas](solucao-de-problemas.md).
