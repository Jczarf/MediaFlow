# Testes e desempenho

Homologação dos pacotes publicados, desempenho e validação do código em desenvolvimento.

[Validação contínua](#validação-contínua) ·
[Como foi testado](#como-foi-testado) ·
[Uso real](#uso-real) ·
[Desempenho](#desempenho) ·
[Situações adversas](#situações-adversas) ·
[Falhas corrigidas](#falhas-corrigidas) ·
[O que não foi testado](#o-que-não-foi-testado)

> Os resultados de homologação abaixo correspondem às versões indicadas nas
> tabelas. Windows 11 foi testado em VM; Android 8, 9, 12, 15 e 16, em
> emuladores x86_64. Os aparelhos Android físicos e Windows 10 não foram
> homologados. A [matriz de distribuição](distribuicao.md#matriz-de-homologação)
> registra as versões de cada ensaio.

Quer só saber se roda no seu aparelho? Veja [Compatibilidade](../usuario/compatibilidade.md).

## Validação contínua

A [CI Linux](https://github.com/Jczarf/MediaFlow/actions/workflows/testes.yml)
executa análise estática com Ruff e ESLint, testes Python e JavaScript,
integração real com Chromium e o adaptador Python do Android. A compilação,
os testes JVM e instrumentados Android e os testes específicos do Windows
são executados à parte. Veja os [comandos](desenvolvimento.md#testes-do-computador)
e os [testes Android](desenvolvimento.md#testes-do-android).

Os resultados da CI validam o código do commit executado; não substituem
a homologação dos pacotes distribuíveis.

Em 4 de dezembro de 2026, o Android refatorado (`336d1f4`) compilou o APK
debug, passou nos 93 testes JVM e registrou 39 avisos de lint, sem erros.
A revisão de privacidade posterior (PR #12) compilou outro APK debug e passou
nos 95 testes JVM. Não houve nova execução instrumentada nessa sequência:
a criação do emulador falhou. Esses resultados não homologam uma nova release.

## Como foi testado

| Sistema | Ambiente | Limites aplicados |
| --- | --- | --- |
| Linux | AppImage no Fedora 45, Intel i5-13420H | De 96 MB a 2 GB de RAM; de 25% de um núcleo a todos |
| Outras distribuições | AppImage extraído no sistema de arquivos de 12 distribuições | — |
| Windows | Windows 11 26H2 em máquina virtual, instalação limpa | 4 GB e 4 núcleos; 2 GB e 2 núcleos |
| Processadores antigos | Emulação de Opteron G1, Conroe, Nehalem e Haswell | — |
| Android | Emuladores com Android 8, 9, 12, 15 e 16 | De 1 a 4 GB de RAM; de um quarto de núcleo a 4 núcleos |
| Interface web | Chromium | Processador até 20 vezes mais lento; até 20.000 itens |

As medidas de Linux e as do Android 8 e 9 foram feitas com a 0.8.0; as de Windows e as do Android 12, 15 e 16, com a 0.8.1. A loja do
Fedora foi conferida com a 0.8.2, que só acrescenta a ficha das lojas. Os vídeos
são do filme livre Big Buck Bunny.

## Uso real

| Fluxo | Linux | Windows | Android |
| --- | --- | --- | --- |
| Instalar e abrir | ✅ RPM, DEB e AppImage; RPM pela loja do Fedora 45, com **Abrir** na 0.8.2 | ✅ pelo assistente, numa conta sem administrador; 13 a 15 s | ✅ pelo app Arquivos, no Android 15 em português |
| Ler os termos e começar | ✅ | ✅ | ✅ |
| Consultar, baixar MP4 | ✅ | ✅ | ✅ |
| Converter para MP3 | ✅ | ✅ | ✅ pelas suítes |
| Biblioteca com milhares de itens | ✅ | — | ✅ |
| Fechar e reabrir | ✅ | ✅ | ✅ |
| Atualizar por cima | — | ✅ da 0.8.0 | — |
| Encerrar pela interface | ✅ | ✅ pelo ícone perto do relógio, com confirmação durante um download | — |

## Desempenho

Resultados históricos dos ambientes descritos acima. Não são requisitos mínimos,
limites garantidos ou benchmarks da branch atual. Os registros disponíveis não
informam repetição, dispersão e metodologia completa de todas as medidas;
tempos de rede também dependem da origem.

### Computador

| Recursos | Abrir | Consultar | MP4 360p, 10 min | MP3, 10 min |
| --- | --- | --- | --- | --- |
| Sem limite | 1,4 s | 4,8 s | 14,6 s | 35 s |
| 1 GB, metade de um núcleo | 2,7 s | 7,5 s | 13,3 s | 74 s |
| 512 MB, um quarto de núcleo | 5,4 a 6,5 s | 13,1 s | 22,9 s | 217 s |
| 256 MB, um quarto de núcleo | 5,5 a 8,5 s | 16,8 s | Não recomendado | Não recomendado |
| Windows, 4 GB e 4 núcleos | 14 a 18 s na 1ª vez; depois 1 s | — | 14 s | 30 s |
| Windows, 2 GB e 2 núcleos | 3,6 a 4,6 s | — | 13 s | 45 s |

| Medida | Resultado |
| --- | --- |
| Memória parado | Linux 81 MB; Windows 94 MB |
| Processador parado | 0,5% a 1%; com a janela aberta, 0,9% (500 itens) a 4,2% (20.000) |
| Pico baixando e convertendo | Cerca de 450 MB no Linux, 337 MB no Windows |
| Conversão de MP3 | 41 vezes mais rápida que a duração com um núcleo; 16 com metade; 6 com um quarto |
| 10 horas de áudio em MP3 | 15 min, 37 min ou 93 min, na mesma ordem (estimativa) |
| Rolagem da biblioteca com 20.000 itens | 60 quadros por segundo |
| Busca em 20.000 itens | 0,13 s; 0,95 s com 512 MB e um quarto de núcleo |

### Android

| Emulador | Abrir | Com 1.000 itens | Memória parado |
| --- | --- | --- | --- |
| Android 8, 1 núcleo, 1,5 GB, 480 × 800 | 0,15 s | 0,23 s | 43 MB |
| Android 9, 2 núcleos, 1,5 GB | 0,4 a 0,5 s | 0,7 a 0,8 s | 44 MB |
| Android 12, 2 núcleos, 2 GB | 0,95 s | 0,95 s | 50 MB |
| Android 15, 2 núcleos, 2,5 GB | 1,0 s | 1,0 s | 51 MB |
| Android 16, 4 núcleos, 4 GB, 1600 × 2560 | 1,0 a 1,4 s | 1,0 a 1,1 s | 47 MB |
| 1 GB, com um quarto de núcleo | 5 a 8 s | — | — |

No ensaio, baixar 288 MB em 1080p levou cerca de 1 minuto num núcleo.
No emulador limitado a 1 GB de RAM, consulta e download funcionaram, com
preparo de alguns minutos. O emulador
desenha a tela por software, então a fluidez medida nele não vale para um
aparelho.

## Situações adversas

| O que fizemos | Computador | Android |
| --- | --- | --- |
| Fechar a janela durante o download | Continua | Continua até o fim |
| Encerrar o programa ou o processo à força | **Interrompido** ao reabrir | **Interrompido** ao reabrir |
| Reiniciar no meio | **Interrompido**, pelas suítes | **Interrompido** |
| Cortar a internet | Falha com o motivo, pelas suítes | Falha com o motivo |
| Tela apagada, com economia de energia profunda (Doze) | — | Concluiu (Android 15, modo `IDLE`) |
| Passar do limite de 6 horas do Android 15, reduzido para 60 s | — | **Interrompido**, "pelo Android" |
| Disco quase cheio | "Espaço insuficiente" | Pelas suítes |
| Marcador de execução vazio ou corrompido | Abre; **Interrompido** | Não se aplica |
| Lista de downloads zerada ou cortada | Abre, guarda a antiga e avisa | Pelas suítes |
| Pasta de downloads ausente | Abre e avisa | Pelas suítes |
| Pasta em exFAT | Recusada, com aviso | Não se aplica |

No Android, os cenários rodaram no 8, no 9 e no 12; no 15, todos menos tirar
dos recentes; no 16, encerrar à força, forçar parada e o limite de 6 horas. O comportamento completo está em
[Segundo plano](../usuario/segundo-plano.md).

## Falhas corrigidas

Todas estavam na 0.8.0, que não foi distribuída, ou em versões de teste, menos
a última, achada na 0.8.1.

| O que a pessoa via | Causa | Correção |
| --- | --- | --- |
| **Windows:** abria na primeira vez e nunca mais | O `atualizacao.json` não era reconhecido, e a pasta de dados era recusada | Arquivo reconhecido; um arquivo a mais não bloqueia uma pasta que já tem o banco |
| **Windows:** abrir "como administrador" uma vez impedia as próximas | O dono da pasta e as permissões do `0o700` excluíam a pessoa sem elevação | Aceita o grupo Administradores no token filtrado; a área de trabalho é cedida ao usuário, com alternativa se estiver inacessível |
| **Windows:** mensagem de falha com códigos estranhos | Cores do terminal e pilha de erros na janela | Só a causa é mostrada |
| Depois de uma queda de energia, não abria | Marcador da execução vazio ou cortado | Tratado como interrompido; gravação com `fsync` |
| Com a lista danificada, não abria | Erro do SQLite na abertura | O banco é isolado como `tarefas.sqlite3.ilegivel-…`, e a pessoa é avisada |
| Com o pendrive desconectado, não abria, sem mensagem | Pasta salva inexistente | Abre, explica e retoma quando a pasta volta |
| Conversões longas paravam em computador lento | 10 minutos sem progresso eram vistos como travamento | Só encerra se os arquivos também não mudam; prazos maiores |
| **Windows:** depois de o computador dormir, o download caía | O tempo dormindo contava como inatividade | A suspensão zera a contagem |
| Fechar o programa mostrava "Cancelado" | Estado errado ao encerrar | "Interrompido", com **Tentar novamente** |
| **Linux:** falha ao abrir pelo menu era invisível | A mensagem só saía no terminal | Abre uma página com a explicação |
| **Linux:** não havia como encerrar pela interface (o Windows já tinha o ícone perto do relógio) | Recurso ausente | **Configurações → Encerrar o MediaFlow** |
| **Windows:** o instalador tinha o texto e a imagem padrão do NSIS, com "Avançar" no guia e "Instalar" na tela | Páginas sem personalizar | Marca, texto próprio e guia igual às telas |
| **Windows:** a última linha da tela final ficava atrás da caixa "Abrir o MediaFlow" | Texto maior que a área | Área maior e texto mais curto |
| **Windows:** encerrar pelo ícone interrompia um download sem perguntar | Só Configurações confirmava | O ícone pergunta, com o mesmo aviso |
| Navegador antigo mostrava uma tela quebrada | Recursos ausentes no navegador | Aviso no topo da página |
| **Android:** o realce do botão de origem vazava dos cantos | Faltava recortar o toque na forma do botão | Recorte aplicado |
| **Android:** a conversão podia parar com a tela apagada (achada na revisão, não reproduzida) | Faltava manter o processador acordado | `PARTIAL_WAKE_LOCK` durante a fila |
| **Linux:** a loja mostrava "mediaflow" com um ícone genérico e sem o botão **Abrir** | O RPM e o DEB não traziam a ficha das lojas (AppStream) | Ficha incluída na 0.8.2 |

<details>
<summary><strong>Como reproduzir as verificações</strong></summary>

```bash
python -m pytest -q tests android/tests
npm test
# Para incluir o navegador, configure MEDIAFLOW_BROWSER conforme Desenvolvimento.
```

Os limites de memória e processador do Linux usam `systemd-run --user --scope -p
MemoryMax=512M -p CPUQuota=25%`. No emulador, o Doze usa `dumpsys deviceidle
force-idle`, e o limite de 6 horas, `device_config put activity_manager
data_sync_fgs_timeout_duration 60000`. A preparação, os comandos Kotlin e as opções de navegador estão em
[Desenvolvimento](desenvolvimento.md).

</details>

## O que não foi testado

- Aparelhos Android físicos (ARM64) e as economias de bateria de cada fabricante.
- Consumo de bateria e aquecimento.
- Windows 10 e Windows em ARM com esta versão.
- Placas e processadores antigos de verdade, discos rígidos lentos.
- Suspensão real do computador durante um download (só nas suítes).
- TV com Android, Chromebook e Android Go.
- Música em segundo plano por horas, e a música durante a economia de energia.

Testou num desses? [Conte como foi](https://github.com/Jczarf/MediaFlow/issues/new/choose).

---

[Documentação](../README.md) · **Próximo: [distribuição](distribuicao.md)** · [Compatibilidade](../usuario/compatibilidade.md)
