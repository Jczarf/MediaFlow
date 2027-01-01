<a href="../../README.md#instalação-e-uso"><picture>
  <source media="(max-width: 600px)" srcset="../assets/marca/faixas/instalacao-e-uso-celular.svg">
  <img src="../assets/marca/faixas/instalacao-e-uso.svg" width="840" alt="Documentação: Instalação e uso. Voltar ao índice">
</picture></a>

# Solução de problemas

Confira se o conteúdo abre no navegador **sem entrar na conta**, se a
conexão funciona e se você está na versão mais recente do MediaFlow.
Use a busca do navegador para localizar a mensagem que apareceu.

| Onde deu problema | Veja |
| --- | --- |
| Ao consultar | [O link não é aceito](#o-link-não-é-aceito) |
| Ao baixar | [O download falha](#o-download-falha) |
| Ao abrir | [O MediaFlow não abre no computador](#o-mediaflow-não-abre-no-computador) |
| No celular | [No Android](#no-android) |
| Ao instalar | [Windows](instalar-windows.md#se-algo-der-errado) · [Linux](instalar-linux.md#se-algo-der-errado) · [Android](instalar-android.md#se-algo-der-errado) |

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## O link não é aceito

### Endereço do vídeo ou da playlist

| O que apareceu | O que fazer |
| --- | --- |
| "Este link pertence ao …" | O link é de outra origem suportada. Cole o endereço de novo no campo da tela inicial. |
| "Este link corresponde a um Mix automático do YouTube" | Mixes (listas `RD…` geradas pelo YouTube) ainda não são suportados. Use uma playlist convencional ou o link de um vídeo; um link de vídeo aberto dentro de um Mix baixa só esse vídeo. |
| "Este link corresponde a um canal…" ou "…a um perfil…" | Canais e perfis inteiros não são baixados. Use o link de um vídeo, Reel ou publicação, ou uma playlist convencional. |
| "Informe o link de…" | O endereço não foi reconhecido como vídeo, Reel, publicação ou playlist da origem (uma foto, uma página de busca, um link incompleto). Copie o link de um único conteúdo. |
| Links compartilhados do Facebook ou Instagram | O MediaFlow resolve os aliases oficiais quando o destino é público. Se não funcionar, abra o vídeo e copie o endereço direto. |
| Links t.co | Não são aceitos. Abra a publicação e copie o endereço completo. |
| "Esta publicação tem vários itens" | Carrosséis com várias fotos ou vídeos não são suportados. |

### Acesso ao conteúdo

| O que apareceu | O que fazer |
| --- | --- |
| "Este link corresponde a uma lista pessoal do YouTube" | "Gostei" e "Assistir mais tarde" só abrem com login, que o MediaFlow não usa. |
| "… só libera este conteúdo com login" | A origem exige uma conta para mostrar o vídeo. O MediaFlow não faz login nem importa a sessão do navegador. Use conteúdo disponível sem entrar na conta. |
| "… bloqueou o acesso a este conteúdo a partir da sua rede" | A origem recusou a sua rede (já visto no TikTok). Tente mais tarde ou em outra rede. |
| "O conteúdo está indisponível ou tem acesso restrito" | Privado, removido, restrito por idade, região ou exclusivo para membros. O MediaFlow não contorna essas restrições. |
| "Endereços da rede local não são aceitos" | O link (ou o endereço para onde ele leva) aponta para a sua rede local ou para o próprio computador. O MediaFlow só baixa da internet pública. |

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## O download falha

### Escolha de formato

| O que apareceu | O que fazer |
| --- | --- |
| Só aparecem opções de áudio | A origem não ofereceu vídeo compatível. O MediaFlow não recodifica vídeo. |
| O vídeo baixado não abre na TV, no editor ou em outro player | Opções marcadas como VP9 ou AV1 não abrem em todos os programas. Baixe a versão em H.264, sem essa marca. |
| "…codec incompatível com o MP4 do MediaFlow" ou "…codec diferente do esperado para esta opção" | A origem não informava o codec e entregou outro. Consulte de novo e escolha outra qualidade ou o MP3. |
| "Nenhuma qualidade compatível até …p" | Na playlist, o vídeo não tem nenhuma versão compatível até o limite escolhido. Escolha um limite maior. |
| "O arquivo recebido não é uma mídia compatível" | O servidor entregou outra coisa (uma página, por exemplo) ou um arquivo corrompido. Nada é adicionado à biblioteca. |

### Falha durante o download

| O que apareceu | O que fazer |
| --- | --- |
| "Não foi possível conectar…" | Confira a internet. Se outros sites abrem, a origem pode estar fora do ar. |
| "…o extrator pode estar desatualizado" | Uma mudança na origem pode ter afetado o extrator. Verifique se há uma versão mais recente do MediaFlow; no ambiente de desenvolvimento, siga as dependências documentadas. |
| "Espaço insuficiente" | Libere espaço e use **Tentar novamente**. No computador, também é possível trocar a pasta de downloads. |
| "Sem resposta do …. Nova tentativa às …" | A internet caiu ou a origem está fora do ar. A fila tenta de novo na hora mostrada; no computador, **Tentar agora** dispensa a espera. |
| "O … limitou a conexão. Nova tentativa às …" | A plataforma recusou os pedidos por enquanto. A fila espera e tenta de novo, um download dela por vez. |
| "O … recusou o pedido. Nova tentativa …" | A plataforma recusou o arquivo. A fila consulta o link de novo e tenta mais duas vezes. |
| "O … recusou o pedido. Tente de novo mais tarde…" ou, no Android, "O … recusou a transferência. Tente novamente mais tarde." | As tentativas acabaram. Espere um minuto e use **Tentar novamente**. Acontece bastante com o X. Se continuar, procure uma versão mais nova do MediaFlow. |
| "O … limitou temporariamente esta conexão" | As tentativas acabaram e o limite continua. Aguarde antes de repetir; a duração do bloqueio depende da plataforma. |
| Download interrompido | Abra **Não concluídos** no computador ou **Baixar** no Android. Confira [quando tentar de novo e quando o arquivo já está guardado](uso.md#se-o-download-parar-no-meio). |

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## O MediaFlow não abre no computador

### Inicialização, navegador e sessão

| O que apareceu | O que fazer |
| --- | --- |
| O computador não abre a interface | Feche e abra de novo pelo menu: uma versão antiga ainda aberta é encerrada e a instalada assume (um download em andamento nela não é interrompido; o aviso diz para reabrir depois). Persistindo, rode `mediaflow --diagnostico` (ou o AppImage com `--diagnostico`). |
| A porta 8000 está ocupada ou o navegador não abre | Com a configuração padrão, o MediaFlow procura entre as portas 8000 e 8019. Com `--sem-navegador`, copie o endereço exibido no terminal. Se você definiu uma porta explicitamente, escolha outra com `--porta`. |
| "Algo deu errado no MediaFlow" no navegador | A página diz o que fazer: feche e abra o MediaFlow de novo; se continuar, gere o relatório de problema. |
| A aba mostra o ícone antigo depois de atualizar | Recarregue a página com **Ctrl+Shift+R**. |
| "ffprobe não pôde ser executado", ou nada abre no Linux | Confira a arquitetura, glibc 2.35+ e as dependências do pacote. Veja [onde roda](compatibilidade.md#linux). |
| Aviso de navegador antigo no topo | Atualize o navegador ou abra em outro. Veja os [requisitos do navegador](compatibilidade.md#navegador). |
| Fechei, mas continua rodando | É assim mesmo: use **Configurações → Encerrar o MediaFlow** ou, no Windows, o ícone perto do relógio. Veja [Fechar, suspender ou desligar](uso.md#fechar-suspender-ou-desligar). |
| "Sessão não autorizada" no navegador | Abra o MediaFlow pelo atalho ou pelo comando `mediaflow`, que já abre a sessão autorizada. |

### Dados e pasta de downloads

| O que apareceu | O que fazer |
| --- | --- |
| "Use um diretório próprio e dedicado…" ou "…pertence a outra conta do Windows" | Confira se a pasta de dados pertence à sua conta. No Windows, abra **Propriedades → Segurança → Avançadas → Proprietário** em `%LOCALAPPDATA%\MediaFlow` ou na pasta indicada no erro. |
| "A lista de downloads estava danificada e começou de novo" | Seus vídeos e áudios continuam na pasta de downloads. A lista antiga ficou guardada ao lado, como `tarefas.sqlite3.ilegivel-…`. |
| "A pasta de downloads escolhida não está disponível" | Conecte o pendrive ou o disco, ou escolha outra pasta em Configurações. Os downloads esperam. |
| **Indisponível** na capa, na biblioteca do computador | O arquivo saiu da pasta de downloads. Se ela fica em outro disco, conecte o disco. Se você moveu a pasta, use **Procurar arquivos** no aviso da Biblioteca. Veja [como refazer o vínculo](uso.md#trocar-de-pasta-ou-mover-arquivos-no-computador). |
| "Cole com Ctrl+V" ao clicar em **Colar** | O navegador não deixou o MediaFlow ler o que você copiou. Use <kbd>Ctrl</kbd>+<kbd>V</kbd>. Para usar o botão, permita a área de transferência para este endereço nas configurações do navegador. |
| "Não foi possível iniciar o MediaFlow" depois de voltar a uma versão antiga | A lista já foi atualizada por uma versão mais nova e continua intacta. Reinstale a versão nova ou restaure a cópia do histórico feita antes de atualizar. |
| "Destino inválido, inacessível ou sem suporte a hard links" | Confira se a pasta existe, permite gravação e oferece hard links. FAT32 e exFAT não oferecem esse recurso. Escolha um destino compatível, como NTFS ou ext4. |

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## No Android

### Permissões e pasta

| O que apareceu | O que fazer |
| --- | --- |
| Android 8 e 9: "Não foi possível iniciar o download. Permita o acesso ao armazenamento para continuar." | Toque de novo em **Adicionar à fila** (ou em **Permitir**) e permita na janela do Android. A consulta e a seleção continuam na tela. |
| A janela de notificações ou de armazenamento não aparece mais | O Android pode deixar de mostrar a solicitação após recusas. Use **Abrir configurações** e ative a permissão do MediaFlow. |
| "A pasta MediaFlow ainda não existe" | Ela é criada em Download no primeiro download. |
| "O MediaFlow não possui mais acesso à pasta de downloads selecionada…" | Veja [como restabelecer o acesso à pasta](uso.md#restabelecer-o-acesso). |
| Item "Indisponível" na biblioteca | O arquivo foi apagado, renomeado ou movido fora do MediaFlow, ou a pasta ficou inacessível. **Informações do arquivo** mostra o motivo. |

### Downloads e reprodução

| O que apareceu | O que fazer |
| --- | --- |
| "O endereço não disponibilizou o arquivo" | No Android, o link direto retornou erro (por exemplo, 404) ou exige login. |
| "Nenhum app instalado abre este tipo de arquivo" | Aparece em **Abrir em outro app**: nenhum outro player aceita o formato. O próprio MediaFlow continua abrindo o arquivo. |
| O MediaFlow não aparece no Android Auto | O Auto esconde apps instalados fora da Play Store. [Permita as fontes desconhecidas](uso.md#no-carro-e-por-voz) nas configurações dele. |
| Uma faixa não tem letra | A letra só vem quando o vídeo tem legenda publicada; as automáticas ficam de fora. Cole a sua em **Editar a letra**, no menu do player. |
| Algumas músicas ficaram mais baixas depois da 1.4.0 | É o **Volume igual entre as músicas**. Desligue em **Configurações → Música**. |
| Músicas antigas sem artista | Use **Configurações → Biblioteca → Completar os artistas**. |
| Um atalho do ícone abre a tela errada | Abra o app uma vez depois de atualizar. |
| A música para ao desconectar os fones | É o comportamento esperado; toque em reproduzir para continuar no alto-falante. |
| O download para com a tela apagada | Confira [o limite do Android e as opções de bateria](#downloads-com-a-tela-apagada). |
| "A transferência foi interrompida pelo Android" | Abra o app e use **Tentar novamente**. O [limite em segundo plano](#downloads-com-a-tela-apagada) pode ter sido atingido. |

### Downloads com a tela apagada

No Android 15+, para apps destinados à API 35 ou superior, o sistema limita
os serviços de sincronização de dados em segundo plano a seis horas acumuladas
em 24 horas. Trazer o aplicativo ao primeiro plano redefine o contador.
Consulte o [limite dos serviços no Android](https://developer.android.com/develop/background-work/services/fgs/timeout?hl=pt-br).

Se a fila para antes desse limite, procure **bateria** nas Configurações
do aparelho. A opção e o nome variam por fabricante.

<details>
<summary><strong>Opções de bateria por fabricante</strong></summary>

| Marca | Nome comum da opção |
| --- | --- |
| Samsung | Apps que nunca entram em suspensão |
| Xiaomi, Redmi, POCO | Início automático; Bateria → Sem restrições |
| OPPO, realme, OnePlus | Início automático; Permitir atividade em segundo plano |
| vivo | Permitir atividade em segundo plano |
| Huawei | Inicialização de apps → Gerenciar manualmente |
| Motorola, Google, Nokia | Bateria do app → Sem restrições |

Os nomes variam. O site [Don't kill my app](https://dontkillmyapp.com) (em inglês)
detalha cada marca.

</details>

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Está lento

| O que acontece | O que fazer |
| --- | --- |
| Demora a abrir logo depois de instalar, no Windows | Aguarde a primeira abertura. O [histórico de desempenho](../engenharia/testes.md#ambientes-e-desempenho) tem os tempos observados. |
| MP3 demora muito mais que MP4 | Converter áudio em MP3 exige mais processamento. Se o objetivo for guardar o vídeo, escolha MP4 em 360p ou 480p. |
| "Preparando" por minutos num celular simples | Memória, processador e tamanho da mídia influenciam o preparo. Feche outros apps e confira o espaço livre. |
| O computador trava ao baixar | Deixe ao menos 512 MB de memória livre e feche abas. |

O que esperar de cada aparelho está em
[Compatibilidade](compatibilidade.md#em-um-aparelho-simples).

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Relatar um problema

- **Android:** use **Configurações → Diagnóstico → Compartilhar diagnóstico**.
- **Computador:** use **Ajuda → Gerar relatório de problema**. Ele baixa um arquivo de texto
  com a versão, o sistema, as dependências do motor e o fim do registro.
- **Se a interface não abrir:** o mesmo relatório sai no terminal com `mediaflow --relatorio`.
- **Registro completo:** fica em `<pasta de dados>/logs/mediaflow.log`; o caminho aparece em
  Configurações.

- **O que sai do relatório.** A pasta pessoal vira `~`, e o token de sessão e os parâmetros de URLs são
  omitidos.
- **O que pode ficar.** Caminhos de URLs e outros dados do registro. Revise qualquer relatório, inclusive
  o do Android, antes de compartilhar.
- **Nada é enviado sozinho.** O relatório só sai do aparelho se você o enviar.

Com o relatório revisado em mãos, [abra uma issue](https://github.com/Jczarf/MediaFlow/issues/new/choose)
descrevendo o que aconteceu. Falhas de segurança seguem a [política de segurança](../../SECURITY.md).

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

**Veja também**

[![Guia de uso: consulta, trechos e biblioteca](../assets/marca/cartoes/uso.svg)](../usuario/uso.md)
[![Compatibilidade: requisitos e ambientes testados](../assets/marca/cartoes/compatibilidade.svg)](../usuario/compatibilidade.md)
[![Histórico de mudanças: alterações por versão](../assets/marca/cartoes/historico.svg)](../../CHANGELOG.md)
