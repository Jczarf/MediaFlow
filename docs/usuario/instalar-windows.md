<a href="../../README.md#instalação-e-uso"><picture>
  <source media="(max-width: 600px)" srcset="../assets/marca/faixas/instalacao-e-uso-celular.svg">
  <img src="../assets/marca/faixas/instalacao-e-uso.svg" width="840" alt="Documentação: Instalação e uso. Voltar ao índice">
</picture></a>

# Instalar no Windows

O instalador é para Windows 10 (1809 ou mais recente) e Windows 11 de 64 bits.
A instalação vale para a sua conta e dispensa senha de administrador.
Confira os [ambientes testados](compatibilidade.md#windows).

[![Página de downloads](../assets/marca/botoes/downloads.svg)](../../README.md#baixar)

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Passo a passo

1. Em **Baixar**, escolha **Windows 10 e 11**. Há um instalador por versão,
   no formato `MediaFlow-<versão>-windows-x86_64-Setup.exe`.
   [Confira o SHA-256](#pelo-terminal) com o publicado na mesma release.
2. Abra o arquivo em **Downloads**. Se o SmartScreen mostrar
   **O Windows protegeu o computador**, clique em **Mais informações**.
   Depois de verificar a origem e o hash, use **Executar assim mesmo**.
3. Clique em **Instalar**. Deixe **Abrir o MediaFlow** marcado e clique em
   **Concluir**. Nas próximas vezes, procure **MediaFlow** no menu Iniciar.
4. A interface abre pelo navegador padrão, em [janela própria ou numa
   aba](compatibilidade.md#navegador). Conclua a configuração do navegador
   se ele pedir e siga a [primeira abertura do MediaFlow](uso.md#primeira-abertura).

> [!NOTE]
> O instalador não tem assinatura Authenticode. O SHA-256 confirma a
> integridade em relação ao publicado, mas não substitui uma assinatura digital.
> Veja [integridade e assinatura](../engenharia/distribuicao.md#integridade-e-assinatura).
> Se houver detecção de ameaça,
> pare a instalação e mantenha o antivírus ativo.

<img src="../assets/capturas/windows/instalador-inicio.webp" width="340" alt="Tela do instalador com o botão Instalar">&nbsp;&nbsp;&nbsp;<img src="../assets/capturas/windows/instalador-fim.webp" width="340" alt="Tela final com Abrir o MediaFlow marcado e o botão Concluir">

<sub>Tela inicial da versão 1.3.0. A tela final é de uma versão anterior e tem o mesmo texto.</sub>

O ícone perto do relógio dá acesso a **Abrir o MediaFlow** e **Encerrar o MediaFlow**.
Se ele estiver oculto, clique na seta da área de notificação.
Veja como [encerrar o programa](uso.md#fechar-suspender-ou-desligar).

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Atualizar e desinstalar

Antes de atualizar ou desinstalar, conclua as tarefas e encerre o MediaFlow.

### Atualizar

1. Preserve uma cópia do perfil em `%LOCALAPPDATA%\MediaFlow`, que guarda o
   histórico, e das mídias salvas fora dele se você escolheu outra pasta de
   destino.
2. Use **Baixar atualização** no aviso do MediaFlow e abra o instalador novo.
3. Confira a Biblioteca e os downloads na nova versão. Se quiser liberar
   espaço, remova apenas as cópias de recuperação que já tiver conferido.
   Elas ficam em `%LOCALAPPDATA%\Programs\MediaFlow-recuperacao-<versão>-<número>`.

> [!WARNING]
> Se a instalação parar e o instalador pedir recuperação, preserve as
> pastas indicadas no aviso. Veja [como reconhecer o estado da atualização](../engenharia/distribuicao.md#quando-o-instalador-pede-recuperação).

### Desinstalar

Abra **Configurações → Aplicativos → MediaFlow → Desinstalar**. O histórico
continua no perfil em `%LOCALAPPDATA%\MediaFlow`. As mídias continuam onde
foram salvas, em `%LOCALAPPDATA%\MediaFlow\downloads` por padrão ou na pasta
de destino escolhida.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Se algo der errado

<details>
<summary><strong>Não aparece "Executar assim mesmo"</strong></summary>

Clique antes em **Mais informações**. Em computadores de empresa ou escola, o
administrador pode ter removido a opção; nesse caso, fale com ele.

</details>

<details>
<summary><strong>O antivírus apagou o arquivo</strong></summary>

Não desligue o antivírus. Confira o SHA-256 do arquivo ([Pelo terminal](#pelo-terminal)). Se o hash
corresponder ao publicado, [avise-nos](https://github.com/Jczarf/MediaFlow/issues/new/choose)
com o nome do antivírus e a mensagem de detecção.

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

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Pelo terminal

<details>
<summary><strong>Conferir o arquivo e instalar sem janelas</strong></summary>

Exemplo com a versão 1.3.0. Substitua o nome pelo arquivo que você baixou, rode na pasta do download e compare com o .sha256 da mesma release:

```powershell
Get-FileHash .\MediaFlow-1.3.0-windows-x86_64-Setup.exe -Algorithm SHA256
```

Instalação silenciosa e comando do aplicativo:

```powershell
Start-Process .\MediaFlow-1.3.0-windows-x86_64-Setup.exe -ArgumentList '/S' -Wait
$mediaflow = Join-Path $env:LOCALAPPDATA 'Programs\MediaFlow\mediaflow.cmd'
& $mediaflow --diagnostico
& $mediaflow --sem-navegador
```

O último comando mostra o endereço autorizado no terminal, em vez de abrir o
navegador. Ctrl+C encerra o servidor.

</details>

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

**Veja também**

[![Guia de uso: consulta, trechos e biblioteca](../assets/marca/cartoes/uso.svg)](../usuario/uso.md)
[![Solução de problemas: sintomas comuns e relatórios](../assets/marca/cartoes/solucao-de-problemas.svg)](../usuario/solucao-de-problemas.md)
[![Compatibilidade: requisitos e ambientes testados](../assets/marca/cartoes/compatibilidade.svg)](../usuario/compatibilidade.md)
