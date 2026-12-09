<sub>[Documentação](../README.md) › Instalação</sub>

# Instalar no Linux

Pacotes RPM, DEB e AppImage para computadores x86_64.

<img src="../assets/ilustracoes/linux-passos.svg" width="860" alt="Três passos: baixar o pacote certo, instalar e abrir pelo menu">

<sub>Ilustração: a loja e o menu mudam conforme a distribuição.</sub>

## Antes de começar

Os três pacotes abrem a interface no navegador; a integração com o menu depende do pacote.

| Sua distribuição | Pacote |
| --- | --- |
| Fedora 36 ou mais recente | RPM |
| Ubuntu 22.04, Debian 12 ou mais recentes, e derivados como o Mint | DEB |
| Outra distribuição, ou sem instalar nada no sistema | AppImage |

É preciso um computador x86_64 com glibc 2.35 ou mais recente. ARM64 e distribuições
com musl, como o Alpine, não são compatíveis. Os ambientes testados estão em
[Compatibilidade](compatibilidade.md#linux).

[![Página de downloads](../assets/marca/botoes/downloads.svg)](../../README.md#baixar)

## Passo a passo

### Fedora (RPM) ou Ubuntu e Debian (DEB)

1. Na pasta **Downloads**, abra o arquivo com dois cliques.

   <img src="../assets/capturas/linux/arquivo.webp" width="560" alt="App Arquivos do Fedora, pasta Downloads, com o pacote RPM da versão 0.8.2">

   <sub>O pacote na pasta Downloads.</sub>

2. Na loja de programas, selecione **Instalar** e autorize a operação se o
   sistema solicitar. Na captura do Fedora, antes da instalação, a loja
   mostra o nome do pacote e um ícone genérico.

   <img src="../assets/capturas/linux/loja.webp" width="560" alt="Loja de programas do Fedora mostrando mediaflow 0.8.2, Arquivo local, com o botão Instalar">

   <sub>A loja do Fedora antes de instalar o pacote local.</sub>

3. Procure **MediaFlow** no menu de aplicativos. Após a instalação no Fedora
   45, a loja também mostra a ficha do aplicativo em **Instalados**, com
   o botão **Abrir**. Em outras lojas, use o menu se a opção não aparecer.

   <img src="../assets/capturas/linux/menu.webp" width="560" alt="Busca do menu de aplicativos com o ícone do MediaFlow">

   <sub>O MediaFlow no menu de aplicativos.</sub>

   <img src="../assets/capturas/linux/instalado.webp" width="560" alt="Loja do Fedora, aba Instalados: MediaFlow, com o ícone, o autor e o botão Abrir">

   <sub>A ficha do aplicativo em Instalados.</sub>

Capturas do Fedora 45 com a versão 0.8.2; no Ubuntu e no Debian, a aparência varia.

<details>
<summary><strong>A loja perguntou sobre repositórios ou disse "Potencialmente inseguro"</strong></summary>

Na primeira vez, a loja do Fedora pergunta se você quer habilitar
**repositórios de programas de terceiros**. A pergunta é sobre outros programas:
não é necessário habilitar esses repositórios para instalar o pacote local.

<img src="../assets/capturas/linux/repositorios.webp" width="372" alt="Pergunta Habilitar repositórios de programas de terceiros?, com Ignorar e Habilitar">

<sub>A pergunta sobre repositórios de terceiros.</sub>

O aviso **Potencialmente inseguro, fornecido por um terceiro** aparece na
captura do pacote local. Ele não certifica a segurança do arquivo. Confira
sempre a procedência e o SHA-256 [pelo terminal](#pelo-terminal).

</details>

### AppImage

1. Confira o SHA-256 e abra **Propriedades** do arquivo.
2. Marque **Permitir executar como programa** (o nome muda um pouco em cada
   ambiente).
3. Abra com dois cliques.

A janela abre no seu navegador.

## Atualizar e desinstalar

Se o aviso de atualizações estiver habilitado, **Baixar atualização** abre o
download no navegador. Encerre o MediaFlow antes de substituir o pacote.

| Pacote | Atualizar | Desinstalar |
| --- | --- | --- |
| RPM | Instale o pacote novo do mesmo jeito | `sudo dnf remove mediaflow` |
| DEB | Instale o pacote novo do mesmo jeito | `sudo apt remove mediaflow` |
| AppImage | Troque o arquivo pelo novo | Apague o arquivo |

Seus downloads e o histórico continuam em `~/.local/share/mediaflow` (ou na pasta
que você escolheu).

## Se algo der errado

<details>
<summary><strong>O AppImage mostra um erro sobre FUSE</strong></summary>

```bash
./MediaFlow-1.0.0-linux-x86_64.AppImage --appimage-extract-and-run
```

</details>

<details>
<summary><strong>Dois cliques não instalam o pacote</strong></summary>

Algumas distribuições não associam a loja a esses arquivos. Use os comandos de [Pelo terminal](#pelo-terminal).

</details>

<details>
<summary><strong>Abriu, mas o navegador não mostra nada</strong></summary>

Feche e abra de novo pelo menu. Persistindo, rode `mediaflow --diagnostico` (ou o
AppImage com `--diagnostico`) e veja a [solução de problemas](solucao-de-problemas.md).

</details>

## Pelo terminal

<details>
<summary><strong>Ver os comandos, com conferência do arquivo</strong></summary>

Baixe também o .sha256 da mesma release. Os comandos usam a versão 1.0.0 como exemplo; ajuste os nomes conforme os arquivos baixados. Rode na pasta do download.

```bash
# Fedora
sha256sum -c mediaflow-1.0.0-1.x86_64.rpm.sha256 && sudo dnf install ./mediaflow-1.0.0-1.x86_64.rpm

# Ubuntu e Debian
sha256sum -c mediaflow_1.0.0-1_amd64.deb.sha256 && sudo apt install ./mediaflow_1.0.0-1_amd64.deb

# AppImage
sha256sum -c MediaFlow-1.0.0-linux-x86_64.AppImage.sha256 && \
  chmod +x MediaFlow-1.0.0-linux-x86_64.AppImage && \
  ./MediaFlow-1.0.0-linux-x86_64.AppImage
```

Após instalar RPM ou DEB, rode `mediaflow` como usuário comum, sem `sudo`.
Para AppImage, execute o próprio arquivo.

</details>

**Próximo passo:** o [guia de uso](uso.md) mostra a primeira consulta e o primeiro download.
