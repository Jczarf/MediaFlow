<sub>[Documentação](../README.md) › Instalação</sub>

# Instalar no Windows

Instalador para Windows 10 (1809 ou mais recente) e Windows 11 de 64 bits.

<img src="../assets/ilustracoes/windows-passos.svg" width="860" alt="Três passos: baixar, confirmar o aviso se aparecer e instalar">

<sub>Ilustração: os textos e as cores mudam um pouco conforme a versão do Windows.</sub>

## Antes de começar

- Windows 10 (1809 ou mais recente) ou Windows 11, 64 bits, em computador Intel ou AMD.
- Não é preciso senha de administrador; o instalador verifica a compatibilidade sozinho.
- Windows 7, 8, 8.1 e sistemas de 32 bits não são suportados. Os ambientes testados
  estão em [Compatibilidade](compatibilidade.md#windows).

[![Página de downloads](../assets/marca/botoes/downloads.svg)](../../README.md#baixar)

## Passo a passo

### 1. Baixe

Na página de downloads, escolha **Windows**. Há um único instalador por versão,
`MediaFlow-<versão>-windows-x86_64-Setup.exe`; o nome é o mesmo que as versões
anteriores procuram ao verificar atualizações. Baixe também o arquivo `.sha256` da
mesma versão e compare o hash antes de executar (veja [Pelo terminal](#pelo-terminal)).
Se houver detecção de ameaça, não prossiga.

### 2. Abra o arquivo

Ele está na pasta **Downloads**. Se aparecer **O Windows protegeu o computador**:

1. Clique em **Mais informações**.
2. Confirme que o arquivo veio da release oficial e que o SHA-256 corresponde ao publicado.
3. Clique em **Executar assim mesmo**.

> [!NOTE]
> O instalador não tem assinatura Authenticode. Um aviso do SmartScreen pode
> estar relacionado à reputação do arquivo. Verifique a procedência e a
> integridade; o SHA-256 não substitui uma assinatura digital.

### 3. Instale

Na janela **Instalação do MediaFlow**, clique em **Instalar**. No fim, deixe
**Abrir o MediaFlow** marcado e clique em **Concluir**. A instalação vale só para a
sua conta e não pede senha de administrador.

<img src="../assets/capturas/windows/instalador-inicio.webp" width="340" alt="Primeira tela do instalador, com o botão Instalar">&nbsp;&nbsp;&nbsp;<img src="../assets/capturas/windows/instalador-fim.webp" width="340" alt="Última tela do instalador, com Abrir o MediaFlow marcado e o botão Concluir">

<sub>Primeira e última telas do instalador, na versão 0.8.1. A aparência pode variar.</sub>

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

<sub>Menu do ícone perto do relógio.</sub>

## Atualizar e desinstalar

Antes de atualizar ou desinstalar, conclua as tarefas e encerre o MediaFlow.

### Atualizar

Clique em **Baixar atualização** no aviso do MediaFlow e abra o instalador novo. Os dados
ficam fora da instalação, mas preserve uma cópia antes de atualizar.

Depois de uma atualização bem-sucedida, os componentes anteriores ficam arquivados em
`%LOCALAPPDATA%\Programs\MediaFlow-recuperacao-<versão>-<número>`. Não é preciso movê-los
para atualizar de novo ou desinstalar, e nenhuma cópia é apagada automaticamente: remova as
que não precisar depois de conferir o programa e os dados.

Se a instalação for interrompida ou a cópia não puder ser arquivada, preserve os arquivos
de recuperação e consulte o [guia técnico](../engenharia/compilacao.md#atualização-e-recuperação-no-windows).

### Desinstalar

Abra **Configurações → Aplicativos → MediaFlow → Desinstalar**. Os downloads e o histórico
continuam em `%LOCALAPPDATA%\MediaFlow` (ou na pasta que você escolheu).

## Se algo der errado

<details>
<summary><strong>Não aparece "Executar assim mesmo"</strong></summary>

Clique antes em **Mais informações**. Em computadores de empresa ou escola, o
administrador pode ter removido a opção; nesse caso, fale com ele.

</details>

<details>
<summary><strong>O antivírus apagou o arquivo</strong></summary>

Não desligue o antivírus. Confira o SHA-256 do arquivo ([Pelo terminal](#pelo-terminal)). Se ele
for igual à publicada, [avise-nos](https://github.com/Jczarf/MediaFlow/issues/new/choose)
com o nome do antivírus.

</details>

<details>
<summary><strong>O instalador diz que meu Windows não serve</strong></summary>

Não há outro instalador para escolher. Confira se o Windows é de 64 bits
e está dentro das versões suportadas. Em computadores ARM, somente o
Windows 11 oferece a emulação x64 necessária; esse ambiente ainda não foi
homologado. Veja a [compatibilidade](compatibilidade.md#windows).

</details>

<details>
<summary><strong>Instalou, mas não abre</strong></summary>

A mensagem na tela pode ajudar a identificar a causa. O registro fica em
`%LOCALAPPDATA%\MediaFlow\logs\abertura.log` (cole esse endereço no Explorador de
Arquivos). Veja também a [solução de problemas](solucao-de-problemas.md).

</details>

## Pelo terminal

<details>
<summary><strong>Conferir o arquivo e instalar sem janelas</strong></summary>

Exemplo com a versão 1.0.0. Substitua o nome pelo arquivo que você baixou, rode na pasta do download e compare com o .sha256 da mesma release:

```powershell
Get-FileHash .\MediaFlow-1.0.0-windows-x86_64-Setup.exe -Algorithm SHA256
```

Instalação silenciosa e comando do aplicativo:

```powershell
Start-Process .\MediaFlow-1.0.0-windows-x86_64-Setup.exe -ArgumentList '/S' -Wait
$mediaflow = Join-Path $env:LOCALAPPDATA 'Programs\MediaFlow\mediaflow.cmd'
& $mediaflow --diagnostico
& $mediaflow --sem-navegador
```

O último comando mostra o endereço autorizado no terminal, em vez de abrir o
navegador. Ctrl+C encerra o servidor.

</details>

**Próximo passo:** o [guia de uso](uso.md) mostra a primeira consulta e o primeiro download.
