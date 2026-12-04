<div align="center">

# Instalar no Windows

Windows 10 (versão 1809 ou mais recente) ou Windows 11, de 64 bits

<img src="ilustracoes/windows-passos.svg" width="860" alt="Três passos: baixar, confirmar o aviso se aparecer e instalar">

<sub>Ilustração: os textos e as cores mudam um pouco conforme a versão do Windows.</sub>

</div>

## Passo a passo

### 1. Baixe

Baixe o [instalador do MediaFlow](https://github.com/Jczarf/MediaFlow/releases/download/computador-v0.8.1/MediaFlow-0.8.1-windows-x86_64-Setup.exe).
Se o navegador disser que o arquivo não é baixado com frequência, escolha
**Manter**.

### 2. Abra o arquivo

Ele está na pasta **Downloads**. Se aparecer **O Windows protegeu o computador**:

1. Clique em **Mais informações**.
2. Confira se o nome é `MediaFlow-0.8.1-windows-x86_64-Setup.exe`.
3. Clique em **Executar assim mesmo**.

> [!NOTE]
> O aviso aparece porque o instalador não tem assinatura digital paga. Continue
> só se o arquivo veio da página oficial.

### 3. Instale

Na janela **Instalação do MediaFlow**, clique em **Instalar**. No fim, deixe
**Abrir o MediaFlow** marcado e clique em **Concluir**. A instalação vale só para a
sua conta e não pede senha de administrador.

### 4. Abra o MediaFlow

O MediaFlow abre no seu navegador. Nas outras vezes, procure **MediaFlow** no menu
Iniciar. Se o navegador estiver abrindo pela primeira vez, conclua a configuração
dele antes.

Na primeira abertura, leia os termos, marque a caixa e clique em **Aceitar e
continuar**. Em **Sobre o MediaFlow**, clique em **Continuar**.

Um ícone do MediaFlow fica perto do relógio. Se não o vir, clique na seta **^** da
área de notificação. Com o botão direito, ele oferece **Abrir no navegador** e
**Encerrar o MediaFlow**. Fechar o navegador não encerra o programa: veja
[o que acontece quando você fecha](segundo-plano.md).

## Atualizar e desinstalar

| Quero | Como fazer | O que acontece com meus arquivos |
| --- | --- | --- |
| Atualizar | Clique em **Baixar atualização** no aviso do MediaFlow e abra o instalador novo. Ele fecha a versão aberta | Continuam no lugar |
| Desinstalar | **Configurações → Aplicativos → MediaFlow → Desinstalar** | Continuam em `%LOCALAPPDATA%\MediaFlow` (ou na pasta que você escolheu) |

## Se algo der errado

<details>
<summary><strong>Não aparece "Executar assim mesmo"</strong></summary>

Clique antes em **Mais informações**. Em computadores de empresa ou escola, o
administrador pode ter removido a opção; nesse caso, fale com ele.

</details>

<details>
<summary><strong>O antivírus apagou o arquivo</strong></summary>

Não desligue o antivírus. Confira a impressão digital do arquivo (abaixo). Se ela
for igual à publicada, [avise-nos](https://github.com/Jczarf/MediaFlow/issues/new/choose)
com o nome do antivírus.

</details>

<details>
<summary><strong>O instalador diz que meu Windows não serve</strong></summary>

É preciso Windows 10 versão 1809 ou mais recente, ou Windows 11, de 64 bits. Em
computadores com processador ARM, só o Windows 11.

</details>

<details>
<summary><strong>Instalou, mas não abre</strong></summary>

A mensagem na tela mostra a causa. O registro fica em
`%LOCALAPPDATA%\MediaFlow\logs\abertura.log` (cole esse endereço no Explorador de
Arquivos). Veja também a [solução de problemas](solucao-de-problemas.md).

</details>

<details>
<summary><strong>Para quem usa o terminal: conferir o arquivo e instalar sem janelas</strong></summary>

Baixe também o `.sha256`, rode na pasta do download e compare:

```powershell
Get-FileHash .\MediaFlow-0.8.1-windows-x86_64-Setup.exe -Algorithm SHA256
```

Instalação silenciosa e comando do aplicativo:

```powershell
Start-Process .\MediaFlow-0.8.1-windows-x86_64-Setup.exe -ArgumentList '/S' -Wait
$mediaflow = Join-Path $env:LOCALAPPDATA 'Programs\MediaFlow\mediaflow.cmd'
& $mediaflow --diagnostico
& $mediaflow --sem-navegador
```

O último comando mostra o endereço autorizado no terminal, em vez de abrir o
navegador. Ctrl+C encerra o servidor.

</details>

---

<div align="center">

[Outros aparelhos](instalacao.md) · **Próximo: [como usar](uso.md)** · [Solução de problemas](solucao-de-problemas.md)

</div>
