<sub>[Documentação](docs/README.md) › Projeto</sub>

# Segurança

Como relatar uma vulnerabilidade, o que o MediaFlow protege e os limites conhecidos.

## Como relatar

> [!IMPORTANT]
> Não abra uma issue pública. Use o
> [relato privado de vulnerabilidades](https://github.com/Jczarf/MediaFlow/security/advisories/new).

Inclua a versão, a plataforma e os passos para reproduzir. Por ser um projeto pessoal,
não há prazo garantido de resposta.

## Versões mantidas

Só a versão publicada mais recente de cada plataforma recebe correções.
O candidato 1.0.1 ainda está em validação. Atualize antes de relatar, quando possível.

> [!NOTE]
> As versões 0.8.1 e 0.8.2 do computador e 0.8.1 do Android podiam repetir a verificação
> de versão nova seis horas depois de uma falha. Nas versões atuais, o intervalo é de 24
> horas, inclusive após falhas. Para evitar verificações automáticas nas versões antigas,
> desative o aviso em Configurações.

## O que o MediaFlow protege

- **Acesso local (computador):** o servidor escuta só em `127.0.0.1`, recusa hosts e
  origens externos e exige o token de sessão do usuário que iniciou o programa. Banco,
  token e registros ficam em pasta restrita ao usuário.
- **Conexões de rede:** só endereços HTTPS das origens aceitas são consultados, e conexões
  a loopback, rede privada e endereços semelhantes são recusadas pelo IP no momento da
  conexão, o que cobre redirecionamentos e DNS rebinding.
- **Android:** só a tela principal e o serviço de música são exportados (além de uma
  atividade do Media3 restrita ao Bluetooth do sistema); arquivos são compartilhados apenas
  com o app escolhido, sem `file://`, e o app não pede acesso a todos os arquivos nem às
  fotos e vídeos do aparelho.
- **Downloads e arquivos:** nenhum download começa sem um destino autorizado; recortes e
  publicações só usam arquivos já conferidos, e originais só são apagados com autorização,
  depois de a cópia ser conferida por SHA-256.
- **Aviso de versão nova:** consulta só a API pública do GitHub, sem conta nem
  identificador, pode ser desativado e nunca baixa ou instala nada sozinho.
- **Termos:** o aceite fica no perfil local, com o texto identificado por hash, e é exigido
  antes de consultas e downloads.

Os mecanismos de cada proteção estão em
[Arquitetura › Segurança](docs/engenharia/arquitetura.md#segurança).

## Limites conhecidos

- Um arquivo apagado ou trocado **fora do MediaFlow** numa pasta escolhida
  pelo usuário é detectado (aparece como indisponível, e a transferência
  entre pastas confere o SHA-256 registrado), mas o app não impede outros
  apps com acesso àquela pasta de mexer nela.
- Um **proxy** configurado no sistema (variáveis `HTTPS_PROXY` etc. no
  computador) é aceito mesmo na rede local; o bloqueio vale para o destino
  das conexões que o próprio MediaFlow abre.
- O intervalo de verificação de versões depende do relógio e do registro
  local. A alteração do relógio para trás, a remoção ou a corrupção do
  registro podem antecipar uma consulta.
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
