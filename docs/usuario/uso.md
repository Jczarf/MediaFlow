<sub>[Documentação · Uso](../../README.md#uso)</sub>

# Guia de uso

[Primeiro download](#primeiro-download) ·
[Fila](#downloads-e-fila) ·
[Recortes](#baixar-só-um-trecho) ·
[Playlists](#playlists-do-youtube) ·
[Biblioteca](#biblioteca) ·
[Armazenamento](#armazenamento)

Ao terminar o primeiro download, abra a **Biblioteca** para reproduzir o
arquivo ou encontrar a pasta onde ele foi salvo.

<p align="center">
  <img src="../assets/ilustracoes/como-usar.svg" width="600" alt="Quatro etapas: consultar o link, escolher formato e qualidade, acompanhar a fila e abrir o arquivo quando disponível na Biblioteca">
</p>

<sub>As capturas do computador usam mídias de exemplo. As do Android usam filmes e
músicas de licença livre ([créditos](../transparencia/licencas.md#mídias-das-capturas)).</sub>

---

## Primeira abertura

Leia os termos, marque a caixa e selecione **Aceitar e continuar**.
Na tela **Sobre**, selecione **Continuar**. O aceite fica no dispositivo e pode
ser feito sem internet.

<img src="../assets/capturas/desktop/termos.webp" width="720" alt="Tela dos termos no computador com a caixa de aceite desmarcada">

<details>
<summary><strong>Recusar os termos ou rever a tela Sobre</strong></summary>

**Não aceitar** bloqueia consultas e downloads. No Android, o app fecha.
A fila fica guardada e **Exportar arquivos existentes** permite copiar
as mídias já na biblioteca. Uma mudança no documento pede novo aceite.

Com **Não mostrar novamente**, a tela Sobre deixa de abrir sozinha.
Reabra em **Ajuda → Sobre o MediaFlow** no computador ou em
**Configurações → Sobre o MediaFlow** no Android.

</details>

<details>
<summary><strong>Permissões no Android</strong></summary>

| Versão | O que o Android pode pedir |
| --- | --- |
| 13 ou mais recente | Notificações, opcionais. O pedido automático ocorre uma vez. Sem a permissão, acompanhe o progresso na aba **Baixar**. |
| 10 a 12 | Nenhum pedido na abertura. O app já pode gravar na própria pasta. |
| 8 e 9 | Acesso de gravação para a pasta **Download › MediaFlow**. |

Sem a permissão de armazenamento no Android 8 e 9, você ainda pode
consultar links e selecionar formatos ou itens de playlists. Ao usar
**Adicionar à fila** ou repetir uma tarefa, o Android pede a permissão
novamente. Se você permitir, a ação segue uma vez, com a seleção
preservada. Se recusar, nenhuma tarefa é criada. Quando o sistema parar
de mostrar a janela, use **Abrir configurações**.

A pasta padrão é criada no primeiro download. Veja as opções em
[Pasta de downloads no Android](#pasta-de-downloads-no-android). Os acessos
usados pelo app estão descritos na [política de privacidade](../transparencia/termos-e-privacidade.md#permissões-do-android).

</details>

---

## Primeiro download

1. **Cole o link** de YouTube, Instagram, TikTok, Facebook ou X. No
   computador, também dá para apertar <kbd>Ctrl</kbd>+<kbd>V</kbd> ou arrastar o
   link para a janela. No Android, toque em **Colar** ou use o
   **Compartilhar** do outro app.
2. **Consulte.** A origem é identificada automaticamente no computador
   e no Android.
3. **Confira** o título, o autor, a duração e a miniatura.
4. **Escolha** vídeo ou áudio e a qualidade.
5. **Adicione à fila.** Quando terminar, o arquivo aparece na Biblioteca.

<img src="../assets/capturas/desktop/resultado.webp" width="720" alt="Computador: vídeo consultado, com as qualidades e o botão Adicionar à fila">

<sub>Resultado da consulta no computador, com qualidades e o botão Adicionar à fila.</sub>

<img src="../assets/capturas/android/consulta.webp" width="260" alt="Android: vídeo encontrado, com a capa, o autor e o botão Baixar vídeo">
<img src="../assets/capturas/android/opcoes.webp" width="260" alt="Android: opções de formato, qualidade do vídeo e vídeo inteiro ou trecho">

<sub>Resultado da consulta no Android e as opções, logo abaixo.</sub>

> [!TIP]
> Comece pela qualidade sugerida. Escolha **720p** para economizar espaço
> ou **MP3** quando quiser apenas o áudio.

### Formatos e links

- **MP4.** O vídeo mantém a codificação da origem e pode chegar a 2160p
  (4K). No computador, as opções em VP9 ou AV1 aparecem identificadas, com
  um aviso antes de baixar: alguns aparelhos, TVs, players e editores não as
  abrem. No Android, abra **Qualidade do vídeo** para ver todas as
  resoluções, que também dependem do aparelho. Quando o formato escolhido é
  menos aceito, aparece o aviso **Pode não ser reproduzido em outros
  aplicativos**.
- **Sugestão de qualidade no computador.** Sem um padrão salvo, a sugestão
  é a melhor opção em H.264 até 1080p. Ao marcar **Salvar como padrão** numa
  opção em VP9 ou AV1, a sugestão passa a ser a maior qualidade. Um padrão
  salvo em versão anterior continua em H.264.
- **Sugestão de qualidade no Android.** Em **Configurações**, **Qualidade
  de vídeo** define a resolução sugerida nas próximas consultas. **Maior
  compatibilidade (padrão)** sugere a melhor opção em H.264 até 1080p; sem
  ela, sugere outra disponível. **Maior qualidade** sugere a maior resolução
  compatível com o aparelho, até 2160p. Nas playlists, a preferência define
  só o limite inicial: até 1080p ou até 2160p. Cada vídeo sai na maior
  qualidade até o limite, mesmo em formato menos aceito. A fila e as
  mídias já salvas não mudam.
- **Áudio.** O M4A guarda a faixa AAC da origem sem conversão. No Android,
  aparece quando a origem fornece essa faixa separada. No computador, ela
  também pode sair de um vídeo com áudio AAC. No TikTok, MP3 e M4A vêm do
  próprio vídeo, que é baixado inteiro antes. O MP3 continua disponível a
  320 kbps. A conversão não recupera detalhes perdidos na origem.
- **YouTube.** Um link com vídeo e playlist pergunta qual você quer
  consultar. Para selecionar vários vídeos, veja [Playlists do YouTube](#playlists-do-youtube).
- **Links de compartilhamento.** Os links oficiais do Facebook
  (`fb.watch/…` e `facebook.com/share/…`) e do Instagram
  (`instagram.com/share/…`) funcionam quando o destino é público, assim como
  `tiktok.com/t/…`.
- **Android.** Também aceita links HTTPS diretos para MP4, MP3, M4A,
  WebM, OGG e WAV.

Para corrigir o endereço, use **Cancelar consulta**. No computador, o
link continua no campo. **×** limpa o endereço.

---

## Downloads e fila

No computador, a fila baixa um item por vez e aparece ao lado da
Biblioteca. No Android, fica na aba **Baixar**, abaixo do campo do link, e
até três downloads andam juntos, no máximo dois da mesma plataforma.
Enquanto uma mídia termina de ser processada, a próxima já pode começar a
baixar.

<img src="../assets/capturas/android/fila.webp" width="260" alt="Android: dois downloads em andamento, com progresso, velocidade e tempo restante">

<sub>Dois downloads na aba Baixar do Android.</sub>

### Depois de adicionar à fila

- **Computador.** Quando uma tarefa entra, a interface limpa o
  campo e a consulta. Uma falha ou playlist sem itens novos mantém os dois.
  As seções **Em andamento**, **Na fila**, **Playlists** e **Com problema**
  têm **Mostrar mais** quando há outros itens.
- **Android.** O download aparece abaixo do campo, que fica livre para outro
  link. O progresso também aparece na notificação, se ela estiver autorizada.
  Se a internet cair ou a plataforma limitar os downloads, o app mostra
  quando vai tentar de novo.

### Conclusão e problemas no computador

- **Concluído.** Fica em verde por 5 s na fila e segue na Biblioteca.
  A aba mostra quantos downloads faltam. Com a janela minimizada ou em
  outra aba, o sistema avisa se você tiver permitido notificações.
- **Com problema.** O menu do item permite tentar de novo ou remover da
  fila. **Tentar todos** repete falhas e interrupções. **Limpar** tira
  os itens da seção. As duas ações oferecem **Desfazer**.
- **Falha repetida.** Na segunda falha do mesmo pedido em 24 h, o app
  oferece **Remover da fila**. Na terceira, arquiva o item. A contagem
  considera link, formato e trecho e zera após um sucesso. Falhas de
  rede, limite temporário, disco e motor ficam fora dela.
- **Aviso.** O cartão no canto da janela mostra o motivo e o próximo
  passo. Ele dura 12 s e pausa durante a interação. As falhas ficam
  acessíveis pelo sino e por **Com problema**.

### Se o download parar no meio

| Quando parou | Plataforma | O que acontece e o que fazer |
| --- | --- | --- |
| Durante a transferência | `Computador e Android` | Use **Tentar novamente**. O download começa do início. |
| Durante o recorte, com a mídia inteira guardada | `Android` | Reabra o app. A fila pode retomar o recorte com o arquivo já baixado. Se faltou espaço, libere espaço e use **Tentar novamente**. |
| Com a mídia pronta, após perder acesso à pasta | `Android` | [Restabeleça o acesso](#restabelecer-o-acesso) ou escolha outra pasta. O app pode publicar a mídia guardada sem baixar de novo. |
| Durante o recorte | `Computador` | A tarefa fica **Interrompida**. Use **Tentar novamente** para baixar e recortar de novo. |

### Fechar, suspender ou desligar

| O que você faz | Computador | Android |
| --- | --- | --- |
| Fecha a janela ou vai para outro app | A fila continua quando você fecha o navegador. | A fila pode continuar pelo serviço em primeiro plano. A música pode continuar mesmo se você tirar o app dos recentes. |
| Apaga a tela ou bloqueia | Continua enquanto o computador estiver acordado. Se ele suspender, a transferência pode retomar ou falhar ao acordar. | Depende das restrições de rede, bateria e tempo do sistema. [Veja o que fazer se parar](solucao-de-problemas.md#downloads-com-a-tela-apagada). |
| Encerra ou reinicia o aparelho | Download ativo fica **Interrompido**. | Download ativo, **Forçar parada** ou encerramento por falta de memória podem deixar o item **Interrompido**. O recorte pode retomar se a mídia inteira foi guardada. |

Nas duas plataformas, as mídias publicadas ficam na biblioteca enquanto
o armazenamento estiver acessível. O MediaFlow abre quando você o inicia.

<details>
<summary><strong>Encerrar o MediaFlow no computador</strong></summary>

Use **Configurações → Encerrar o MediaFlow** ou, no Windows, a opção do
ícone perto do relógio. Se um download estiver ativo, o app pede confirmação.
A interface tenta fechar sua própria aba. Se o navegador impedir, feche-a
com **Ctrl+W**. Ctrl+C, encerramento da sessão ou parada forçada também
interrompem a tarefa ativa.

<img src="../assets/capturas/windows/confirmacao.webp" width="380" alt="Windows: Não mantém o download e Sim encerra o programa e interrompe a tarefa">

Para abrir novamente, use o menu do sistema ou **Abrir no navegador** pelo
ícone do Windows. Se o app estiver ativo, ele reaproveita a instância.

</details>

No Android, para encerrar a atividade, cancele tarefas ativas e pendentes,
encerre a reprodução e feche o app. Uma música pausada é encerrada ao tirar
o app dos recentes. Se a fila parar com a tela apagada, consulte as
[orientações de bateria](solucao-de-problemas.md#downloads-com-a-tela-apagada).

---

## Baixar só um trecho

<img src="../assets/capturas/desktop/trecho.webp" width="720" alt="Computador: Opções de download com Trecho escolhido, início 2:30, fim 9:00 e o resumo do trecho">

<sub>Opções de download com um trecho de 2:30 a 9:00.</sub>

Em **O que baixar**, escolha **Trecho** e informe início e fim. Funciona
com MP4 e MP3 das cinco origens quando a duração é conhecida e, no
computador, também com M4A. Playlists e links HTTPS diretos são baixados
inteiros. No Android, o mesmo vale para M4A e vídeos acima de 1080p.

- Digite só os números. Por exemplo, 230 vira **2:30** e 13000 vira **1:30:00**.
  Apagar volta a **0:00**. Minutos e segundos vão de 00 a 59.
- Use **Do início**, **Até o fim (duração)** ou, no Android, as barras de ajuste.
  A mídia inteira é salva sem recorte quando os limites cobrem toda a duração.
- O resumo estima o tamanho e a duração. A fila só aceita um trecho válido.

O MediaFlow baixa e confere a mídia inteira, recorta no aparelho, valida o
resultado e publica só o trecho. O nome indica o intervalo, como
“Aula (2m30s–9m00s).mp3”. O MP3 busca os pontos escolhidos, com tolerância
de duração. O MP4 pode começar no quadro-chave anterior, pois preserva a
codificação do vídeo.

<details>
<summary><strong>Se algo der errado no recorte</strong></summary>

| Situação | O que acontece |
| --- | --- |
| A mídia baixada é mais curta do que a origem informou e não tem o trecho | A tarefa falha com o motivo (no Android, com as durações); o arquivo inteiro é apagado. Consulte de novo e escolha um trecho dentro da duração. |
| O recorte não sai ou não passa na conferência | A tarefa falha e o arquivo inteiro é apagado. **Tentar novamente** baixa de novo. |
| Falta de espaço para o recorte | No computador, a tarefa falha por espaço, sem deixar arquivos. No Android, o arquivo inteiro fica disponível para outra tentativa. Tirar a tarefa do histórico apaga esse arquivo. |

Veja também [o que a fila recupera após uma interrupção](#se-o-download-parar-no-meio).

</details>

---

## Playlists do YouTube

<img src="../assets/capturas/desktop/playlist.webp" width="720" alt="Computador: confirmação da playlist com a quantidade de vídeos, os indisponíveis e o formato">

<sub>Confirmação de uma playlist antes de adicionar à fila.</sub>

1. Cole o link da playlist e consulte. A consulta lista até 1.000 vídeos;
   se a playlist tiver mais, a lista sai marcada como parcial.
2. Desmarque o que não quiser. Por padrão, todos os vídeos disponíveis
   vêm marcados, uma vez cada; repetidos e indisponíveis (privados,
   removidos) ficam desmarcados.
3. Escolha MP4 com uma qualidade máxima ("melhor até 720p", por
   exemplo), MP3 ou M4A. Cada vídeo sai na maior qualidade compatível até
   o limite, sem ampliação. No computador, **Maior compatibilidade** usa só
   H.264; **Maior qualidade** aceita VP9 ou AV1 quando o H.264 não chega ao
   limite. Itens sem áudio AAC não são convertidos para outro formato.
4. Confirme. A confirmação mostra quantos vídeos foram escolhidos,
   quantos estão indisponíveis e quantos já estão na biblioteca no mesmo
   formato, que são pulados, a menos que você marque **Baixar de novo**.
   No computador, só arquivos inteiros disponíveis contam como baixados.
   A seleção é verificada novamente ao confirmar, e a interface avisa
   se a verificação falhar.

### Acompanhar a playlist

A playlist entra recolhida em **Playlists**, com a contagem de
concluídos, em andamento, com falha e aguardando. No computador, a
barra acompanha a quantidade de itens concluídos.

- **Cancelar restantes** cancela o item em andamento e os pendentes
  do grupo. Os concluídos e as tarefas fora dele seguem intactos.
- **Repetir itens** tenta novamente as falhas, os cancelados e os
  interrompidos.
- **Retirar da fila** uma playlist encerrada com falhas ou cancelamentos
  preserva os arquivos concluídos.

Se a fila do computador perder a conexão, a última leitura fica visível
com aviso de desatualização. Alterações voltam a ser possíveis ao reconectar.

---

## Biblioteca

Os downloads concluídos aparecem com busca, filtros por tipo e origem e
ordenação por data, nome ou tamanho. A busca realça o trecho encontrado.

[Usar a Biblioteca no computador](#no-computador) ·
[Usar a Biblioteca no Android](#no-android)

### Organização em agrupamentos

- **Playlists** formam grupos automaticamente. Downloads individuais
  começam avulsos. Cada arquivo pertence a um agrupamento por vez.
- **Adicionar à coleção** cria uma coleção ou move as mídias selecionadas
  para um grupo existente. Abra o grupo para adicionar ou selecionar arquivos,
  tocar seus áudios ou renomear.
- **Desagrupar** deixa as mídias avulsas na Biblioteca. No Android, use
  **Tirar da coleção** no menu do item ou da seleção. Os arquivos ficam no
  mesmo local e grupos vazios somem.

### No computador

<img src="../assets/capturas/desktop/principal-claro.webp" width="720" alt="Computador: fila em seções e biblioteca com mídias de exemplo">

<sub>Biblioteca em grade, ao lado da fila de downloads.</sub>

A Biblioteca fica abaixo da consulta. Alterne entre lista e grade nos
botões ao lado de **Abrir pasta**. O formato da lista, o tipo e a ordem
ficam salvos. Os filtros acompanham a rolagem e mais itens carregam ao
chegar ao fim. Em **Todos**, vídeos e áudios têm seções com **Ver todos**.
Com busca ou filtro, a lista é única.

#### Reproduzir

- **Um arquivo.** Abra no player integrado. Ele continua disponível
  durante outras consultas, responde às teclas de mídia e pode ser
  minimizado ou expandido. **Encerrar reprodução** libera o arquivo.
  Em caso de falha, use **Tentar novamente**.
- **Áudios da Biblioteca.** **Reproduzir todos os áudios** inclui
  as faixas acessíveis, até as avulsas, uma vez cada, na ordem da tela.
  Com busca ou filtro de origem, o botão vira **Reproduzir áudios
  filtrados** e toca só o que está na lista. Dentro de um grupo, a ação
  usa só seus áudios. Grupos mistos pedem confirmação e vídeos são abertos
  individualmente.
- **Áudios selecionados.** A seleção tem reprodução própria. Use
  os controles que aparecem na barra de seleção.

Em telas estreitas, o título recolhido usa uma linha. Os controles em
ícone mantêm seus nomes acessíveis.

Dentro de um grupo, o botão **Biblioteca** ou o Voltar do navegador
retornam à lista com a busca, os filtros e a posição de antes.

#### Selecionar e excluir

1. **Selecione.** Use o círculo da miniatura, <kbd>Ctrl</kbd>+clique
   ou <kbd>Shift</kbd>+clique para marcar um intervalo.
   **Selecionar exibidos** marca os itens apresentados. <kbd>Esc</kbd>
   desmarca. Mudar busca, filtro ou ordem encerra a seleção.
2. **Exclua.** Use o menu **⋮**, a barra de seleção ou <kbd>Delete</kbd>.
   Confirme a exclusão. Se a mídia estiver tocando nesta aba, a sessão
   se encerra quando a exclusão se efetivar.
3. **Desfaça se precisar.** Use **Desfazer** ou <kbd>Ctrl</kbd>+<kbd>Z</kbd>
   enquanto o aviso estiver na tela. Ações sucessivas têm prazos
   independentes. Fechar a página preserva os arquivos das ações
   pendentes.

<details>
<summary><strong>Arquivo indisponível ou removido por fora</strong></summary>

Com a página ativa, a Biblioteca revalida os arquivos. Registros
indisponíveis ficam sinalizados e com reprodução desativada. Se a
consulta falhar, as ações voltam quando a lista for atualizada.

Se você moveu a pasta do arquivo, veja [como recuperar o vínculo](#trocar-de-pasta-ou-mover-arquivos-no-computador).
Excluir um item indisponível tira só o registro.

Um arquivo alterado ou trocado fora do MediaFlow pode ficar no disco
depois de excluído da Biblioteca. Se a exclusão for interrompida,
o app não a repete ao reiniciar. Use **Abrir pasta** para localizar
o arquivo e decidir se quer apagá-lo.

</details>

### No Android

<img src="../assets/capturas/android/biblioteca.webp" width="260" alt="Android: Biblioteca com busca, filtros, Tocar tudo, vídeos para continuar, favoritas e artistas">
<img src="../assets/capturas/android/player.webp" width="260" alt="Android: player com a capa, a faixa atual, os controles, a fila, a letra, a velocidade e o timer">
<img src="../assets/capturas/android/letra.webp" width="260" alt="Android: a letra no lugar da capa, com a linha cantada em destaque">

<sub>Biblioteca, player e letra.</sub>

Toque numa capa para abrir a mídia. Um ponto marca o que ainda não foi visto,
e a aba **Biblioteca** mostra a quantidade. Com o app em segundo plano, a
notificação do download pode ter os botões **Tocar** ou **Reproduzir**.

A Biblioteca também tem estas listas:

- **Continuar**, com vídeos e áudios longos que você não terminou
- **Favoritas** e **Mais tocadas**
- **Artistas**, a partir de duas mídias do mesmo nome

O número de vezes que cada música tocou fica só no aparelho.

Voltar fecha primeiro a tela aberta. Da **Biblioteca**, volta para **Baixar**,
e de lá sai do app. A busca, os filtros e a posição da lista são mantidos
quando você sai de uma coleção.

#### Vídeos

<img src="../assets/capturas/android/video.webp" width="720" alt="Android: player de vídeo deitado, com legenda em português, velocidade, trava, preencher e girar">

O vídeo abre no player do MediaFlow e continua de onde você parou.

| Gesto | O que faz |
| --- | --- |
| Dois toques na lateral | Pula 10 s |
| Arrastar para os lados | Procura uma cena |
| Arrastar para cima ou para baixo nas bordas | Muda o brilho ou o volume |
| Segurar | Acelera |

Os botões mudam a velocidade, ligam a legenda, travam a tela e abrem a janela
flutuante. A legenda só aparece quando o autor publicou uma. Dentro de uma
coleção, o próximo vídeo começa quando o atual termina.

Para usar outro player, toque em **⋮** e em **Abrir em outro app**. Ele recebe
acesso só àquele arquivo.

#### Músicas

**Tocar tudo** toca os áudios que estão na tela, e o botão ao lado embaralha.
Com busca ou filtro, o nome muda para **Tocar os resultados**. Se você estiver
tocando a Biblioteca inteira, os downloads novos entram no fim da fila. O menu
**⋮** de cada faixa tem **Tocar a seguir** e **Adicionar à fila de
reprodução**.

Toque no miniplayer ou arraste para cima para abrir o player. Para trocar de
faixa, arraste para o lado.

- A **fila** mostra as músicas na ordem em que vão tocar, mesmo no aleatório.
  Arraste pela alça para mudar a ordem ou use **×** para tirar uma faixa.
- O **microfone** abre a letra. Ela vem da legenda do YouTube ou do próprio
  MP3. Se não houver, use **⋮ → Editar a letra** para colar o texto ou abrir
  um arquivo LRC ou TXT. Quando a letra tem tempos, toque numa linha para ir
  até ela.
- O **timer** pausa a música depois do tempo escolhido ou no fim da faixa.
- **⋮ → Equalizador do aparelho** abre o equalizador do celular, se ele tiver
  um.
- **Configurações → Música → Volume igual entre as músicas** abaixa as faixas
  mais altas. Os arquivos não são alterados.

A música continua com a tela apagada ou em outro app, e pausa se você
desconectar o fone. Dá para controlar pela notificação, pela tela de bloqueio
e pelo fone. Para parar e limpar a fila, toque em **×** no miniplayer ou em
**Encerrar reprodução**.

##### Widget

Em **Configurações → Música**, toque em **Pôr a música na tela inicial**. Sem
fila, o widget toca a Biblioteca.

<img src="../assets/capturas/android/widget-biblioteca.webp" width="300" alt="Widget sem fila: Suas músicas, com tocar e aleatório">
<img src="../assets/capturas/android/widget-tocando.webp" width="300" alt="Widget tocando: capa, faixa, artista, pausar e próxima">

#### Editar nome e artista

Use **⋮ → Editar nome e artista**. Para mudar o artista de várias mídias,
selecione-as e use **Mudar o artista**. A mudança aparece no app e nas cópias
exportadas. O arquivo na pasta continua com o nome antigo.

O que foi baixado até a versão 1.3.0 está sem artista. **Configurações →
Biblioteca → Completar os artistas** preenche os nomes. No TikTok e no X, o
nome está no link. No YouTube, o app faz uma consulta por vídeo. Nomes que
você editou não são trocados.

#### Selecionar, excluir e localizar

Segure um item para começar a seleção. Depois, toque nos outros ou arraste. A
barra tem compartilhar, excluir e tocar, e o menu tem favoritas e coleções.
Mudar a busca, o filtro ou a ordem desfaz a seleção.

**Excluir arquivo** apaga a mídia. Em arquivos importados, a opção é **Remover
vínculo da biblioteca**, que mantém o original. Você tem alguns segundos para
tocar em **Desfazer**. O app pede confirmação quando são vários itens ou
quando a faixa está tocando.

Para achar o arquivo no aparelho, use o ícone de pasta no alto da Biblioteca
ou **Abrir local do arquivo** no menu da mídia. No Android 8 e 9, o app
Arquivos abre na raiz, e você precisa ir até Download › MediaFlow.

Na ordem por nome, a lista tem um índice de letras.

#### No carro e por voz

O Android Auto mostra as músicas em quatro abas: **Músicas**, **Para você**,
**Artistas** e **Coleções**.

O Android Auto esconde apps instalados fora da Play Store. Para liberar:

1. No celular, abra as configurações do Android Auto. Perto do fim, toque em
   **Versão** e, depois, dez vezes nas informações que aparecem. Confirme em
   **OK**.
2. No menu **⋮**, abra as configurações de desenvolvedor e marque **Fontes
   desconhecidas**.
3. Reconecte ao carro.

O Google explica esse passo em
[Testar apps para carros](https://developer.android.com/training/cars/testing#unknown-sources).

No Assistente, diga "toque", o nome do artista, da música ou da coleção e "no
MediaFlow". Nem todo aparelho reconhece o comando.

#### Atalhos

Segure o ícone do app para baixar o link copiado, continuar a música ou abrir
a Biblioteca. Nos ajustes rápidos do Android, o bloco **Baixar link** também
consulta o link copiado.

---

## Configurações

<img src="../assets/capturas/desktop/configuracoes.webp" width="720" alt="Computador: painel de Configurações com pasta, aparência, formato preferido e atualizações">

<sub>Painel de Configurações no computador.</sub>

| Opção | Computador | Android |
| --- | --- | --- |
| Pasta de downloads | Sim, com a fila parada; os arquivos antigos ficam onde estavam até você [transferi-los](#trocar-de-pasta-ou-mover-arquivos-no-computador) | Sim, pelo seletor do Android |
| Tema claro, escuro ou do sistema | Sim | Sim |
| Qualidade sugerida | Marque **Salvar como padrão** ao escolher a qualidade | **Maior compatibilidade** ou **Maior qualidade** |
| Volume igual entre as músicas | — | Sim, ligado por padrão |
| Música na tela inicial | — | Sim, com um widget |
| Aviso de versão nova | Sim | Sim |
| Backup | [Registros da biblioteca](#backup-da-biblioteca-no-computador), sem as mídias | [Biblioteca completa](#exportar-e-importar-a-biblioteca-completa) |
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

---

## Armazenamento

| Sistema | Histórico e configurações | Downloads |
| --- | --- | --- |
| Windows | `%LOCALAPPDATA%\MediaFlow` | `%LOCALAPPDATA%\MediaFlow\downloads`, ou a pasta escolhida em Configurações |
| Linux | `~/.local/share/mediaflow` | `~/.local/share/mediaflow/downloads`, ou a pasta escolhida em Configurações |
| Android | Área privada do app | Download › MediaFlow, ou a pasta escolhida em Configurações |

No computador, cada download fica numa subpasta própria dentro da pasta
de downloads, e a remoção do programa não apaga nada disso.

### Trocar de pasta ou mover arquivos no computador

As opções ficam em **Configurações → Armazenamento**. As duas mostram o
que será feito antes de mudar algo.

- **Transferir biblioteca para esta pasta.** Depois de trocar a pasta de
  downloads, leva para ela os arquivos já baixados. No mesmo disco, não
  ocupa espaço extra. Em outro, cada cópia é conferida por SHA-256. Os
  originais ficam onde estão, a menos que você marque **Apagar cada
  original depois de conferir a cópia** e confirme de novo. Nada é
  sobrescrito, e a transferência pode ser cancelada.
- **Procurar arquivos movidos.** Se você moveu as pastas dos downloads para
  dentro da pasta atual, refaz o vínculo com os registros. A busca usa a
  subpasta de cada download, o nome e o tamanho. Arquivos renomeados ou
  soltos ficam de fora.

### Backup da biblioteca no computador

Em **Configurações → Backup da biblioteca**, **Exportar backup** salva um
arquivo com títulos, endereços, playlists, coleções e datas. Ele **não
inclui os vídeos e áudios**: copie também a pasta de downloads.

Em outra instalação, escolha em Configurações a pasta com os arquivos e use
**Restaurar backup…**, com a fila parada. A restauração só acrescenta o que
falta; os registros que já existem ficam como estão. Antes de gravar, o
MediaFlow guarda uma cópia da lista atual na pasta do histórico. O arquivo
de backup do Android não é aceito no computador, nem o contrário.

### Pasta de downloads no Android

Abra **Configurações → Armazenamento**. A tela mostra a pasta usada,
a localização informada pelo Android e o espaço livre quando disponível.
A pasta inicial é **Download › MediaFlow**.

#### Escolher outra pasta

1. Toque em **Escolher outra pasta** ou **Trocar de pasta**.
2. Escolha ou crie uma pasta no seletor. Toque em **Usar esta pasta**
   e confirme em **Permitir**. O Android bloqueia a raiz do armazenamento
   e a pasta Download inteira. Se cancelar, a pasta atual continua.
3. Se a Biblioteca já tiver arquivos, escolha se quer transferi-los ou
   **Usar só para novos downloads**. Para reverter a escolha, use
   **Usar a pasta do MediaFlow**.

<img src="../assets/capturas/android/armazenamento.webp" width="240" alt="Configurações no Android com a pasta de downloads, o espaço ocupado e livre e a qualidade de vídeo">
<img src="../assets/capturas/android/pasta.webp" width="240" alt="Confirmação de troca de pasta com a pasta nova, quantidade e tamanho dos arquivos">

<sub>Armazenamento e confirmação de troca de pasta no Android.</sub>

#### Transferir arquivos da Biblioteca

Use **Transferir arquivos** ao trocar de pasta ou **Trazer N arquivos
para esta pasta** quando já estiver na pasta de destino. Confira a
quantidade e o espaço na confirmação.

- A Biblioteca copia um arquivo por vez. Relê tamanho e SHA-256 antes
  de trocar o vínculo para a cópia. Se o nome já existir, cria outro,
  como `nome (1).mp3`.
- Os originais ficam onde estão por padrão. Se marcar **Apagar cada
  original depois que a cópia for conferida**, cada original sai após
  a conferência.
- Os downloads esperam durante a transferência e a música é encerrada.
  Se parar, os vínculos já conferidos valem na pasta nova. Os demais
  e o destino de novos downloads continuam na pasta anterior. Em
  **Configurações**, use **Retomar** ou **Deixar como está**.

#### Restabelecer o acesso

Se mover a pasta, retirar o cartão ou revogar a autorização, a fila
aguarda e os arquivos aparecem como **Indisponível**. Em **Configurações
→ Armazenamento**, use **Restabelecer acesso** e selecione a pasta atual.
Para outro destino, use **Trocar de pasta** ou **Usar a pasta do MediaFlow**.
Reconectar a pasta original pode restaurar o acesso.

> [!NOTE]
> **Baixado; aguardando a pasta de downloads** indica que a mídia já
> foi conferida e está guardada temporariamente. Assim que a pasta
> estiver gravável, o app publica a saída sem baixar de novo. O arquivo
> entra na Biblioteca depois de gravado e conferido no destino escolhido.

<details>
<summary><strong>Como ler Permissões e acessos</strong></summary>

<img src="../assets/capturas/android/permissoes.webp" width="240" alt="Configurações no Android com permissões, volume igual entre as músicas e atualizações">

Os estados são conferidos de novo ao voltar ao MediaFlow. No Android
10 ou mais novo, a pasta do MediaFlow não precisa de permissão e não aparece aqui.

- **Acesso ao armazenamento.** Aparece no Android 8 e 9 e com uma pasta
  escolhida por você. O estado pode ser **Autorizado**, **Não autorizado** ou
  **Indisponível**. **Retirar autorização** mantém a fila e os registros: a
  fila volta a baixar quando você restabelecer o acesso ou escolher outro
  destino, e os arquivos da pasta antiga voltam a abrir quando o acesso a ela
  for restabelecido.
- **Notificações de downloads.** O app mostra se estão autorizadas,
  bloqueadas pela permissão ou desativadas no Android. O botão abre
  a janela ou as configurações do sistema. Os controles de música
  usam a sessão de mídia e continuam disponíveis.

</details>

### Importação e exportação no Android

> [!IMPORTANT]
> Desinstalar apaga os registros privados. As mídias no armazenamento
> compartilhado permanecem e uma nova instalação pode precisar de
> autorização para lê-las. Antes de remover o app, exporte a biblioteca
> para uma pasta compartilhada que permanecerá acessível.

Se você moveu arquivos, atualizar o app mantém os registros, mas não
restaura o acesso à nova pasta automaticamente.

Abra **Importar e exportar** por **Importar mídias**
na Biblioteca ou por **Configurações → Biblioteca**.

1. Em **Mídias do aparelho**, use **Escolher pasta** e autorize a leitura.
   A busca começa ao escolher. **Buscar na pasta do MediaFlow** procura
   arquivos acessíveis ao app em **Download › MediaFlow**. Para arquivos
   movidos manualmente, escolha a pasta pelo seletor, mesmo que seja essa.
2. Confira as mídias novas e os vínculos a restaurar. Escolha o destino
   das novas mídias, toque em **Revisar seleção** e confirme. Uma
   correspondência única pelo conteúdo restaura o registro existente,
   mantendo título, origem e coleção. Conflitos e correspondências
   ambíguas ficam fora da seleção, antes das mídias já registradas.

Se houver duplicidade ou o arquivo já estiver em uso pela biblioteca,
procure o título em **Todas as origens**. Confira se outra entrada já
reproduz a faixa antes de remover qualquer item.

Os arquivos ficam no lugar. O MediaFlow cria vínculos sem copiar, mover ou
apagar os originais. MP3, MP4, M4A, WEBM, OGG e WAV são examinados pelo
Android; a disponibilidade de decodificadores varia conforme o aparelho.
Formatos ignorados e arquivos com falhas aparecem no resumo da busca.
A importação não converte arquivos. A reprodução ainda pode falhar em
arquivos parcialmente corrompidos.

Para mídias novas, escolha **Mídias avulsas**, **Uma coleção por subpasta**,
**Nova coleção** ou **Coleção existente**. Cada subpasta vira uma coleção e os arquivos da
pasta principal ficam avulsos. Registros novos sem origem conhecida usam
o filtro **Arquivos locais** e recebem títulos dos nomes dos arquivos.

#### Exportar e importar a biblioteca completa

Em **Biblioteca completa**, toque em **Exportar biblioteca** e escolha uma
pasta. Para concluir a exportação, as mídias precisam estar acessíveis e os
registros precisam passar pela conferência. O MediaFlow cria uma subpasta
com cópias conferidas das mídias e `MediaFlow-biblioteca.json`, com títulos,
origens, links, hashes, coleções, favoritas e letras. Uma falha ou um
cancelamento pode deixar a cópia incompleta. Os originais permanecem
intactos.

Para recuperar esses dados, use **Importar biblioteca**,
selecione o JSON exportado ou o manifesto de um backup antigo, autorize a
pasta das mídias e confirme os vínculos encontrados.

---

## Atualização e desinstalação

Quando houver aviso de versão nova, **Baixar atualização** abre o download no
navegador. Siga o procedimento de instalação do seu sistema.

- **Agora não** lembra de novo em 7 dias; **Ignorar esta versão** só avisa da próxima.
- Depois que você abre o link de um pacote, o app volta a avisar no dia
  seguinte se a versão instalada continuar antiga. O lembrete começa ao
  abrir o link, antes de o navegador concluir o download.
- Uma falha na verificação não bloqueia o uso. Se um download de mídia falhar
  porque a versão ficou antiga, a mensagem oferece a atualização.
- Em **Configurações → Atualizações**, use **Verificar agora** ou desative
  o aviso. No Android, se aparecer **Ver novidades**, abra essa tela para
  verificar de novo.

Como atualizar e desinstalar em cada sistema, e o que fica guardado:
[Windows](instalar-windows.md#atualizar-e-desinstalar),
[Android](instalar-android.md#atualizar-e-desinstalar) e
[Linux](instalar-linux.md#atualizar-e-desinstalar).

---

## Diferenças entre computador e Android

| Recurso | Computador | Android |
| --- | --- | --- |
| MP4 | Até 2160p conforme a origem | Até 2160p conforme a origem e o aparelho |
| Áudio das plataformas | MP3 ou M4A com AAC original | MP3 ou M4A com AAC original |
| Downloads ao mesmo tempo | Um | Até três, dois por origem |
| Se a internet cair | O item falha e você pode repetir | O app espera e tenta de novo |
| Links HTTPS diretos para mídia | — | MP4, MP3, M4A, WebM, OGG e WAV |
| Reprodução | Player integrado e teclas de mídia | Players próprios de áudio e vídeo, controles do sistema, widget e Android Auto |
| Letras e legendas | — | Sim, se o vídeo tiver legenda publicada |
| Acesso aos arquivos | **Abrir pasta** | **Abrir local do arquivo**, **Compartilhar** e **Exportar para outra pasta** |
| Recorte interrompido | Nova tentativa começa pelo download | Pode reaproveitar a mídia inteira já baixada |
