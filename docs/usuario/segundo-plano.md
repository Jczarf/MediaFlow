<div align="center">

# O que acontece quando eu fecho?

Comportamento dos downloads ao fechar, suspender ou desligar o aparelho.

[Resposta rápida](#resposta-rápida) ·
[Computador](#no-computador) ·
[Android](#no-android) ·
[Bateria e memória](#bateria-memória-e-internet) ·
[Detalhes técnicos](#detalhes-técnicos)

</div>

> **Essencial:** fechar a janela ou o app não para o download. No computador, o
> MediaFlow segue rodando até você escolher **Encerrar o MediaFlow**. Se o
> aparelho desligar, o download fica **Interrompido**, e **Tentar novamente**
> recomeça.

## Resposta rápida

| O que você faz | Computador | Android |
| --- | --- | --- |
| Fecha a aba, a janela ou o app | **Continua rodando** e baixando | **Continua baixando**; parado, o sistema o encerra quando quiser |
| Quer encerrar o programa | **Encerrar o MediaFlow**, em Configurações ou, no Windows, no ícone perto do relógio | Cancele o download e feche o app |
| Apaga a tela ou bloqueia | Continua | Continua |
| O aparelho dorme | Pausa; ao acordar, continua ou dá para repetir | Continua durante o download |
| Reinicia ou acaba a energia | Para. O download aparece como **Interrompido** | Igual |
| Liga o aparelho de novo | Não abre sozinho | Não abre sozinho |

**Interrompido** indica que a execução não terminou. Use **Tentar novamente**.
Os arquivos já publicados permanecem na biblioteca, desde que o armazenamento esteja íntegro.

## No computador

O MediaFlow é um programa que roda no seu computador e mostra a janela no
navegador. Fechar a aba fecha só a janela. No Windows, um ícone perto do relógio
mostra que ele está aberto e oferece **Abrir no navegador** e **Encerrar o
MediaFlow**.

| Situação | O que acontece |
| --- | --- |
| Fechar a aba ou o navegador | O programa e os downloads continuam |
| Abrir de novo pelo menu | A janela volta, no mesmo ponto, sem duplicar o programa |
| **Encerrar o MediaFlow**, em Configurações ou no ícone do Windows | Tudo para. Com um download em andamento, ele pede confirmação |
| Encerrar com **Ctrl+C**, ou fechar a sessão | O download vira **Interrompido** |
| Encerrar à força no Gerenciador de Tarefas | Igual; ao reabrir, os restos são limpos |
| Suspender o computador | O download retoma a conexão ou vira falha, com **Tentar novamente** |
| Queda de energia | Ao reabrir, o download aparece como **Interrompido** |
| Desligar o disco da pasta de downloads | O MediaFlow abre e espera o disco voltar ou outra pasta |
| Lista de downloads danificada | Ela é guardada à parte, com aviso. Nenhum vídeo ou áudio é apagado |

<img src="../assets/capturas/windows/confirmacao.webp" width="384" alt="Windows: aviso de download em andamento, com Sim para encerrar e Não para continuar">

<sub>A confirmação no Windows. **Não** mantém o download; **Sim** o interrompe, e ele
fica em **Com problema**, com **Tentar novamente**.</sub>

> [!NOTE]
> Parado, o MediaFlow usa cerca de 80 a 95 MB de memória e até 1% do
> processador. Se não vai baixar nada, encerre.

## No Android

Enquanto há download, o Android mostra uma notificação e mantém o MediaFlow
ativo. Sem download e sem música, ele não faz nada em segundo plano.

| Situação | Downloads | Música |
| --- | --- | --- |
| Ir para a tela inicial ou outro app | Continua | Continua |
| Tirar dos apps recentes (deslizar) | Continua | Continua se estiver tocando; se pausada, para |
| Tela apagada e economia de bateria do sistema (Doze) | Continua | Continua |
| **Forçar parada** nas Configurações | Para: **Interrompido** | Para |
| O sistema encerra por falta de memória | **Interrompido** ao reabrir | Para |
| Reiniciar o celular | **Interrompido** ao reabrir | Para |
| Ficar sem internet | Falha, com o motivo e **Tentar novamente** | Continua: é do aparelho |
| Mais de 6 horas de download em 24 horas (Android 15 ou mais recente) | O sistema encerra: **Interrompido** | Não se aplica |
| Desconectar o fone | — | Pausa, de propósito |

> [!IMPORTANT]
> Xiaomi, Samsung, Huawei, OPPO, vivo e outras marcas podem encerrar apps antes
> da hora. Se o download para com a tela apagada, libere o MediaFlow no
> [guia por marca](instalar-android.md#se-algo-der-errado).

## Bateria, memória e internet

| | Computador | Android |
| --- | --- | --- |
| Parado | 80 a 95 MB; até 1% do processador | 45 a 50 MB; nada em segundo plano |
| Baixando | até 450 MB | cerca de 130 MB; o processador fica acordado só durante a fila |
| Internet | Consultas e downloads que você pede; uma verificação de versão nova, que pode ser desativada | Igual |
| Inicia com o sistema | Não | Não |

## Detalhes técnicos

<details>
<summary><strong>Computador</strong></summary>

- Um processo servidor em `127.0.0.1`; cada download roda num processo filho, com
  grupo próprio (Linux) ou Job Object (Windows), encerrado junto com o servidor.
- `SIGTERM`, `SIGINT`, `SIGHUP`, o encerramento da sessão e `POST /api/encerrar`
  param o filho e marcam a tarefa como interrompida. Depois de `SIGKILL` ou queda
  de energia, a abertura seguinte lê o marcador da execução; ilegível, a tarefa
  também é interrompida.
- Um filho sem progresso por 10 minutos e sem mudança nos arquivos é encerrado. Um
  intervalo sem ciclos (suspensão) zera essa contagem.
- O bloqueio do banco impede duas instâncias sobre os mesmos dados.

</details>

<details>
<summary><strong>Android</strong></summary>

- A fila roda num serviço em primeiro plano do tipo `dataSync`, com
  `PARTIAL_WAKE_LOCK` durante a fila e no máximo 6 horas. A música usa
  `mediaPlayback`.
- `onTimeout` (Android 15 ou mais recente) interrompe a fila dentro do limite do
  sistema.
- Não há `BOOT_COMPLETED`, alarmes nem trabalho agendado.
- Os estados são gravados a cada mudança. Uma transferência que estava ativa é
  marcada como interrompida na abertura seguinte.

</details>

---

[Documentação](../README.md) · **Próximo: [solução de problemas](solucao-de-problemas.md)** · [Testes e desempenho](../engenharia/testes.md)
