<div align="center">

# Instalar no Linux

Computadores de 64 bits (x86_64)

<img src="ilustracoes/linux-passos.svg" width="860" alt="Três passos: baixar o pacote certo, instalar e abrir pelo menu">

[Escolha o arquivo](#escolha-o-arquivo) ·
[Passo a passo](#passo-a-passo) ·
[Pelo terminal](#pelo-terminal) ·
[Atualizar](#atualizar-e-desinstalar) ·
[Deu errado?](#se-algo-der-errado)

</div>

> **Em resumo:** Fedora usa o RPM; Ubuntu, Debian e derivados, o DEB; as outras
> distribuições, o AppImage. Depois de instalar, o MediaFlow fica no menu de
> aplicativos e abre no navegador.

## Escolha o arquivo

| Sua distribuição | Arquivo |
| --- | --- |
| Fedora 36 ou mais recente | [RPM](https://github.com/Jczarf/MediaFlow/releases/download/computador-v0.8.2/mediaflow-0.8.2-1.x86_64.rpm) |
| Ubuntu 22.04, Debian 12 ou mais recentes, e derivados como o Mint | [DEB](https://github.com/Jczarf/MediaFlow/releases/download/computador-v0.8.2/mediaflow_0.8.2-1_amd64.deb) |
| Outra distribuição, ou sem instalar nada no sistema | [AppImage](https://github.com/Jczarf/MediaFlow/releases/download/computador-v0.8.2/MediaFlow-0.8.2-linux-x86_64.AppImage) |

É preciso glibc 2.35 ou mais recente. ARM64 e distribuições com musl (como o
Alpine) não são compatíveis.

## Passo a passo

### Fedora (RPM) ou Ubuntu e Debian (DEB)

1. Na pasta **Downloads**, abra o arquivo com dois cliques.

   <img src="capturas/linux/arquivo.webp" width="560" alt="App Arquivos do Fedora, pasta Downloads, com o arquivo mediaflow-0.8.2-1.x86_64.rpm">

2. Na loja de programas, clique em **Instalar** e digite sua senha. Nesta tela,
   a loja mostra só o nome do pacote, `mediaflow`, com um ícone genérico.

   <img src="capturas/linux/loja.webp" width="640" alt="Loja de programas do Fedora mostrando mediaflow 0.8.2, Arquivo local, com o botão Instalar">

3. Abra pelo menu de aplicativos: procure **MediaFlow**. Ou, na loja, vá em
   **Instalados** e escolha **MediaFlow** → **Abrir**.

   <img src="capturas/linux/menu.webp" width="560" alt="Busca do menu de aplicativos com o ícone do MediaFlow">

   <img src="capturas/linux/instalado.webp" width="560" alt="Loja do Fedora, aba Instalados: MediaFlow, com o ícone, o autor e o botão Abrir">

<sub>Capturas do Fedora 45. No Ubuntu e no Debian, a loja tem outra aparência,
mas os passos são os mesmos.</sub>

<details>
<summary><strong>A loja perguntou sobre repositórios ou disse "Potencialmente inseguro"</strong></summary>

Na primeira vez, a loja do Fedora pergunta se você quer habilitar
**repositórios de programas de terceiros**. A pergunta é sobre outros programas:
**Ignorar** não muda nada para o MediaFlow.

<img src="capturas/linux/repositorios.webp" width="372" alt="Pergunta Habilitar repositórios de programas de terceiros?, com Ignorar e Habilitar">

**Potencialmente inseguro, fornecido por um terceiro** aparece em qualquer
pacote que não vem do próprio Fedora. Instale só o arquivo baixado da página
oficial; se quiser, confira a impressão digital [pelo terminal](#pelo-terminal).

</details>

### AppImage

1. Clique com o botão direito no arquivo e abra **Propriedades**.
2. Marque **Permitir executar como programa** (o nome muda um pouco em cada
   ambiente).
3. Abra com dois cliques.

A janela abre no seu navegador.

## Pelo terminal

<details>
<summary><strong>Ver os comandos, com conferência do arquivo</strong></summary>

Baixe também o `.sha256` e rode na pasta do download.

```bash
# Fedora
sha256sum -c mediaflow-0.8.2-1.x86_64.rpm.sha256 && sudo dnf install ./mediaflow-0.8.2-1.x86_64.rpm

# Ubuntu e Debian
sha256sum -c mediaflow_0.8.2-1_amd64.deb.sha256 && sudo apt install ./mediaflow_0.8.2-1_amd64.deb

# AppImage
sha256sum -c MediaFlow-0.8.2-linux-x86_64.AppImage.sha256
chmod +x MediaFlow-0.8.2-linux-x86_64.AppImage
./MediaFlow-0.8.2-linux-x86_64.AppImage
```

Depois, rode `mediaflow` como usuário comum, sem `sudo`.

</details>

## Atualizar e desinstalar

Quando sair uma versão nova, o MediaFlow avisa, e **Baixar atualização** baixa o
arquivo pelo navegador.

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
./MediaFlow-0.8.2-linux-x86_64.AppImage --appimage-extract-and-run
```

</details>

<details>
<summary><strong>Dois cliques não instalam o pacote</strong></summary>

Algumas distribuições não associam a loja a esses arquivos. Use os comandos acima.

</details>

<details>
<summary><strong>Abriu, mas o navegador não mostra nada</strong></summary>

Feche e abra de novo pelo menu. Persistindo, rode `mediaflow --diagnostico` (ou o
AppImage com `--diagnostico`) e veja a [solução de problemas](solucao-de-problemas.md).

</details>

---

<div align="center">

[Documentação](README.md) · **Próximo: [como usar](uso.md)** · [Outros aparelhos](instalacao.md)

</div>
