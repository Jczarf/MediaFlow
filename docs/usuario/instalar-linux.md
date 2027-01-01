<a href="../../README.md#instalação-e-uso"><picture>
  <source media="(max-width: 600px)" srcset="../assets/marca/faixas/instalacao-e-uso-celular.svg">
  <img src="../assets/marca/faixas/instalacao-e-uso.svg" width="840" alt="Documentação: Instalação e uso. Voltar ao índice">
</picture></a>

# Instalar no Linux

Escolha um pacote para Linux x86_64 com glibc 2.35 ou mais recente.
A interface abre pelo navegador padrão, em [janela própria ou numa
aba](compatibilidade.md#navegador).

| Distribuição | Botão em Baixar | Pacote |
| --- | --- | --- |
| Fedora 36+ | **Fedora** | RPM |
| Ubuntu 22.04+, Debian 12+ e derivados compatíveis | **Ubuntu e Debian** | DEB |
| Outras distribuições compatíveis ou uso portátil | **Outros Linux** | AppImage |

Veja os [ambientes testados](compatibilidade.md#linux).

[![Página de downloads](../assets/marca/botoes/downloads.svg)](../../README.md#baixar)

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Passo a passo

### Fedora (RPM) ou Ubuntu e Debian (DEB)

1. Baixe o pacote e [confira o SHA-256](#pelo-terminal).
2. Na pasta **Downloads**, abra o arquivo com dois cliques. Na loja de
   aplicativos, selecione **Instalar** e autorize quando o sistema pedir.
3. Procure **MediaFlow** no menu de aplicativos. Algumas lojas também oferecem
   **Abrir** na ficha do pacote instalado.

<img src="../assets/capturas/linux/loja.webp" width="480" alt="Loja do Fedora com o botão Instalar para o pacote local">
<img src="../assets/capturas/linux/instalado.webp" width="480" alt="Ficha do MediaFlow na aba Instalados, com o botão Abrir">

<sub>Loja do Fedora 45 com a versão 0.8.2.</sub>

<details>
<summary><strong>A loja perguntou sobre repositórios ou disse "Potencialmente inseguro"</strong></summary>

A loja do Fedora pode sugerir repositórios de terceiros para outros programas.
Escolha **Ignorar** para instalar o pacote local sem habilitá-los.

O aviso **Potencialmente inseguro, fornecido por um terceiro** identifica a
origem externa. Verifique a procedência e o SHA-256 do pacote.

</details>

### AppImage

1. Confira o SHA-256 e abra **Propriedades** do arquivo.
2. Marque **Permitir executar como programa** (o nome muda um pouco em cada
   ambiente).
3. Abra com dois cliques.

**Como continuar.** Abra o MediaFlow no menu ou pelo AppImage e siga o [guia de uso](uso.md#primeira-abertura).

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Atualizar e desinstalar

Se o aviso de atualizações estiver habilitado, **Baixar atualização** abre o
download no navegador. Encerre o MediaFlow antes de substituir o pacote.

| Pacote | Atualizar | Desinstalar |
| --- | --- | --- |
| RPM | Instale o pacote novo do mesmo jeito | `sudo dnf remove mediaflow` |
| DEB | Instale o pacote novo do mesmo jeito | `sudo apt remove mediaflow` |
| AppImage | Troque o arquivo pelo novo | Apague o arquivo |

O histórico continua no perfil do MediaFlow, em `~/.local/share/mediaflow` por
padrão. As mídias continuam onde foram salvas, em
`~/.local/share/mediaflow/downloads` por padrão ou na pasta de destino escolhida.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Se algo der errado

<details>
<summary><strong>O AppImage mostra um erro sobre FUSE</strong></summary>

```bash
./MediaFlow-1.3.0-linux-x86_64.AppImage --appimage-extract-and-run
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

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Pelo terminal

<details>
<summary><strong>Ver os comandos, com conferência do arquivo</strong></summary>

Baixe também o .sha256 da mesma release. Os comandos usam a versão 1.3.0 como exemplo; ajuste os nomes conforme os arquivos baixados. Rode na pasta do download.

```bash
# Fedora
sha256sum -c mediaflow-1.3.0-1.x86_64.rpm.sha256 && sudo dnf install ./mediaflow-1.3.0-1.x86_64.rpm

# Ubuntu e Debian
sha256sum -c mediaflow_1.3.0-1_amd64.deb.sha256 && sudo apt install ./mediaflow_1.3.0-1_amd64.deb

# AppImage
sha256sum -c MediaFlow-1.3.0-linux-x86_64.AppImage.sha256 && \
  chmod +x MediaFlow-1.3.0-linux-x86_64.AppImage && \
  ./MediaFlow-1.3.0-linux-x86_64.AppImage
```

Após instalar RPM ou DEB, rode `mediaflow` como usuário comum, sem `sudo`.
Para AppImage, execute o próprio arquivo.

</details>

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

**Veja também**

[![Guia de uso: consulta, trechos e biblioteca](../assets/marca/cartoes/uso.svg)](../usuario/uso.md)
[![Solução de problemas: sintomas comuns e relatórios](../assets/marca/cartoes/solucao-de-problemas.svg)](../usuario/solucao-de-problemas.md)
[![Compatibilidade: requisitos e ambientes testados](../assets/marca/cartoes/compatibilidade.svg)](../usuario/compatibilidade.md)
