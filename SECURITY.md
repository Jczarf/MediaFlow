<a href="README.md#projeto"><picture>
  <source media="(max-width: 600px)" srcset="docs/assets/marca/faixas/projeto-celular.svg">
  <img src="docs/assets/marca/faixas/projeto.svg" width="840" alt="Documentação: Projeto. Voltar ao índice">
</picture></a>

# Segurança

## Como relatar

> [!IMPORTANT]
> Não abra uma issue pública. Use o
> [relato privado de vulnerabilidades](https://github.com/Jczarf/MediaFlow/security/advisories/new).

Inclua a versão, a plataforma e os passos para reproduzir. Por ser um projeto pessoal,
não há prazo garantido de resposta.

## Versões mantidas

Só a versão publicada mais recente de cada plataforma recebe correções.
Atualize antes de relatar quando possível. O [estado dos pacotes](docs/engenharia/testes.md) fica no registro de homologação.

## O que o MediaFlow protege

- **Acesso local no computador.** O servidor escuta em `127.0.0.1`.
  A interface e os dados privados exigem sessão, por cookie ou token.
  As rotas de integridade, versão e arquivos estáticos ficam disponíveis
  em loopback. Banco, token e registros ficam em pasta restrita ao usuário.
- **Conexões de rede:** só endereços HTTPS das origens aceitas são consultados, e conexões
  a loopback, rede privada e endereços semelhantes são recusadas pelo IP no momento da
  conexão, o que cobre redirecionamentos e DNS rebinding.
- **Acesso a arquivos no Android.** A leitura temporária vale para o
  arquivo compartilhado com o app escolhido. No Android 8 e 9, a pasta
  padrão usa a permissão de gravação em armazenamento compartilhado.
  Nas versões seguintes, o MediaStore ou o seletor de pastas dá o
  acesso necessário para publicar os downloads.
- **Controle da música no Android.** Só o próprio app, o sistema e o Android
  Auto controlam a reprodução. O Android Auto é reconhecido pela assinatura do
  Google e recebe títulos e capas em modo de leitura.
- **Compartilhar no Android.** O app recebe só texto e consulta apenas links das
  origens aceitas.
- **Downloads e arquivos:** nenhum download começa sem um destino autorizado; recortes e
  publicações só usam arquivos já conferidos, e originais só são apagados com autorização,
  depois de a cópia ser conferida por SHA-256. No computador, uma transferência dentro do
  mesmo disco não copia: o arquivo recebe um segundo nome antes de o antigo sair.
- **Backup do computador.** O arquivo exportado traz títulos e endereços da biblioteca,
  sem token, configuração ou caminhos completos. Um backup importado é validado, e os
  arquivos só são reconhecidos dentro da pasta de downloads atual.
- **Aviso de versão nova:** consulta só a API pública do GitHub, sem conta nem
  identificador, pode ser desativado e nunca baixa ou instala nada sozinho.
- **Capas no computador:** as imagens vêm só dos domínios de imagem de cada origem. O
  arquivo precisa ser JPEG, PNG ou WebP e ter até 8 MiB.
- **Termos:** o aceite fica no perfil local, com o texto identificado por hash, e é exigido
  antes de consultas e downloads.

Os mecanismos de cada proteção estão em
[Arquitetura › Segurança](docs/engenharia/arquitetura.md#segurança).

## Limites conhecidos

- Um arquivo apagado ou trocado **fora do MediaFlow** numa pasta escolhida
  pelo usuário é detectado (aparece como indisponível; no Android, a
  transferência entre pastas confere o SHA-256 registrado, e no computador
  a conferência é pelo nome e tamanho), mas o app não impede outros
  apps com acesso àquela pasta de mexer nela.
- Um **proxy** configurado no sistema (variáveis `HTTPS_PROXY` etc. no
  computador) é aceito mesmo na rede local; o bloqueio vale para o destino
  das conexões que o próprio MediaFlow abre.
- A verificação automática de versões pode ocorrer novamente ao reiniciar o
  servidor local no computador ou iniciar outra sessão no Android.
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

---

**Veja também**

[![Termos e privacidade: uso autorizado e dados locais](docs/assets/marca/cartoes/termos.svg)](docs/transparencia/termos-e-privacidade.md)
[![Solução de problemas: sintomas comuns e relatórios](docs/assets/marca/cartoes/solucao-de-problemas.svg)](docs/usuario/solucao-de-problemas.md)
[![Contribuição: relatos e envio de código](docs/assets/marca/cartoes/contribuicao.svg)](CONTRIBUTING.md)
