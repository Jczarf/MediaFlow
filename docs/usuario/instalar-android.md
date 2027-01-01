<a href="../../README.md#instalação-e-uso"><picture>
  <source media="(max-width: 600px)" srcset="../assets/marca/faixas/instalacao-e-uso-celular.svg">
  <img src="../assets/marca/faixas/instalacao-e-uso.svg" width="840" alt="Documentação: Instalação e uso. Voltar ao índice">
</picture></a>

# Instalar no Android

APK para Android 8 ou mais recente, com sistema ARM64 ou x86_64.
Veja os [aparelhos testados](compatibilidade.md#android).

[![Página de downloads](../assets/marca/botoes/downloads.svg)](../../README.md#baixar)

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Passo a passo

### 1. Baixe pelo celular

1. Abra a página de downloads no celular e toque em **Android 8 ou mais recente**.
2. Se o navegador mostrar um aviso genérico sobre arquivos APK, confira a origem.
3. Antes de instalar, compare o SHA-256 com o publicado na mesma versão (veja
   [Conferir o arquivo](#conferir-o-arquivo)).

Se houver detecção de ameaça, não prossiga.

### 2. Abra o arquivo

Toque na notificação do download. Se ela sumiu, abra o app **Arquivos** (ou **Meus
Arquivos**, **Gerenciador de arquivos**) e entre em **Download**.

<img src="../assets/capturas/android/instalar/01-arquivo.webp" width="260" alt="App Arquivos, pasta Downloads, com o APK do MediaFlow">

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

<img src="../assets/capturas/android/instalar/02-bloqueio.webp" width="260" alt="Aviso: o Gerenciador de downloads não tem permissão para instalar apps desconhecidos, com o botão Configurações">&nbsp;&nbsp;&nbsp;<img src="../assets/capturas/android/instalar/03-fonte.webp" width="260" alt="Tela Instalar apps desconhecidos, com Permitir desta fonte ligado">

<sub>O aviso de bloqueio e a permissão para a fonte.</sub>

### 4. Instale e abra

Se o Android voltar à pasta, toque de novo no arquivo. Toque em **Instalar** e,
quando aparecer **App instalado**, em **Abrir**.

<img src="../assets/capturas/android/instalar/04-instalar.webp" width="260" alt="Pergunta Quer instalar esse app?, com o botão Instalar">&nbsp;&nbsp;&nbsp;<img src="../assets/capturas/android/instalar/05-instalado.webp" width="260" alt="Mensagem App instalado, com o botão Abrir">

<sub>A confirmação de instalação e o aplicativo instalado.</sub>

Na [primeira abertura](uso.md#primeira-abertura), leia os termos e confira
as permissões do MediaFlow. Os [acessos usados pelo aplicativo](../transparencia/termos-e-privacidade.md#permissões-do-android)
dependem da versão do Android. O APK não declara acesso a contatos,
localização, câmera, microfone ou SMS. Depois, faça a
[primeira consulta](uso.md#primeiro-download).

Ao terminar a instalação, volte à tela do passo 3 e desligue **Permitir desta fonte**.
Você só precisa religar para atualizar.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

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

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Avisos do sistema

O Android pode mostrar avisos sobre a origem do APK ou bloquear a instalação. Confira a
procedência e o SHA-256 e siga as orientações abaixo; se houver detecção de ameaça, não prossiga.

### Se aparecer "desenvolvedor não verificado"

A verificação de desenvolvedores depende do aparelho e do estágio de implantação. Se o Android oferecer o
fluxo avançado, a configuração exige:

- reinício
- confirmação da sua identidade
- uma espera inicial de 24 horas

Ao prosseguir, prefira a autorização temporária de sete dias. Veja o
[passo a passo na Ajuda do Android](https://support.google.com/android/answer/17588095?hl=pt-BR).

> [!CAUTION]
> Se alguém ligar ou mandar mensagem pedindo para você ativar essa opção,
> interrompa o contato. Pode ser um golpe.

### Se o Play Protect avisar

O [Play Protect](https://support.google.com/accounts/answer/2812853?hl=pt-br)
verifica apps de várias fontes e pode pedir uma análise adicional ou bloquear
uma instalação. O MediaFlow não solicita acesso a SMS, leitura de notificações
de outros apps ou serviços de acessibilidade. Isso não dispensa a verificação
de segurança do pacote.

Se ele bloquear como app **nocivo**, não insista:
[avise-nos](https://github.com/Jczarf/MediaFlow/issues/new/choose) com a mensagem.
Mantenha o Play Protect ligado.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Atualizar e desinstalar

### Atualizar

Toque em **Baixar atualização** no aviso do app e instale **por cima**, sem desinstalar.
A biblioteca, a fila e as preferências são mantidas.

### Desinstalar

1. Guarde a biblioteca. A partir da 1.1.0,
   [exporte a biblioteca completa](uso.md#exportar-e-importar-a-biblioteca-completa). Na 1.0.1, salve o
   manifesto em **Configurações → Biblioteca → Backup e recuperação** e guarde as mídias.
2. Segure o ícone e escolha **Desinstalar**.

As mídias em **Download › MediaFlow** permanecem no aparelho.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Se algo der errado

| Mensagem ou situação | O que fazer |
| --- | --- |
| **"App não instalado"** | Confira o espaço livre. Uma assinatura diferente pode impedir a atualização. Antes de remover um APK de teste, confira [como preservar sua biblioteca](#desinstalar). |
| **"Houve um problema ao analisar o pacote"** | Verifique o SHA-256, a versão do Android e se o arquivo foi baixado por completo. |
| **"App não compatível"** | Verifique se o sistema aceita APKs ARM64 ou x86_64 e se atende ao Android 8+. |
| **A opção de permitir está apagada** | Consulte o [guia por marca](#guia-por-marca). Em aparelho gerenciado, consulte o administrador ou responsável. |
| **O botão Instalar não responde** | Feche filtros de tela, bolhas e apps que desenham por cima dos outros. |
| **O arquivo sumiu** | Procure `MediaFlow` no app Arquivos, em **Download**. |
| **Não atualiza** | Confira assinatura, versão, espaço livre e restrições de instalação do aparelho. |

Se os downloads pararem com a tela apagada, veja as
[orientações de bateria](solucao-de-problemas.md#downloads-com-a-tela-apagada).

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Conferir o arquivo

<details>
<summary><strong>Comandos para conferir o SHA-256 e a assinatura</strong></summary>

O APK contém código para `arm64-v8a` e `x86_64` (API 26 ou mais recente). Com as
ferramentas do Android:

```bash
sha256sum -c MediaFlow-1.4.1-android.apk.sha256
apksigner verify --print-certs MediaFlow-1.4.1-android.apk
```

Ajuste os nomes à versão que você baixou e compare com a [impressão digital do certificado](../engenharia/distribuicao.md#integridade-e-assinatura).

</details>

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

**Veja também**

[![Guia de uso: consulta, trechos e biblioteca](../assets/marca/cartoes/uso.svg)](../usuario/uso.md)
[![Solução de problemas: sintomas comuns e relatórios](../assets/marca/cartoes/solucao-de-problemas.svg)](../usuario/solucao-de-problemas.md)
[![Compatibilidade: requisitos e ambientes testados](../assets/marca/cartoes/compatibilidade.svg)](../usuario/compatibilidade.md)
