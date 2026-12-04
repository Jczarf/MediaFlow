<div align="center">

# Solução de problemas

Procure a mensagem que apareceu. Use <kbd>Ctrl</kbd>+<kbd>F</kbd>, ou a busca do navegador no celular.

[Referência rápida](#referência-rápida) ·
[O link não é aceito](#o-link-não-é-aceito) ·
[O download falha](#o-download-falha) ·
[Não abre no computador](#o-mediaflow-não-abre-no-computador) ·
[No Android](#no-android) ·
[Está lento](#está-lento) ·
[Relatar um problema](#relatar-um-problema)

</div>

> **Em resumo:** confira a internet, veja se o vídeo abre no navegador **sem
> entrar na conta** e atualize o MediaFlow. Isso resolve a maioria dos casos.

Não consegue **instalar**? Veja [Windows](instalar-windows.md#se-algo-der-errado),
[Android](instalar-android.md#se-algo-der-errado) ou
[Linux](instalar-linux.md#se-algo-der-errado).

## Referência rápida

| Você vê | O que costuma ser | Onde resolver |
| --- | --- | --- |
| O link não é aceito | Canal, perfil, Mix, lista pessoal ou link de outra origem | [O link não é aceito](#o-link-não-é-aceito) |
| Pede login ou diz que o acesso é restrito | A origem exige conta, e o MediaFlow não usa contas | [O link não é aceito](#o-link-não-é-aceito) |
| Só aparece MP3 | O vídeo não existe em H.264 | [O download falha](#o-download-falha) |
| "…o extrator pode estar desatualizado" | O site de origem mudou | Atualize o MediaFlow |
| Download **Interrompido** | O programa fechou ou o aparelho desligou | **Tentar novamente**; veja [Segundo plano](segundo-plano.md) |
| O MediaFlow não abre no computador | Versão antiga aberta, ou pasta ou disco indisponível | [Não abre no computador](#o-mediaflow-não-abre-no-computador) |
| Fechei, mas continua rodando | É o esperado | **Encerrar o MediaFlow**, em Configurações ou no ícone perto do relógio |
| No Android, para com a tela apagada | Economia de bateria do aparelho | [No Android](#no-android) |
| Está lento | Aparelho simples, ou conversão para MP3 | [Está lento](#está-lento) |

**Ainda com problema?** Procure a mensagem exata nas seções abaixo ou
[relate o problema](#relatar-um-problema).

## O link não é aceito

| O que apareceu | O que fazer |
| --- | --- |
| "Este link pertence ao …" | O link é de outra origem suportada. Use o botão "Consultar no …" ou escolha a origem certa. |
| "Este link corresponde a um Mix automático do YouTube" | Mixes (listas `RD…` geradas pelo YouTube) ainda não são suportados. Use uma playlist convencional ou o link de um vídeo; um link de vídeo aberto dentro de um Mix baixa só esse vídeo. |
| "Este link corresponde a uma lista pessoal do YouTube" | "Gostei" e "Assistir mais tarde" só abrem com login, que o MediaFlow não usa. |
| "Este link corresponde a um canal…" ou "…a um perfil…" | Canais e perfis inteiros não são baixados. Use o link de um vídeo, Reel ou publicação, ou uma playlist convencional. |
| "Informe o link de…" | O endereço não foi reconhecido como vídeo, Reel, publicação ou playlist da origem (uma foto, uma página de busca, um link incompleto). Copie o link de um único conteúdo. |
| Links fb.watch ou t.co | Não são aceitos porque só um redirecionamento revelaria o destino. Abra o vídeo no navegador e copie o endereço completo. |
| "… só libera este conteúdo com login" | A origem exige uma conta para mostrar o vídeo. O MediaFlow não usa contas nem cookies. |
| "… bloqueou o acesso a partir da sua rede" | A origem recusou a sua rede (já visto no TikTok). Tente mais tarde ou em outra rede. |
| "O conteúdo está indisponível ou tem acesso restrito" | Privado, removido, restrito por idade, região ou exclusivo para membros. O MediaFlow não contorna essas restrições. |
| "Esta publicação tem vários itens" | Carrosséis com várias fotos ou vídeos não são suportados. |
| "Endereços da rede local não são aceitos" | O link (ou o endereço para onde ele leva) aponta para a sua rede local ou para o próprio computador. O MediaFlow só baixa da internet pública. |

## O download falha

| O que apareceu | O que fazer |
| --- | --- |
| Só aparece a opção MP3 | A origem publica o vídeo só em VP9 ou outro codec que não é H.264. O MediaFlow não converte vídeo; o áudio pode ser baixado. |
| "…codec incompatível com o MP4 do MediaFlow" | A origem não informava o codec e entregou outro. Tente outra qualidade ou o MP3. |
| "Nenhuma qualidade compatível até …p" | Na playlist, o vídeo não tem nenhuma versão em H.264 até o limite escolhido. Escolha um limite maior. |
| "Não foi possível conectar…" | Confira a internet. Se outros sites abrem, a origem pode estar fora do ar. |
| "…o extrator pode estar desatualizado" | O site de origem mudou, e o yt-dlp incluído precisa de atualização. Instale a versão mais recente do MediaFlow; na instalação por Python, atualize o yt-dlp. |
| "Espaço insuficiente" | Libere espaço e use **Tentar novamente**. No computador, também é possível trocar a pasta de downloads. |
| "O … limitou temporariamente esta conexão" | Muitos pedidos seguidos. Espere alguns minutos e use **Tentar novamente**. |
| Download interrompido | Aparece como "Interrompido", em **Com problema** no computador. Use **Tentar novamente**; a transferência recomeça do início. |
| "O arquivo recebido não é uma mídia compatível" | O servidor entregou outra coisa (uma página, por exemplo) ou um arquivo corrompido. Nada é adicionado à biblioteca. |

## O MediaFlow não abre no computador

| O que apareceu | O que fazer |
| --- | --- |
| O computador não abre a interface | Feche e abra de novo pelo menu: uma versão antiga que tenha ficado aberta é encerrada e a instalada assume (um download em andamento nela não é interrompido; o aviso diz para reabrir depois). Se a porta 8000 estiver com outro programa, o MediaFlow usa uma das seguintes. Persistindo, rode `mediaflow --diagnostico` (ou o AppImage com `--diagnostico`). Com `--sem-navegador`, o endereço autorizado aparece no terminal. |
| "Algo deu errado no MediaFlow" no navegador | A página diz o que fazer: feche e abra o MediaFlow de novo; se continuar, gere o relatório de problema. |
| A aba mostra o ícone antigo depois de atualizar | Recarregue a página com **Ctrl+Shift+R**. |
| "Use um diretório próprio e dedicado…" ou "…pertence a outra conta do Windows" | Instale a 0.8.1 ou mais recente. Persistindo, confira em `%LOCALAPPDATA%\MediaFlow` se a pasta é da sua conta: **Propriedades → Segurança → Avançadas → Proprietário**. |
| "A lista de downloads estava danificada e começou de novo" | Seus vídeos e áudios continuam na pasta de downloads. A lista antiga ficou guardada ao lado, como `tarefas.sqlite3.ilegivel-…`. |
| "A pasta de downloads escolhida não está disponível" | Conecte o pendrive ou o disco, ou escolha outra pasta em Configurações. Os downloads esperam. |
| "Destino inválido, inacessível ou sem suporte a hard links" | A pasta está num disco exFAT ou FAT32, comum em pendrives. Escolha uma pasta do computador e copie depois. |
| "ffprobe não pôde ser executado", ou nada abre no Linux | O sistema é mais antigo que o aceito (glibc 2.35), ou usa musl. Veja [onde roda](compatibilidade.md#linux). |
| Aviso de navegador antigo no topo | Atualize o navegador ou abra em outro. Veja as [versões mínimas](compatibilidade.md#navegador). |
| Fechei, mas continua rodando | É assim mesmo: use **Configurações → Encerrar o MediaFlow** ou, no Windows, o ícone perto do relógio. Veja [Segundo plano](segundo-plano.md#no-computador). |
| "Sessão não autorizada" no navegador | Abra o MediaFlow pelo atalho ou pelo comando `mediaflow`, que já abre a sessão autorizada. |

## No Android

| O que apareceu | O que fazer |
| --- | --- |
| "O endereço não disponibilizou o arquivo" | No Android, o link direto retornou erro (por exemplo, 404) ou exige login. |
| Android 8 e 9: "Não foi possível iniciar o download. Permita o acesso ao armazenamento para continuar." | Toque de novo em **Adicionar à fila** (ou em **Permitir**) e permita na janela do Android. A consulta e a seleção continuam na tela. |
| A janela de notificações ou de armazenamento não aparece mais | Depois de duas recusas, o Android não mostra mais a janela. Use **Abrir configurações** e ative a permissão do MediaFlow. |
| "A pasta MediaFlow ainda não existe" | Ela é criada em Download no primeiro download. |
| "Nenhum app instalado abre este tipo de arquivo" | O aparelho não tem player de vídeo para o formato. Instale um player ou use **Compartilhar** ou **Exportar para pasta…**. |
| "O MediaFlow não possui mais acesso à pasta de downloads selecionada…" | Veja [Pasta de downloads no Android](uso.md#pasta-de-downloads-no-android). |
| Item "Indisponível" na biblioteca | O arquivo foi apagado, renomeado ou movido fora do MediaFlow, ou a pasta ficou inacessível. **Informações do arquivo** mostra o motivo. |
| A música para ao desconectar os fones | É o comportamento esperado; toque em reproduzir para continuar no alto-falante. |
| O download para com a tela apagada | Libere o MediaFlow na economia de bateria: [guia por marca](instalar-android.md#se-algo-der-errado). |
| "A transferência foi interrompida pelo Android" | O Android 15 ou mais recente limita a 6 horas por dia. Abra o app e use **Tentar novamente**. |

## Está lento

| O que acontece | O que fazer |
| --- | --- |
| Demora a abrir logo depois de instalar, no Windows | Na primeira vez pode levar uns 20 segundos; depois, 1 a 5. |
| MP3 demora muito mais que MP4 | O MP3 é convertido no seu aparelho; o MP4 não. Num computador fraco, 10 minutos de áudio levam até 4 minutos. |
| "Preparando" por minutos num celular simples | Com 1 GB de RAM é esperado. Feche outros apps. |
| O computador trava ao baixar | Deixe ao menos 512 MB de memória livre e feche abas. |

O que esperar de cada aparelho está em
[Compatibilidade](compatibilidade.md#em-um-aparelho-simples).

## Relatar um problema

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

---

<div align="center">

[Documentação](README.md) · **Não resolveu? [Abra um relato](https://github.com/Jczarf/MediaFlow/issues/new/choose)** · [Como usar](uso.md)

</div>
