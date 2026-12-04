<div align="center">

# Instalar no Windows

Windows 10 (1809+) ou Windows 11, com sistema de 64 bits

<img src="../assets/ilustracoes/windows-passos.svg" width="860" alt="Três passos: baixar, confirmar o aviso se aparecer e instalar">

<sub>Ilustração: os textos e as cores mudam um pouco conforme a versão do Windows.</sub>

</div>

O instalador é x86_64 e a instalação é feita na conta do usuário, sem exigir
privilégios administrativos. Windows 11 em VM foi homologado; Windows 10 e
Windows 11 em ARM ainda não.

## Passo a passo

### 1. Baixe

Baixe o [instalador do MediaFlow](../../README.md#baixar).
Baixe também o arquivo `.sha256` da mesma release e compare o hash antes de executar
(o comando está no fim deste guia). Se houver detecção de ameaça, não prossiga.

### 2. Abra o arquivo

Ele está na pasta **Downloads**. Se aparecer **O Windows protegeu o computador**:

1. Clique em **Mais informações**.
2. Confirme que o arquivo veio da release oficial e que o SHA-256 corresponde ao publicado.
3. Clique em **Executar assim mesmo**.

> [!NOTE]
> O instalador não tem assinatura Authenticode. Um aviso do SmartScreen pode
estar relacionado à reputação do arquivo. Verifique a procedência e a
integridade; o SHA-256 não substitui uma assinatura digital.

### 3. Instale

Na janela **Instalação do MediaFlow**, clique em **Instalar**. No fim, deixe
**Abrir o MediaFlow** marcado e clique em **Concluir**. A instalação vale só para a
sua conta e não pede senha de administrador.

<p align="center">
<img src="../assets/capturas/windows/instalador-inicio.webp" width="350" alt="Primeira tela do instalador, com o botão Instalar">
<img src="../assets/capturas/windows/instalador-fim.webp" width="350" alt="Última tela do instalador, com Abrir o MediaFlow marcado e o botão Concluir">
</p>

<sub>Capturas do instalador 0.8.1. A apresentação pode variar em outras versões.</sub>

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

<img src="../assets/capturas/windows/icone-menu.webp" width="380" alt="Menu do ícone perto do relógio, com Abrir no navegador e Encerrar o MediaFlow">

## Atualizar e desinstalar

| Quero | Como fazer | O que acontece com meus arquivos |
| --- | --- | --- |
| Atualizar | Clique em **Baixar atualização** no aviso do MediaFlow e abra o instalador novo após concluir as tarefas e encerrar o MediaFlow | Os dados ficam fora da instalação padrão; preserve uma cópia antes de atualizar |
| Desinstalar | **Configurações → Aplicativos → MediaFlow → Desinstalar** | Continuam em `%LOCALAPPDATA%\MediaFlow` (ou na pasta que você escolheu) |

Na versão em desenvolvimento, o instalador exige que o MediaFlow esteja
encerrado. Depois de atualizar, os componentes anteriores ficam na pasta
`%LOCALAPPDATA%\Programs\MediaFlow\.mediaflow-anterior`. Confira a nova
instalação e mova a cópia anterior para fora da pasta do programa antes
de outra atualização ou desinstalação. A cópia não é apagada
automaticamente. Se a instalação for interrompida, preserve os arquivos
de recuperação e consulte o [guia técnico](../engenharia/compilacao.md#atualização-e-recuperação-no-windows).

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

O pacote é x86_64. Em ARM64, o instalador exige Windows 11, que oferece
[emulação x64](https://support.microsoft.com/pt-br/surface/drivers-firmware/using-software-and-peripherals-on-surface-arm-based-devices).
Essa combinação ainda não foi homologada com o MediaFlow.

</details>

<details>
<summary><strong>Instalou, mas não abre</strong></summary>

A mensagem na tela pode ajudar a identificar a causa. O registro fica em
`%LOCALAPPDATA%\MediaFlow\logs\abertura.log` (cole esse endereço no Explorador de
Arquivos). Veja também a [solução de problemas](solucao-de-problemas.md).

</details>

<details>
<summary><strong>Para quem usa o terminal: conferir o arquivo e instalar sem janelas</strong></summary>

Exemplo com a versão 0.8.2. Substitua o nome pelo arquivo que você baixou, rode na pasta do download e compare com o .sha256 da mesma release:

```powershell
Get-FileHash .\MediaFlow-0.8.2-windows-x86_64-Setup.exe -Algorithm SHA256
```

Instalação silenciosa e comando do aplicativo:

```powershell
Start-Process .\MediaFlow-0.8.2-windows-x86_64-Setup.exe -ArgumentList '/S' -Wait
$mediaflow = Join-Path $env:LOCALAPPDATA 'Programs\MediaFlow\mediaflow.cmd'
& $mediaflow --diagnostico
& $mediaflow --sem-navegador
```

O último comando mostra o endereço autorizado no terminal, em vez de abrir o
navegador. Ctrl+C encerra o servidor.

</details>

---

[Documentação](../README.md) · **Próximo: [como usar](uso.md)** · [Outros aparelhos](instalacao.md)
