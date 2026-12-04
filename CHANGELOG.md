# Histórico de mudanças

Cada plataforma tem sua própria versão; veja
[docs/distribuicao.md](docs/distribuicao.md#versionamento).

## Computador 0.8.1 e Android 0.8.1 (20) — primeira versão pública

### Correções desde a 0.8.0, que não foi distribuída

- **Windows:** o MediaFlow não abria na segunda vez. O arquivo do aviso de
  versão nova fazia a pasta de dados ser recusada.
- **Windows:** abrir uma vez "como administrador" não impede mais as aberturas
  seguintes, e os arquivos baixados seguem as permissões da pasta de destino.
- **Windows:** a mensagem de falha ao abrir mostra só a causa.
- Uma queda de energia durante um download podia impedir o MediaFlow de
  abrir. Agora o download aparece como interrompido, pronto para repetir.
- Uma lista de downloads danificada é guardada à parte, com aviso, e o
  MediaFlow abre. Nenhum vídeo ou áudio é apagado.
- A pasta de downloads num disco desconectado não impede mais de abrir: os
  downloads esperam o disco voltar ou outra pasta ser escolhida.
- Conversões longas em computadores lentos não são mais encerradas por falta
  de progresso, nem os downloads depois de o computador dormir.
- Fechar o MediaFlow ou desligar o computador deixa o download como
  interrompido, e não mais como cancelado.
- **Encerrar o MediaFlow** em Configurações: fechar a aba não para o programa.
- Aviso em navegadores antigos demais para a interface.
- **Android:** o download e a conversão seguem com a tela apagada, e o realce
  dos botões de origem respeita os cantos.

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

### Android

- Android 8.0 ou mais recente, `arm64-v8a` e `x86_64`.
- Player de áudio com fila, miniplayer e controles do sistema.
- Links HTTPS diretos e exportação de cópias.
- APK assinado com a chave definitiva. Quem usou um APK de teste precisa
  exportar a biblioteca, desinstalar e instalar esta versão.
