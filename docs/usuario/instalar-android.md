<sub>[Documentação](../README.md) › Instalação</sub>

# Instalar no Android

APK para Android 8 ou mais recente, com sistema ARM64 ou x86_64.

<img src="../assets/ilustracoes/android-passos.svg" width="860" alt="Quatro passos: baixar, permitir a fonte, instalar e abrir">

<sub>Ilustração: os nomes mudam um pouco em cada marca e versão. As capturas abaixo são do Android 15.</sub>

## Antes de começar

- Android 8 ou mais recente, com sistema de 64 bits (ARM64 ou x86_64).
- O APK é distribuído pelo GitHub, fora de uma loja: a instalação pode pedir autorização
  para o aplicativo que abre o arquivo. Os nomes dos menus variam por fabricante.
- Os aparelhos testados estão em [Compatibilidade](compatibilidade.md#android).

[![Página de downloads](../assets/marca/botoes/downloads.svg)](../../README.md#baixar)

## Passo a passo

### 1. Baixe pelo celular

Abra a página de downloads no celular e toque em **Android**. Se o navegador mostrar um
aviso genérico sobre arquivos APK, confira a origem. Antes de instalar, compare o SHA-256
com o publicado na mesma versão (veja [Conferir o arquivo](#conferir-o-arquivo)). Se houver
detecção de ameaça, não prossiga.

### 2. Abra o arquivo

Toque na notificação do download. Se ela sumiu, abra o app **Arquivos** (ou **Meus
Arquivos**, **Gerenciador de arquivos**) e entre em **Download**.

<img src="../assets/capturas/android/instalar/01-arquivo.webp" width="260" alt="App Arquivos, pasta Downloads, com o APK do MediaFlow (captura da versão 1.0.0)">

<sub>O APK na pasta Download.</sub>

### 3. Permita a instalação

Na primeira vez, o Android diz que o app que abriu o arquivo não pode instalar
apps. O nome muda conforme o caminho: o navegador, **Arquivos** ou
**Gerenciador de downloads**.

1. Toque em **Configurações** no aviso.
2. Ligue **Permitir desta fonte**.
3. Volte.

O Android já abre a tela certa. Se não abrir, veja o
[guia por marca](#guia-por-marca).

<img src="../assets/capturas/android/instalar/02-bloqueio.webp" width="260" alt="Aviso: o Gerenciador de downloads não tem permissão para instalar apps desconhecidos, com o botão Configurações">&nbsp;&nbsp;&nbsp;<img src="../assets/capturas/android/instalar/03-fonte.webp" width="260" alt="Tela de instalação de apps desconhecidos, com a confirmação de instalação">

<sub>O aviso de bloqueio e a permissão para a fonte.</sub>

### 4. Instale e abra

Se o Android voltar à pasta, toque de novo no arquivo. Toque em **Instalar** e,
quando aparecer **App instalado**, em **Abrir**.

<img src="../assets/capturas/android/instalar/04-instalar.webp" width="260" alt="Pergunta Quer instalar esse app?, com o botão Instalar">&nbsp;&nbsp;&nbsp;<img src="../assets/capturas/android/instalar/05-instalado.webp" width="260" alt="Mensagem App instalado, com o botão Abrir">

<sub>A confirmação de instalação e o aplicativo instalado.</sub>

Na primeira abertura, marque a caixa dos termos e toque em **Aceitar e
continuar**; na apresentação, toque em **Continuar**. O Android pode perguntar
sobre notificações (opcional, do 13 em diante) ou armazenamento (só no 8 e no 9).

> [!TIP]
> Depois de instalar, volte à tela do passo 3 e desligue **Permitir desta fonte**.
> Você só precisa religar para atualizar.

## Guia por marca

Use o aviso do passo 3 para abrir a configuração correta. Se ele não aparecer,
procure **instalar apps desconhecidos** nas Configurações e selecione o
aplicativo que abriu o APK (navegador ou gerenciador de arquivos).

| Fabricante | Orientação |
| --- | --- |
| Samsung (Galaxy) | O [Bloqueador automático](https://www.samsung.com/us/support/answer/ANS10003636/) pode impedir instalações e atualizações externas. Consulte Segurança e privacidade. A Samsung recomenda mantê-lo ativo. |
| Motorola | O [guia oficial](https://help.motorola.com/hc/7176/16/na/pt-br/CGd0e265.html) descreve o download pelo navegador e a instalação de outras fontes. |
| Huawei | O [suporte oficial](https://consumer.huawei.com/en/support/content/en-us00696141/) indica Segurança → Mais configurações → Instalar apps de fontes externas, conforme o sistema. |
| Pixel, Xiaomi, Redmi, POCO, realme, OPPO, OnePlus, vivo, HONOR, Nokia e demais marcas | Siga o aviso de instalação ou use a busca das Configurações. Os caminhos específicos não foram homologados. |

Os documentos oficiais foram conferidos em 4 de dezembro de 2026. São
orientações de sistema, não testes do MediaFlow em aparelhos físicos. Não
altere uma política de segurança imposta por administrador ou responsável.

## Avisos do sistema

O Android pode mostrar avisos sobre a origem do APK ou bloquear a instalação. Confira a
procedência e o SHA-256 e siga as orientações abaixo; se houver detecção de ameaça, não prossiga.

### Se aparecer "desenvolvedor não verificado"

Em 30 de setembro de 2026, a verificação de desenvolvedores passou a valer
para instalações de lojas participantes no Brasil, na Indonésia, em
Singapura e na Tailândia, em dispositivos Android certificados.
O Google [anunciou em 19 de novembro](https://developer.android.com/blog/posts/android-developer-verification-2027?hl=en)
a expansão mundial a partir de janeiro de 2027, com inclusão gradual das
demais fontes de instalação. O APK do MediaFlow é distribuído diretamente
pelo GitHub; o comportamento pode mudar conforme a implantação.

Se o seu celular já mostrar esse bloqueio, o próprio Android oferece o
[fluxo avançado](https://support.google.com/android/answer/17588095?hl=pt-BR):

<img src="../assets/ilustracoes/android-24h.svg" width="860" alt="Seis etapas: ligar as opções do desenvolvedor, permitir apps não verificados, reiniciar e confirmar, esperar 24 horas, escolher o prazo e instalar mesmo assim">

1. Em **Configurações → Sobre o telefone**, toque sete vezes em **Número da
   versão**. Isso liga as opções do desenvolvedor.
2. Abra **Configurações → Sistema → Opções do desenvolvedor** e toque em
   **Permitir apps de desenvolvedores não verificados**.
3. Siga as instruções. O celular reinicia e pede sua senha ou biometria.
4. **Espere 24 horas.** O atraso faz parte da configuração inicial de segurança.
5. Volte à mesma tela. Se decidir prosseguir, prefira o prazo limitado de **sete dias**.
6. Abra o APK e toque em **Instalar mesmo assim**.

> [!NOTE]
> O fluxo depende do aparelho certificado e da implantação do serviço do Google.
> O requisito do MediaFlow continua sendo Android 8+ de 64 bits. Se a permissão
> vencer, novas instalações podem exigir nova autorização.

> [!CAUTION]
> Se alguém ligou ou mandou mensagem pedindo para você ativar isso, pare: é
> provável que seja um golpe.

### Se o Play Protect avisar

O [Play Protect](https://support.google.com/accounts/answer/2812853?hl=pt-br)
verifica apps de várias fontes e pode pedir uma análise adicional ou bloquear
uma instalação. O MediaFlow não solicita acesso a SMS, leitura de notificações
de outros apps ou serviços de acessibilidade. Isso não dispensa a verificação
de segurança do pacote.

Se ele bloquear como app **nocivo**, não insista:
[avise-nos](https://github.com/Jczarf/MediaFlow/issues/new/choose) com a mensagem.
Mantenha o Play Protect ligado.

## Atualizar e desinstalar

### Atualizar

Toque em **Baixar atualização** no aviso do app e instale **por cima**, sem desinstalar.
A biblioteca, a fila e as preferências continuam.

### Desinstalar

Segure o ícone e escolha **Desinstalar**. A biblioteca do aplicativo é apagada; os arquivos
em **Download › MediaFlow** ficam no aparelho.

## Se algo der errado

| Mensagem ou situação | O que fazer |
| --- | --- |
| **"App não instalado"** | Confira o espaço livre. Uma assinatura diferente pode impedir a atualização. Antes de desinstalar uma versão de teste, exporte seus arquivos e considere a perda de registros locais. |
| **"Houve um problema ao analisar o pacote"** | Verifique o SHA-256, a versão do Android e se o arquivo foi baixado por completo. |
| **"App não compatível"** | Verifique se o sistema aceita APKs ARM64 ou x86_64 e se atende ao Android 8+. |
| **A opção de permitir está apagada** | Consulte o [guia por marca](#guia-por-marca). Em aparelho gerenciado, consulte o administrador ou responsável. |
| **O botão Instalar não responde** | Feche filtros de tela, bolhas e apps que desenham por cima dos outros. |
| **O arquivo sumiu** | Procure `MediaFlow` no app Arquivos, em **Download**. |
| **Não atualiza** | Confira assinatura, versão, espaço livre e restrições de instalação do aparelho. |

<details>
<summary><strong>Os downloads param quando saio do app</strong></summary>

O serviço de fila foi projetado para funcionar com a tela apagada, sujeito aos limites do sistema ([detalhes](segundo-plano.md#no-android)).
Alguns fabricantes encerram apps em segundo plano para economizar bateria. Procure
**bateria** nas Configurações e libere o MediaFlow:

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

## O que o app pode acessar

| Permissão | Para quê |
| --- | --- |
| Internet | Consultar e baixar mídias |
| Serviço em primeiro plano | Continuar baixando e tocando música com o app em segundo plano |
| Manter o aparelho ativo | Não interromper os downloads e a música com a tela desligada |
| Notificações (Android 13 ou mais recente) | Mostrar o progresso; é opcional |
| Armazenamento (só Android 8 e 9) | Gravar em Download › MediaFlow |
| Uma pasta escolhida por você | Só se você trocar a pasta de downloads |

O app **não** solicita contatos, localização, câmera, microfone, SMS ou
acessibilidade. No Android 8 e 9, a permissão de armazenamento é mais ampla;
nas versões recentes, não solicita acesso geral à biblioteca de fotos. Em **Configurações → Permissões e acessos** você vê o
estado de cada uma.

## Conferir o arquivo

<details>
<summary><strong>Comandos para conferir o SHA-256 e a assinatura</strong></summary>

O APK contém código para `arm64-v8a` e `x86_64` (API 26 ou mais recente). Com as
ferramentas do Android:

```bash
sha256sum -c MediaFlow-1.0.1-android.apk.sha256
apksigner verify --print-certs MediaFlow-1.0.1-android.apk
```

Compare com a [impressão digital do certificado](../engenharia/distribuicao.md#integridade-e-assinatura).

</details>

**Próximo passo:** o [guia de uso](uso.md) mostra a primeira consulta e o primeiro download.
