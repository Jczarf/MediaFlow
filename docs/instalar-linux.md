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
| Fedora 36 ou mais recente | [RPM](https://github.com/Jczarf/MediaFlow/releases/download/computador-v0.8.1/mediaflow-0.8.1-1.x86_64.rpm) |
| Ubuntu 22.04, Debian 12 ou mais recentes, e derivados como o Mint | [DEB](https://github.com/Jczarf/MediaFlow/releases/download/computador-v0.8.1/mediaflow_0.8.1-1_amd64.deb) |
| Outra distribuição, ou sem instalar nada no sistema | [AppImage](https://github.com/Jczarf/MediaFlow/releases/download/computador-v0.8.1/MediaFlow-0.8.1-linux-x86_64.AppImage) |

É preciso glibc 2.35 ou mais recente. ARM64 e distribuições com musl (como o
Alpine) não são compatíveis.

## Passo a passo

### Fedora (RPM) ou Ubuntu e Debian (DEB)

1. Abra o arquivo baixado com dois cliques.
2. Na loja de programas, clique em **Instalar** e digite sua senha.
3. Abra **MediaFlow** pelo menu de aplicativos.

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
sha256sum -c mediaflow-0.8.1-1.x86_64.rpm.sha256 && sudo dnf install ./mediaflow-0.8.1-1.x86_64.rpm

# Ubuntu e Debian
sha256sum -c mediaflow_0.8.1-1_amd64.deb.sha256 && sudo apt install ./mediaflow_0.8.1-1_amd64.deb

# AppImage
sha256sum -c MediaFlow-0.8.1-linux-x86_64.AppImage.sha256
chmod +x MediaFlow-0.8.1-linux-x86_64.AppImage
./MediaFlow-0.8.1-linux-x86_64.AppImage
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
./MediaFlow-0.8.1-linux-x86_64.AppImage --appimage-extract-and-run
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
