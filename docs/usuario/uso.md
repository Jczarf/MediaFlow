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

<sub>As capturas usam mídias de demonstração.</sub>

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
| 13 ou mais recente | Notificações, opcionais. O pedido automático ocorre uma vez. Sem a permissão, acompanhe o progresso na aba **Downloads**. |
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
   link para a janela.
2. **Consulte.** A origem é identificada automaticamente no computador
   e no Android.
3. **Confira** o título, o autor, a duração e a miniatura.
4. **Escolha** vídeo ou áudio e a qualidade.
5. **Adicione à fila.** Quando terminar, o arquivo aparece na Biblioteca.

<img src="../assets/capturas/desktop/resultado.webp" width="720" alt="Computador: vídeo consultado, com as qualidades e o botão Adicionar à fila">

<sub>Resultado da consulta, com qualidades e o botão Adicionar à fila.</sub>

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

A fila baixa um item por vez. No computador, aparece ao lado da
Biblioteca. No Android, abra a aba **Downloads**. Enquanto uma mídia
termina de ser processada, a próxima já pode começar a baixar.

### Depois de adicionar à fila

- **Computador.** Quando uma tarefa entra, a interface limpa o
  campo e a consulta. Uma falha ou playlist sem itens novos mantém os dois.
  As seções **Em andamento**, **Na fila**, **Playlists** e **Com problema**
  têm **Mostrar mais** quando há outros itens.
- **Android.** Depois de adicionar uma playlist, volte de **Downloads**
  para **Consultar** para ver a seleção. A notificação de downloads mostra
  o progresso se estiver autorizada.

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
  **Remover do agrupamento** no item ou **Retirar do agrupamento** na
  seleção. Os arquivos ficam no mesmo local e grupos vazios somem.

### No computador

<img src="../assets/capturas/desktop/principal-claro.webp" width="720" alt="Computador: fila em seções e biblioteca com mídias de exemplo">

<sub>Biblioteca em grade, ao lado da fila de downloads.</sub>

A Biblioteca fica abaixo da consulta. Alterne entre lista e grade nos
botões ao lado de **Abrir pasta**. O formato da lista, o tipo e a ordem
ficam salvos. Os filtros acompanham a rolagem e mais itens carregam ao
chegar ao fim. Em **Todos**, vídeos e áudios têm seções com **Ver todos**.
Com busca ou filtro, a lista é única.

#### ▶️ Reproduzir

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

<img src="../assets/capturas/android/biblioteca.webp" width="260" alt="Android: biblioteca de áudio com uma faixa sintética">

<sub>Biblioteca de áudio com uma faixa de demonstração.</sub>

Toque num vídeo pela miniatura ou num áudio pela capa com nota musical.
Os novos arquivos têm um ponto na capa até a próxima visita. A aba
**Biblioteca** mostra quantos chegaram. Em segundo plano, notificações
autorizadas podem oferecer **Tocar** ou **Reproduzir**.

O gesto ou botão de voltar fecha primeiro a tela interna. Em **Biblioteca**
ou **Downloads**, retorna a **Consultar**, mantendo a consulta. Só na raiz
o próximo retorno sai do app; a fila e a reprodução seguem as regras
de segundo plano. Ao sair de uma coleção, a Biblioteca retoma a busca,
os filtros e a posição anteriores.

#### ▶️ Reproduzir ou compartilhar

- **Vídeo.** Abre no player escolhido pelo Android, com leitura
  temporária só daquele arquivo. Se nenhum app abrir, use
  **Compartilhar** ou **Exportar para pasta…** no menu **⋮**.
- **Áudio.** Toca no MediaFlow. **Reproduzir tudo** usa os áudios
  acessíveis da visão atual. Com busca ou filtros, use **Reproduzir
  resultados (áudio)**. A fila inclui só as faixas acessíveis que atendem
  à busca e aos filtros. Os agrupamentos aparecem à parte. Ao tocar a Biblioteca
  inteira, downloads novos entram ao fim da fila. Na faixa, o
  menu **⋮** oferece **Tocar a seguir** e **Adicionar à fila de reprodução**
  quando há uma sessão ativa.

#### Selecionar, excluir e localizar

- **Selecionar.** Segure um item ou toque em **Selecionar** no
  menu **⋮**. Marque os outros com toques ou arrastando. A barra
  permite compartilhar, excluir ou tocar os áudios da seleção. Mudar
  busca, origem, tipo ou ordem desmarca a visão anterior.
- **Excluir arquivo** apaga a mídia. **Remover vínculo da biblioteca**
  tira o registro importado e preserva o original. Há prazo para
  **Desfazer** em cada ação. Vários itens ou uma faixa em uso pedem
  confirmação. A ação numa faixa em uso pode mudar ou encerrar a reprodução.
- **Buscar numa lista longa.** Em **Todos**, cada seção tem
  **Ver todos**. Os filtros e a seção atual acompanham a rolagem.
  Na ordem por nome, o índice de letras pula até a letra.
- **Encontrar no gerenciador.** Use **Abrir pasta** perto da contagem
  ou **Abrir local do arquivo** no menu da mídia. No Android 8 e 9,
  o app Arquivos do sistema abre a raiz. Siga o caminho que o MediaFlow
  exibir, como Download › MediaFlow.

