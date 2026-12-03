# Segurança

## Como relatar

> [!IMPORTANT]
> Não abra uma issue pública. Use o
> [relato privado de vulnerabilidades](https://github.com/Jczarf/MediaFlow/security/advisories/new).

Inclua a versão, a plataforma e os passos para reproduzir. Por ser um projeto
pessoal, não há prazo garantido de resposta. Só a versão mais recente de cada
plataforma recebe correções.

### Dados locais de aceite

O aceite e a preferência do Sobre ficam no perfil local. A API do
computador aplica as mesmas verificações de sessão e CSRF aos novos
endpoints. No Android, a Biblioteca e o serviço da fila conferem o
aceite antes de iniciar operações. O registro tem o texto identificado
por hash e o horário de aceite, com alcance limitado ao dispositivo.

## O que o MediaFlow protege

- **Computador:** o servidor escuta só em `127.0.0.1`, recusa `Host` que
  não seja local (proteção contra DNS rebinding), recusa `Origin` e
  `Sec-Fetch-Site` de outros sites e exige um token de sessão do usuário
  que iniciou o programa (cookie `HttpOnly`, `SameSite=Strict`). Ações
  que alteram estado exigem JSON e o cabeçalho `X-MediaFlow: 1`. O token
  e o banco ficam em pasta com permissão restrita ao usuário (ACL no
  Windows). O worker de download roda em processo separado, sem shell.
  Todas as respostas levam uma Content-Security-Policy que só aceita
  scripts e estilos do próprio servidor; as páginas `/docs` e `/redoc`
  do FastAPI, que carregariam scripts de uma CDN, ficam desligadas.
- **Conexões externas (computador e Android):** só endereços HTTPS das
  cinco origens são aceitos, o yt-dlp usa só os extratores de cada origem
  (nunca o genérico) e os fluxos precisam vir das redes de distribuição da
  origem. Durante a consulta e o download, qualquer conexão a loopback,
  rede privada, link-local, CGNAT, multicast ou IPv6 que embuta esses
  endereços é recusada no momento da conexão, pelo IP já resolvido, o que
  cobre redirecionamentos e DNS rebinding. No computador isso é um audit
  hook do Python; no Android, o mesmo hook no yt-dlp e um DNS filtrado no
  OkHttp (links diretos, miniaturas e inspeção de codecs). Na inspeção
  de codecs, o FFprobe (computador) e o MediaExtractor (Android) só leem
  arquivo local; os bytes vêm pelo cliente filtrado.
- **Aviso de versão nova:** no máximo uma consulta automática por dia à API
  pública do GitHub, sem conta nem identificador; pode ser desativada. Uma
  resposta vinda de outro endereço é recusada, e a resposta, limitada a 4 MB,
  é tratada como dado não confiável: só versões no formato esperado são
  aceitas, e o endereço do download é montado a partir do repositório
  oficial. O MediaFlow não baixa nem instala atualizações.
- **Android:** além da tela principal, só o serviço de música é
  exportado (e uma atividade invisível do Media3 que só o Bluetooth do
  sistema pode abrir, por exigir `BLUETOOTH_PRIVILEGED`), porque a sessão de mídia recebe comandos do sistema
  (notificação, tela de bloqueio, Bluetooth); ele aceita só o próprio app
  e controladores que o Android declara confiáveis, e toca só mídias da
  biblioteca, resolvidas pelo identificador (endereços enviados por
  outros apps são ignorados). O `FileProvider` expõe só a pasta de mídias
  e a de diagnóstico, e apenas ao app escolhido pelo usuário ao abrir ou
  compartilhar, com leitura temporária daquele arquivo (no Android 8 e 9,
  também Download/MediaFlow, de onde vêm os arquivos desses aparelhos);
  nunca há `file://` entre apps. Tráfego sem TLS é proibido. Backup e transferência
  entre aparelhos estão desativados. O app não pede acesso a todos os
  arquivos (`MANAGE_EXTERNAL_STORAGE`) nem às fotos, músicas e vídeos do
  aparelho (`READ_MEDIA_*`): a pasta do MediaFlow é gravada pelo MediaStore
  (Android 10+, sem permissão) ou com `WRITE_EXTERNAL_STORAGE` limitada ao
  Android 8 e 9 (`maxSdkVersion="28"`); outra pasta vem do seletor do
  Android, com acesso só àquela pasta. A exportação
  nunca apaga o documento de destino, e a troca de pasta só apaga
  originais com autorização explícita e depois de a cópia ser conferida
  por SHA-256.
- **Trecho:** o recorte só acontece sobre um arquivo já baixado e
  conferido, dentro da área de trabalho da tarefa (computador) ou da área
  interna do app (Android), e só o recorte conferido é publicado. No
  computador, o trecho chega ao worker como argumento validado de novo
  (`Trecho.do_argumento`, só dígitos), e o banco recusa trechos incoerentes
  por restrição própria; as falhas cruzam o IPC só como códigos fixos.
- **Downloads só com destino autorizado (Android):** a decisão fica num
  ponto só da camada de execução, não só na interface. Adicionar, playlist,
  nova tentativa, repetir falhas, o início do serviço e cada tarefa da fila
  conferem se o destino tem o acesso que o Android concede (pasta do
  MediaFlow pelo MediaStore, ou com a permissão de armazenamento no
  Android 8 e 9; pasta escolhida com permissão persistida de leitura e
  escrita), acessível e disponível; a publicação confere de novo. Uma
  preferência do app nunca substitui essa autorização, a área interna do
  app não é destino de downloads e o destino nunca muda sozinho. Sem
  acesso, nenhuma tarefa é criada, nenhuma transferência começa e uma saída
  já conferida fica guardada em `pendentes/` até a pasta voltar. Nenhuma
  permissão é pedida só para produzir uma janela do sistema.

## Limites conhecidos

- Um arquivo apagado ou trocado **fora do MediaFlow** numa pasta escolhida
  pelo usuário é detectado (aparece como indisponível, e a transferência
  entre pastas confere o SHA-256 registrado), mas o app não impede outros
  apps com acesso àquela pasta de mexer nela.
- Um **proxy** configurado no sistema (variáveis `HTTPS_PROXY` etc. no
  computador) é aceito mesmo na rede local; o bloqueio vale para o destino
  das conexões que o próprio MediaFlow abre.
- A resolução DNS em si não é bloqueada: a consulta ao servidor DNS
  configurado acontece normalmente; só a conexão ao IP resolvido é
  conferida.
- Redirecionamentos entre hosts **públicos** não são restringidos às CDNs
  da origem depois do endereço inicial do fluxo.

## Fora do escopo

- Uso do servidor do computador exposto na rede (não suportado).
- Outro programa malicioso rodando com o mesmo usuário do sistema.
- Conteúdo baixado: o MediaFlow não verifica se uma mídia é segura além
  de conferir que é um contêiner de áudio ou vídeo.
