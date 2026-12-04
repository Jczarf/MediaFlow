# Histórico de mudanças

Cada plataforma tem sua própria versão; veja
[Versionamento e distribuição](docs/engenharia/distribuicao.md#versionamento).

## Em desenvolvimento — alterações ainda não publicadas

### Correções

- Contagem de itens restantes em playlists.
- Preparação e substituição dos componentes Windows sem sobrepor o runtime
  anterior, com recuperação de falhas de troca e preservação da cópia anterior.
- Recibos transacionais de criação de downloads e playlists no computador;
  reenvio de uma solicitação sem confirmação reutiliza a mesma identidade.
- Verificação de mídias inteiras já baixadas, sem confundir recortes com
  arquivos completos. Proteção de operações de grupo durante atualização da fila.
- Indicação de fila desatualizada e bloqueio de alterações até reconectar.
- Seleção da biblioteca restrita ao contexto exibido; confirmação de
  exclusões coletivas, proteção durante buscas e indicação de arquivos
  indisponíveis no computador.
- Registro do próximo intervalo de reinício do supervisor.
- Verificação automática de atualizações: intervalo mínimo de 24 horas,
  inclusive após falhas; a consulta automática exige o registro local do horário.

### Manutenção

- Separação dos componentes da interface web e Android.
- Testes de navegador, Ruff e ESLint na CI.
- Revisão da documentação, dos comentários e dos guias de instalação e uso.

- Identificação automática da origem, cancelamento explícito de consultas e
  reaproveitamento do resultado para outros formatos.
- Avisos de exclusão independentes: outra ação não encerra antecipadamente
  o prazo de desfazer.
- Progresso de playlists pela quantidade de itens concluídos e mensagens
  com resultado de cancelamento e repetição no computador.

- Player desktop não modal, com minimização, encerramento explícito,
  troca de mídia e nova tentativa após erro de reprodução.
- Aviso automático de versão não bloqueante, verificação manual disponível
  mesmo com uma versão conhecida e indicação de instalação não confirmada
  após abrir o link do pacote.

Os instaladores disponíveis continuam sendo os das versões publicadas abaixo.

## Computador 0.8.2 — 2026-12-04

### Linux

- As lojas de programas, como a do Fedora, mostram o MediaFlow com o nome, o
  ícone, a descrição e o botão **Abrir** depois de instalar. Antes aparecia
  "mediaflow", com um ícone genérico e sem **Abrir**.

O pacote Windows acompanha a versão 0.8.2, sem mudança funcional específica.
O Android permanece na 0.8.1 (20).

## Computador 0.8.1 e Android 0.8.1 (20) — 2026-12-04

Primeiras releases públicas no GitHub.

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
- Ao abrir uma versão nova, o lançador tenta encerrar a anterior se não houver download ativo.
- **Encerrar o MediaFlow**, em Configurações e, no Windows, no ícone perto do
  relógio. Fechar o navegador não para o programa.
- Tratamento de interrupções, registros danificados e destino desconectado,
  com avisos e possibilidade de nova tentativa.
- Aviso em navegadores antigos demais para a interface.

### Android

- Android 8.0 ou mais recente, `arm64-v8a` e `x86_64`.
- Player de áudio com fila, miniplayer e controles do sistema.
- Links HTTPS diretos e exportação de cópias.
- Serviço de downloads em primeiro plano, inclusive com tela apagada,
  sujeito às restrições do Android.
- APKs de teste com outra assinatura não são atualizados pelo APK oficial.
  Exporte os arquivos que deseja manter antes de desinstalar.
