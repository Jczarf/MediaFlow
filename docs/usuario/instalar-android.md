<div align="center">

# Instalar no Android

Celulares e tablets com Android 8 ou mais recente

<img src="../assets/ilustracoes/android-passos.svg" width="860" alt="Quatro passos: baixar, permitir a fonte, instalar e abrir">

<sub>Ilustração: os nomes mudam um pouco em cada marca e versão. As capturas abaixo
são do Android 15.</sub>

[Passo a passo](#passo-a-passo) ·
[Guia por marca](#guia-por-marca) ·
[Desenvolvedor não verificado](#se-aparecer-desenvolvedor-não-verificado) ·
[Play Protect](#se-o-play-protect-avisar) ·
[Deu errado?](#se-algo-der-errado) ·
[Atualizar](#atualizar-e-desinstalar)

</div>

> **Essencial:** baixe o APK pelo celular, permita que o app onde ele abriu
> instale apps e toque em **Instalar**. Os nomes mudam de uma marca para outra:
> o [guia por marca](#guia-por-marca) mostra cada um.

## Passo a passo

### 1. Baixe pelo celular

Toque em [**baixar o MediaFlow para Android**](../../README.md#baixar).
Se o navegador mostrar um aviso genérico sobre arquivos APK, confira a origem. Antes de instalar, compare o SHA-256 com o publicado na mesma release (veja a seção de assinatura abaixo). Se houver detecção de ameaça, não prossiga.

### 2. Abra o arquivo

Toque na notificação do download. Se ela sumiu, abra o app **Arquivos** (ou **Meus
Arquivos**, **Gerenciador de arquivos**) e entre em **Download**.

<p align="center">
<img src="../assets/capturas/android/instalar/01-arquivo.webp" width="260" alt="App Arquivos, pasta Downloads, com o arquivo MediaFlow-0.8.1-android.apk">
</p>

### 3. Permita a instalação

Na primeira vez, o Android diz que o app que abriu o arquivo não pode instalar
apps. O nome muda conforme o caminho: o navegador, **Arquivos** ou
**Gerenciador de downloads**.

1. Toque em **Configurações** no aviso.
2. Ligue **Permitir desta fonte**.
3. Volte.

O Android já abre a tela certa. Se não abrir, veja o
[guia por marca](#guia-por-marca).

<p align="center">
<img src="../assets/capturas/android/instalar/02-bloqueio.webp" width="260" alt="Aviso: o Gerenciador de downloads não tem permissão para instalar apps desconhecidos, com o botão Configurações">
<img src="../assets/capturas/android/instalar/03-fonte.webp" width="260" alt="Tela Instalar apps desconhecidos com Permitir desta fonte ligado">
</p>

### 4. Instale e abra

Se o Android voltar à pasta, toque de novo no arquivo. Toque em **Instalar** e,
quando aparecer **App instalado**, em **Abrir**.

<p align="center">
<img src="../assets/capturas/android/instalar/04-instalar.webp" width="260" alt="Pergunta Quer instalar esse app?, com o botão Instalar">
<img src="../assets/capturas/android/instalar/05-instalado.webp" width="260" alt="Mensagem App instalado, com o botão Abrir">
</p>

Na primeira abertura, marque a caixa dos termos e toque em **Aceitar e
continuar**; na apresentação, toque em **Continuar**. O Android pode perguntar
sobre notificações (opcional, do 13 em diante) ou armazenamento (só no 8 e no 9).

> [!TIP]
> Depois de instalar, volte à tela do passo 3 e desligue **Permitir desta fonte**.
> Você só precisa religar para atualizar.

## Guia por marca

O aviso do passo 3 quase sempre leva direto à opção. Use esta parte se o aviso não
aparecer ou a tela não abrir. **Não achou?** Abra as Configurações, toque na lupa
e procure **instalar apps desconhecidos** ou **fontes desconhecidas**: funciona em
quase todas as marcas.

| Símbolo | De onde veio o caminho |
| :---: | --- |
| ✅ | Página do próprio fabricante |
| 🔎 | Guia de terceiros; a versão citada pode ser mais antiga que a sua |
| ❔ | Não confirmado; use a busca das Configurações |

<sub>Consulta em dezembro de 2026. Os caminhos não foram testados em cada aparelho.</sub>

<details>
<summary><strong>Samsung (Galaxy)</strong>, atenção ao bloqueador automático</summary>

Galaxy que saíram de fábrica com One UI 6.1.1 ou mais recente vêm com o **Auto
Blocker** ligado ([Samsung](https://www.samsung.com/us/support/answer/ANS10003636)).
Com ele, a opção **Instalar apps desconhecidos** fica apagada e nada fora da Galaxy
Store e da Play Store é instalado **nem atualizado**.

1. Abra **Configurações → Segurança e privacidade**.
2. Toque em **Auto Blocker** (em português, o nome costuma ser **Bloqueador
   automático**) e desligue.
3. Volte ao arquivo e siga o passo 3 acima. Se o aviso não abrir a tela, procure
   **Instalar apps desconhecidos** nas Configurações e escolha o navegador.
4. Instale e **ligue o bloqueador de novo**. Nas atualizações, repita.

✅ Auto Blocker · ❔ nome em português

</details>

<details>
<summary><strong>Motorola</strong></summary>

Baixe pelo Chrome, toque em **OK** se aparecer um aviso e depois na notificação do
download ([Motorola](https://help.motorola.com/hc/7176/16/na/pt-br/CGd0e265.html)).

Para achar a permissão: **Configurar → Apps e notificações → Avançado → Acesso
especial a apps → Instalar apps desconhecidos → navegador → Permitir desta fonte**.
Em versões recentes, **Apps e notificações** pode aparecer como **Apps**.

✅ download · 🔎 caminho da permissão
([Tecnoblog](https://tecnoblog.net/responde/como-permitir-a-instalacao-de-apps-de-fontes-desconhecidas-no-android/))

</details>

<details>
<summary><strong>Xiaomi, Redmi e POCO</strong></summary>

Siga o aviso do passo 3 e ligue **Permitir desta fonte**. No HyperOS, a instalação
pode pedir ainda a permissão para desenvolvedores não verificados:

1. **Configurações → Sobre o telefone**: toque várias vezes na versão do sistema.
2. Volte e abra **Configurações adicionais → Opções do desenvolvedor**.
3. Ative os **apps de desenvolvedores não verificados** e siga as instruções, com
   reinício e espera de 24 horas.

Se o celular perguntar se alguém pediu para você fazer isso, responda com
sinceridade: é uma proteção contra golpes.

🔎 [Mundo Xiaomi](https://www.mundoxiaomi.com/moviles/como-puedo-instalar-apps-desarrolladores-no-verificados-archivos-appk-externos-hyperos-regla-24-horas)

</details>

<details>
<summary><strong>Google Pixel</strong> e Android sem modificações</summary>

**Configurações → Apps → Acesso especial a apps → Instalar apps desconhecidos →
navegador → Permitir desta fonte**. Se aparecer o aviso de desenvolvedor não
verificado, veja [esta parte](#se-aparecer-desenvolvedor-não-verificado).

❔ o nome dos menus pode variar com a versão

</details>

<details>
<summary><strong>realme</strong></summary>

- **realme UI 5 e 6:** Configurações → Segurança e privacidade → Mais segurança e
  privacidade → Fontes de instalação.
- **Edições R, Go, S e T:** Configurações → Apps → Acesso especial a apps →
  Instalar apps desconhecidos.

✅ [realme](https://www.realme.com/in/support/kw/doc/2042391), traduzido do inglês

</details>

<details>
<summary><strong>OPPO e OnePlus</strong></summary>

- **OPPO (ColorOS):** Configurações → Segurança → Instalação de fontes
  desconhecidas → navegador.
- **OnePlus (OxygenOS):** Configurações → Apps e notificações → Acesso especial a
  apps → Instalar apps desconhecidos → navegador → Permitir desta fonte.

🔎 [OPPO](https://www.techbone.net/oppo/smartphone/install-unknown-apps) e
[OnePlus](https://www.techbone.net/oneplus/smartphone/install-unknown-apps), em
versões antigas do sistema

</details>

<details>
<summary><strong>Huawei</strong></summary>

**Configurações → Segurança → Mais configurações → Instalar apps de fontes externas
→ navegador → Permitir**. Aparelhos sem os serviços do Google não têm a
verificação de desenvolvedor do Google.

🔎 [Suporte oficial Huawei](https://consumer.huawei.com/en/support/content/en-us00696141/)

</details>

<details>
<summary><strong>Nokia</strong></summary>

**Configurações → Apps e notificações → Avançado → Acesso especial a apps →
Instalar apps desconhecidos → navegador → Permitir desta fonte**.

🔎 [Verizon](https://www.verizon.com/support/knowledge-base-224669/)

</details>

<details>
<summary><strong>vivo, HONOR, ASUS, Infinix, TECNO, Positivo, Multilaser e outras</strong></summary>

Não achamos um caminho confirmado. Siga o aviso do passo 3 ou procure **instalar
apps desconhecidos** na lupa das Configurações.

Conseguiu? [Conte o modelo e o caminho](https://github.com/Jczarf/MediaFlow/issues/new/choose)
para entrar neste guia.

❔ não confirmado

</details>

## Se aparecer "desenvolvedor não verificado"

O Google está exigindo que desenvolvedores se identifiquem. Desde 30 de setembro de
2026, a regra vale no Brasil, na Indonésia, em Singapura e na Tailândia para apps
de [lojas participantes](https://developer.android.com/developer-verification). O
MediaFlow é baixado direto do GitHub; para esse caso, o Google diz que a regra
[ainda não se aplica](https://developer.android.com/developer-verification/guides/faq.md.txt),
com ampliação prevista para 2027.

Se o seu celular já mostrar esse bloqueio, o próprio Android oferece o
[fluxo avançado](https://support.google.com/android/answer/17588095?hl=pt-BR):

<img src="../assets/ilustracoes/android-24h.svg" width="900" alt="Seis etapas: ligar as opções do desenvolvedor, permitir apps não verificados, reiniciar e confirmar, esperar 24 horas, escolher o prazo e instalar mesmo assim">

1. Em **Configurações → Sobre o telefone**, toque sete vezes em **Número da
   versão**. Isso liga as opções do desenvolvedor.
2. Abra **Configurações → Sistema → Opções do desenvolvedor** e toque em
   **Permitir apps de desenvolvedores não verificados**.
3. Siga as instruções. O celular reinicia e pede sua senha ou biometria.
4. **Espere 24 horas.** É uma proteção contra golpes, e acontece uma vez só.
5. Volte à mesma tela e escolha **sete dias** ou **indefinidamente**.
6. Abra o APK e toque em **Instalar mesmo assim**.

> [!NOTE]
> Vale para aparelhos com serviços do Google e Android 8 ou mais recente. Se a
> permissão vencer, o MediaFlow continua funcionando, mas as **atualizações** só
> instalam depois de ligar de novo.

> [!CAUTION]
> Se alguém ligou ou mandou mensagem pedindo para você ativar isso, pare: é
> provável que seja um golpe.

## Se o Play Protect avisar

O Play Protect verifica apps de fora da loja. Ele pode pedir para **enviar o app
para análise**: pode aceitar. O [bloqueio](https://support.google.com/accounts/answer/2812853?hl=pt-br)
mira apps não verificados que pedem permissões sensíveis, como SMS, leitura de
notificações ou acessibilidade. O MediaFlow não pede nenhuma delas.

Se ele bloquear como app **nocivo**, não insista:
[avise-nos](https://github.com/Jczarf/MediaFlow/issues/new/choose) com a mensagem.
Mantenha o Play Protect ligado.

## Se algo der errado

| Mensagem ou situação | O que fazer |
| --- | --- |
| **"App não instalado"** | Confira o espaço livre. Se havia um APK de teste do MediaFlow, exporte a biblioteca e desinstale-o antes: a assinatura é outra. |
| **"Houve um problema ao analisar o pacote"** | O download ficou incompleto, ou o Android é anterior ao 8. Baixe de novo. |
| **"App não compatível"** | O aparelho é de 32 bits. O MediaFlow precisa de um processador de 64 bits. |
| **A opção de permitir está apagada** | Em Samsung, desligue o [bloqueador automático](#guia-por-marca). Em celular da empresa ou de criança, o administrador ou responsável pode ter bloqueado. |
| **O botão Instalar não responde** | Feche filtros de tela, bolhas e apps que desenham por cima dos outros. |
| **O arquivo sumiu** | Procure `MediaFlow` no app Arquivos, em **Download**. |
| **Não atualiza** | Samsung: bloqueador automático. Outros: permissão do fluxo avançado vencida. |

<details>
<summary><strong>Os downloads param quando saio do app</strong></summary>

O MediaFlow continua baixando com a tela apagada ([detalhes](segundo-plano.md#no-android)).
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

## Atualizar e desinstalar

| Quero | Como fazer | O que acontece com meus arquivos |
| --- | --- | --- |
| Atualizar | Toque em **Baixar atualização** no aviso do app e instale **por cima** | Continuam, com a biblioteca, a fila e as preferências |
| Desinstalar | Segure o ícone e escolha **Desinstalar** | A biblioteca some; os arquivos em **Download › MediaFlow** ficam |

## O que o app pode acessar

| Permissão | Para quê |
| --- | --- |
| Internet | Consultar e baixar mídias |
| Serviço em primeiro plano | Continuar baixando e tocando música com o app em segundo plano |
| Manter o aparelho ativo | Não interromper os downloads e a música com a tela desligada |
| Notificações (Android 13 ou mais recente) | Mostrar o progresso; é opcional |
| Armazenamento (só Android 8 e 9) | Gravar em Download › MediaFlow |
| Uma pasta escolhida por você | Só se você trocar a pasta de downloads |

O app **não** pede contatos, localização, câmera, microfone, SMS, acessibilidade
nem acesso às suas fotos. Em **Configurações → Permissões e acessos** você vê o
estado de cada uma.

<details>
<summary><strong>Para quem quer conferir a assinatura</strong></summary>

O APK contém código para `arm64-v8a` e `x86_64` (API 26 ou mais recente). Com as
ferramentas do Android:

```bash
sha256sum -c MediaFlow-0.8.1-android.apk.sha256
apksigner verify --print-certs MediaFlow-0.8.1-android.apk
```

Compare com a [impressão digital do certificado](../engenharia/distribuicao.md#integridade-e-assinatura).

</details>

---

[Documentação](../README.md) · **Próximo: [como usar](uso.md)** · [Outros aparelhos](instalacao.md)
