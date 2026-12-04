# Histórico de mudanças

Cada plataforma tem sua própria versão; veja
[docs/engenharia/distribuicao.md](docs/engenharia/distribuicao.md#versionamento).

## Em desenvolvimento — alterações ainda não publicadas

- Reorganização dos componentes da interface web e Android, preservando os
  contratos e as operações existentes.
- Correção da contagem dos itens restantes em playlists e do diagnóstico das
  tentativas de reinício do supervisor.
- Testes de navegador na CI e consolidação das verificações de integração.
- Análise estática com Ruff e ESLint na CI, sem novas dependências de produção.
- Revisão da documentação e dos comentários do código.
- Verificação automática de atualizações limitada a um intervalo de 24 horas,
  inclusive após falhas; sem registro local do prazo, a consulta automática não começa.

Os instaladores disponíveis continuam sendo os das versões publicadas abaixo.

## Computador 0.8.2 — 2026-12-04

### Linux

- As lojas de programas, como a do Fedora, mostram o MediaFlow com o nome, o
  ícone, a descrição e o botão **Abrir** depois de instalar. Antes aparecia
  "mediaflow", com um ícone genérico e sem **Abrir**.

Windows e Android não mudam: a 0.8.2 do Windows é a 0.8.1 com outro número, e
o Android continua na 0.8.1 (20).

## Computador 0.8.1 e Android 0.8.1 (20) — primeira versão pública

### Nas duas plataformas

- Consulta e download de YouTube (vídeos, Shorts e playlists), Instagram,
  TikTok, Facebook e X, em MP4 (H.264 com AAC) ou MP3 de 320 kbps.
- Recorte de um trecho, feito no próprio dispositivo.
- Playlists com seleção de vídeos, qualidade máxima e repetição só das
  falhas.
- Fila sequencial com progresso, cancelamento e nova tentativa, dividida em
  **Em andamento**, **Na fila**, **Playlists** e **Com problema**.
- Biblioteca com busca, filtros por tipo e origem, ordem, seleção de vários
  itens e **Desfazer** ao excluir.
- Escolha da pasta de downloads, tema claro e escuro.
- Aviso de versão nova, com novidades, adiar e ignorar. Pode ser desativado, e
  nada é instalado sozinho.
- Termos com aceite local, **Sobre**, licenças e relato de problemas pelo
  GitHub. Sem anúncios, contas ou telemetria.

### Computador

- Pacotes para Windows 10 (1809) e 11 x64, e para Linux x86_64 (AppImage,
  RPM e DEB), com todo o motor incluído.
- Player integrado, lista ou grade, e colar ou arrastar um link para
  consultar.
- Erros e falhas em cartões, com o motivo e o próximo passo.
- O download concluído sai da fila sozinho. Um link que falha duas vezes
  oferece a remoção e, na terceira em 24 horas, sai sozinho. Falhas de
  internet, de limite temporário da origem, de disco ou do próprio programa
  não contam.
- Uma versão anterior que tenha ficado aberta é encerrada ao abrir a nova.
- **Encerrar o MediaFlow**, em Configurações e, no Windows, no ícone perto do
  relógio. Fechar o navegador não para o programa.
- Abre mesmo depois de uma queda de energia, com a lista de downloads
  danificada ou com o disco da pasta de downloads desconectado, e explica o que
  houve. Um download cortado aparece como **Interrompido**, pronto para repetir.
- Aviso em navegadores antigos demais para a interface.

### Android

- Android 8.0 ou mais recente, `arm64-v8a` e `x86_64`.
- Player de áudio com fila, miniplayer e controles do sistema.
- Links HTTPS diretos e exportação de cópias.
- Downloads e conversões continuam com a tela apagada e com o app em segundo
  plano.
- Quem usou um APK de teste precisa exportar a biblioteca, desinstalar e
  instalar esta versão: a assinatura é outra.
