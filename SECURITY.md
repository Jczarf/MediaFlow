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

<p align="center"><picture><source media="(max-width: 600px)" srcset="docs/assets/marca/faixas/divisor-celular.svg"><img src="docs/assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Versões mantidas

Só a versão publicada mais recente de cada plataforma recebe correções.
Atualize antes de relatar quando possível. O [estado dos pacotes](docs/engenharia/testes.md) fica no registro de homologação.

<p align="center"><picture><source media="(max-width: 600px)" srcset="docs/assets/marca/faixas/divisor-celular.svg"><img src="docs/assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## O que o MediaFlow protege

### Nos dois aplicativos

- **Conexões de rede.** Só endereços HTTPS das origens aceitas são consultados. Conexões a loopback,
  rede privada e endereços semelhantes são recusadas pelo IP no momento da conexão, o que cobre
  redirecionamentos e DNS rebinding.
- **Downloads.** Nenhum começa sem um destino autorizado. Recortes e publicações só usam arquivos já
  conferidos.
- **Originais.** Só são apagados com autorização, depois de a cópia ser conferida por SHA-256.
- **Aviso de versão nova.** Consulta só a API pública do GitHub, sem conta nem identificador. Pode ser
  desativado e nunca baixa ou instala nada sozinho.
- **Termos.** O aceite fica no perfil local, com o texto identificado por hash, e é exigido antes de
  consultas e downloads.

### No computador

- **Acesso local.** O servidor escuta em `127.0.0.1`. A interface e os dados privados exigem sessão, por
  cookie ou token. As rotas de integridade, versão e arquivos estáticos ficam disponíveis em loopback.
- **Dados.** Banco, token e registros ficam em pasta restrita ao usuário.
- **Transferência no mesmo disco.** Não copia. O arquivo recebe um segundo nome antes de o antigo sair.
- **Backup.** O arquivo exportado traz títulos e endereços da biblioteca, sem token, configuração ou
  caminhos completos. Um backup importado é validado, e os arquivos só são reconhecidos dentro da pasta
  de downloads atual.
- **Capas.** As imagens vêm só dos domínios de imagem de cada origem. O arquivo precisa ser JPEG, PNG ou
  WebP e ter até 8 MiB.

### No Android

- **Arquivos.** A leitura temporária vale para o arquivo compartilhado com o app escolhido.
- **Pasta de downloads.** No Android 8 e 9, a pasta padrão usa a permissão de gravação em armazenamento
  compartilhado. Nas versões seguintes, o MediaStore ou o seletor de pastas dá o acesso necessário para
  publicar os downloads.
- **Controle da música.** Só o próprio app, o sistema e o Android Auto controlam a reprodução. O Android
  Auto é reconhecido pela assinatura do Google e recebe títulos e capas em modo de leitura.
- **Compartilhar.** O app recebe só texto e consulta apenas links das origens aceitas.

Os mecanismos de cada proteção estão em
[Arquitetura › Segurança](docs/engenharia/arquitetura.md#segurança).

<p align="center"><picture><source media="(max-width: 600px)" srcset="docs/assets/marca/faixas/divisor-celular.svg"><img src="docs/assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Limites conhecidos

- Um arquivo apagado ou trocado **fora do MediaFlow** numa pasta escolhida pelo usuário é detectado e
  aparece como indisponível. O app não impede outros apps com acesso àquela pasta de mexer nela.
  - No Android, a transferência entre pastas confere o SHA-256 registrado.
  - No computador, a conferência é pelo nome e tamanho.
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

<p align="center"><picture><source media="(max-width: 600px)" srcset="docs/assets/marca/faixas/divisor-celular.svg"><img src="docs/assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Fora do escopo

- Uso do servidor do computador exposto na rede (não suportado).
- Outro programa malicioso rodando com o mesmo usuário do sistema.
- Conteúdo baixado: o MediaFlow não verifica se uma mídia é segura além
  de conferir que é um contêiner de áudio ou vídeo.

<p align="center"><picture><source media="(max-width: 600px)" srcset="docs/assets/marca/faixas/divisor-celular.svg"><img src="docs/assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

**Veja também**

[![Termos e privacidade: uso autorizado e dados locais](docs/assets/marca/cartoes/termos.svg)](docs/transparencia/termos-e-privacidade.md)
[![Solução de problemas: sintomas comuns e relatórios](docs/assets/marca/cartoes/solucao-de-problemas.svg)](docs/usuario/solucao-de-problemas.md)
[![Contribuição: relatos e envio de código](docs/assets/marca/cartoes/contribuicao.svg)](CONTRIBUTING.md)