#### 🎧 Controlar a fila de música

<img src="../assets/capturas/android/player.webp" width="260" alt="Android: player expandido com a faixa atual, posição, anterior, pausar, próxima, aleatório e repetição">

- **Miniplayer.** Toque para abrir o player. Ele mostra a posição
  e oferece anterior, próxima, aleatório e repetição de uma faixa ou
  de todas. No Android 14+, o gesto de voltar encolhe o player.
- **Fila de reprodução.** Toque numa faixa para pular até ela.
  Arraste pela alça **≡** para reordenar ou use **×** para tirar só da fila.
- **Fora do app.** A música segue com a tela apagada ou em outro app.
  Use a notificação, a tela de bloqueio ou fones Bluetooth. Desconectar
  os fones pausa.
- **Parar.** Use **×** no miniplayer ou nos controles de mídia, ou
  **Encerrar reprodução** no menu do player. Isso esvazia a fila de
  música e preserva os arquivos. Os downloads continuam.

---

## Configurações

<img src="../assets/capturas/desktop/configuracoes.webp" width="720" alt="Computador: painel de Configurações com pasta, aparência, formato preferido e atualizações">

<sub>Painel de Configurações no computador.</sub>

| Opção | Computador | Android |
| --- | --- | --- |
| Pasta de downloads | Sim, com a fila parada; os arquivos antigos ficam onde estavam até você [transferi-los](#trocar-de-pasta-ou-mover-arquivos-no-computador) | Sim, pelo seletor do Android |
| Tema claro, escuro ou do sistema | Sim | Sim |
| Formato preferido | Marque **Salvar como padrão** ao escolher a qualidade | Idem |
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

#### 📁 Escolher outra pasta

1. Toque em **Escolher outra pasta** ou **Trocar de pasta**.
2. Escolha ou crie uma pasta no seletor. Toque em **Usar esta pasta**
   e confirme em **Permitir**. O Android bloqueia a raiz do armazenamento
   e a pasta Download inteira. Se cancelar, a pasta atual continua.
3. Se a Biblioteca já tiver arquivos, escolha se quer transferi-los ou
   **Usar só para novos downloads**. Para reverter a escolha, use
   **Usar a pasta do MediaFlow**.

<img src="../assets/capturas/android/armazenamento.webp" width="240" alt="Configurações no Android com a pasta de downloads, espaço disponível e permissões">
<img src="../assets/capturas/android/pasta.webp" width="240" alt="Confirmação de troca de pasta com a pasta nova, quantidade e tamanho dos arquivos">

<sub>Armazenamento e confirmação de troca de pasta no Android.</sub>

#### 📦 Transferir arquivos da Biblioteca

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

<img src="../assets/capturas/android/permissoes.webp" width="240" alt="Permissões e acessos com estado do armazenamento, disponibilidade da pasta e notificações">

Os estados são conferidos de novo ao voltar ao MediaFlow.

- **Acesso ao armazenamento.** Para a pasta do MediaFlow, mostra
  **Não necessário** no Android 10+ ou a permissão do Android 8 e 9.
  Para uma pasta escolhida, o estado do acesso concedido pelo seletor aparece
  como **Autorizado**, **Não autorizado** ou **Indisponível**.
- **Disponibilidade da pasta.** Indica se existe e está gravável.
  Ao usar **Retirar autorização**, a fila e os registros ficam.
  A fila pode voltar a baixar quando você restabelecer o acesso ou
  escolher outro destino. Os arquivos da pasta antiga voltam a abrir
  quando o acesso a ela for restabelecido.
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
   mantendo título, origem e agrupamento. Conflitos e correspondências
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

Para mídias novas, escolha **Mídias avulsas**, **Agrupar por subpastas**,
**Nova coleção** ou **Coleção existente**. Cada subpasta vira uma coleção e os arquivos da
pasta principal ficam avulsos. Registros novos sem origem conhecida usam
o filtro **Arquivos locais** e recebem títulos dos nomes dos arquivos.

#### Exportar e importar a biblioteca completa

Em **Biblioteca completa**, toque em **Exportar biblioteca** e escolha uma
pasta. Para concluir a exportação, as mídias precisam estar acessíveis e os
registros precisam passar pela conferência. O MediaFlow cria uma subpasta
com cópias conferidas das mídias e `MediaFlow-biblioteca.json`, com títulos,
origens, links, hashes e agrupamentos. Uma falha ou um cancelamento pode
deixar a cópia incompleta. Os originais permanecem intactos.

Para recuperar os metadados e agrupamentos, use **Importar biblioteca**,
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
| MP4 | Maior qualidade H.264 da origem | Até 2160p conforme a origem e o aparelho |
| Áudio das plataformas | MP3 | MP3 ou M4A com AAC original |
| Links HTTPS diretos para mídia | — | MP4, MP3, M4A, WebM, OGG e WAV |
| Reprodução | Player integrado e teclas de mídia | Áudio com controles do sistema; vídeo no player do aparelho |
| Acesso aos arquivos | **Abrir pasta** | **Abrir pasta**, **Abrir local do arquivo**, **Compartilhar** e **Exportar para pasta…** |
| Recorte interrompido | Nova tentativa começa pelo download | Pode reaproveitar a mídia inteira já baixada |
