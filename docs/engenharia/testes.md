<sub>[Documentação](../README.md) › Engenharia</sub>

# Testes e homologação

Como o MediaFlow é testado, o que foi homologado em cada versão e o que ainda
não foi testado.

Há dois tipos de evidência. As suítes automatizadas validam o código de um
commit. A homologação instala e executa os pacotes distribuíveis em sistemas
reais ou virtualizados. Cada resultado abaixo indica a versão ou o commit
testado: resultados do código em desenvolvimento não valem como homologação
das versões publicadas, e vice-versa. Os registros completos de cada rodada
ficam fora do repositório; aqui estão os procedimentos, os resultados e os limites.

Para saber se o MediaFlow roda no seu aparelho, veja
[Compatibilidade](../usuario/compatibilidade.md).

## Validação contínua

A [CI Linux](https://github.com/Jczarf/MediaFlow/actions/workflows/testes.yml)
executa Ruff e ESLint, os testes Python (com integração real no Chromium), os
testes JavaScript, os testes do adaptador Python do Android e a conferência dos
links e dos documentos embarcados. A compilação Android, os testes JVM e
instrumentados e os testes específicos do Windows rodam à parte. Os comandos
estão em [Desenvolvimento](desenvolvimento.md#testes-do-computador).

## Computador 1.0.0

Publicada em 6 de dezembro de 2026, a partir do
build `35e3f80` (CI 47677226718 do repositório original),
que passou nos nove jobs da CI, gerou os quatro instaladores e os dois arquivos de
fontes. A CI do candidato anterior `40072c3` (47592764504)
registrou 963 testes Python aprovados (6 ignorados, específicos do Windows),
122 JavaScript, 19 do adaptador Android, Ruff, ESLint e documentação.

| Ambiente | Ensaios aprovados |
| --- | --- |
| Fedora 45, Ubuntu 22.04 e Debian 12, x86_64 | Instalação limpa, atualização da 0.8.2, migração e remoção preservando os dados, em contêineres; AppImage com FUSE no Fedora |
| Windows 11 LTSC x64, VM, conta comum | EXE da CI: instalação limpa, atualização, recuperação e remoção preservando os dados |
| Windows 10 LTSC 2021 x64 (build 19044), VM | Candidato anterior ao build publicado: instalador, 38 testes nativos e três testes no Edge |
| Linux, carga prolongada | 7.200 s, cerca de 1,4 milhão de leituras e 25 mil escritas, SQLite íntegro, 600 arquivos intactos e seis reinícios |
| Windows 11, carga prolongada | 7.201 s de carga acumulada, 928.638 leituras, 23.495 escritas, 600 arquivos intactos e seis reinícios; p95 de 138,8 ms e RSS de 87,7 a 92,2 MiB. O host suspendeu duas vezes: não foi um ensaio ininterrupto |

Os seis artefatos e seus checksums foram conferidos de novo no rascunho da
release, byte a byte, antes da publicação. O atualizador da 0.8.2 reconheceu os
instaladores pela API pública. Em 8 de dezembro de 2026, o EXE publicado também
foi instalado e executado no Windows 10 LTSC 2021, como etapa da validação do
[código em desenvolvimento](#código-em-desenvolvimento).

## Android 1.0.0

Publicada em 8 de dezembro de 2026, a partir do commit `344300c`. Nesse commit:
162 testes JVM aprovados, lint release com 0 erros e 50 avisos, APK release
assinado e conferência dos 140 executáveis ELF (70 por arquitetura), das licenças
e das fontes do motor. Dos 50 avisos, 46 sugerem extensões KTX; os demais tratam
de gravação síncrona de preferências (necessária para a autorização persistir),
de atributo de API recente, do aviso de ChromeOS (o APK contém x86_64) e do
serviço musical exportado, restrito a controladores do próprio app e aos
confiáveis do sistema.

A última execução instrumentada completa foi no commit `c8e2565`: 63 testes
aprovados no Android 15, com nove testes condicionais fora da regressão ordinária
(descritos abaixo). A rodada de compatibilidade usou sete classes instrumentadas,
um emulador por vez:

| Ambiente | Executados sem falha | Condicionais não executados |
| --- | ---: | ---: |
| Android 8 (API 26), x86_64 | 49 | 7 |
| Android 10 (API 29), x86_64 | 55 | 1 |
| Android 15 (API 35), x86_64 | 63 | 9 |
| Android 16 (API 36), x86_64, páginas de 16 KiB | 55 | 1 |

### Aparelho físico

Samsung Galaxy S25 (SM-S931B), ARM64, API 37, com o APK release assinado com a
chave definitiva:

- **Atualização da 0.8.1:** feita por cima, sem desinstalar. A data da primeira
  instalação, os 151 áudios da biblioteca, a pasta autorizada e a permissão de
  notificações foram preservados. A reprodução retomou uma fila de 150 itens.
- **Backup:** o manifesto gerado tem os 151 arquivos com SHA-256, e todos
  conferiram com os arquivos da pasta autorizada.
- **Interface:** inspecionada em 1080 × 2340, 480 dpi e fonte a 130%. Seletor
  parcialmente visível, títulos truncados e textos densos no backup ficaram como
  melhorias não críticas.
- **Recuperação:** a busca reconheceu os 151 arquivos já registrados, sem
  duplicar. Não houve restauração de arquivos ausentes no aparelho físico.
- **Cancelamento:** um download de 1h01min em 1080p cancelado pela interface
  terminou como **Cancelado**, sem arquivo final.

| Origem | Resultado | Arquivo conferido com FFprobe |
| --- | --- | --- |
| YouTube | Download concluído | H.264/AAC, 256 × 144, 161,47 s |
| X | Download concluído | H.264/AAC, 720 × 1280, 18,75 s |
| Instagram | Download concluído | H.264/AAC, 720 × 1280, 44,93 s |
| TikTok | Download concluído | H.264/AAC, 720 × 1280, 108,03 s |
| Playlist do YouTube | 10 itens listados; um selecionado e publicado | H.264/AAC, 640 × 360, 29,81 s |
| Facebook | A primeira amostra exigiu login. Depois da correção dos links compartilhados, um link real foi resolvido e baixado | MP4 de 4,2 MB, não analisado com FFprobe |

As amostras foram publicações da NASA. Os links compartilhados do Instagram e
do TikTok (`/share/...` e `/t/...`) foram confirmados pelo mantenedor no
aparelho, em validação manual relatada, sem nova inspeção dos arquivos. Uma
amostra por origem não garante o funcionamento de todos os links.

### Ensaios condicionais

Rodam só com um argumento explícito, em emulador ou perfil descartável, e não
integram a regressão ordinária. Todos usam mídias sintéticas e respostas HTTP
controladas, sem rede externa.

Resultados no Android 15 x86_64, com o argumento de cada ensaio:

- **`BenchmarkLocalTest#perfilLocal`** (`benchmark_local 1`): inicialização do
  Python com mediana de 441 ms; recortes MP3 e MP4 de cerca de 100 ms; PSS de
  101,8 para 144,5 MiB. Não cobre interface, rede nem aparelhos ARM64.
- **`EnduranceLocalTest#recortesRepetidos`** (`endurance_local 1`,
  `ciclos 240`): 240 recortes em 27,5 s, sem crescimento contínuo de PSS nem de
  descritores. Não cobre estabilidade por horas nem picos do FFmpeg.
- **`EnduranceFilaTest#publicarEmSequenciaComReproducao`** (`endurance_fila 1`,
  `tarefas 120`): 120 mídias publicadas com hashes conferidos enquanto um player
  tocava, sem erro do player. Não cobre extratores Python nem o serviço musical
  real.
- **`CicloMusicaTest`** (`ciclo_musica 1`): reconexões do controlador sem
  interromper a faixa nem executar comando antigo. Não cobre morte do serviço
  nem continuidade sonora.
- **`EncerramentoFilaTest`** (condicional): após `am force-stop`, a tarefa ativa
  fica interrompida, a parcial é removida e a fila continua. Não cobre retomada
  por faixa HTTP nem falta de memória.
- **`InterrupcaoFilaTest`** (regressão): cancelamento e interrupção encerram a
  tarefa com estados distintos e a seguinte é publicada. Não cobre latência em
  rede real.

```sh
adb shell am instrument -w -e class 'com.mediaflow.android.<Teste>' -e <argumento> 1 \
  com.mediaflow.android.test/androidx.test.runner.AndroidJUnitRunner
```

Os resultados de cada ensaio são registrados no logcat (`MF-Benchmark`,
`MF-Endurance` e `MF-EnduranceFila`). Ensaios de interação aleatória (Monkey,
520 eventos em três sementes) não registraram crash nem ANR, mas não medem
cobertura de telas.

## Código em desenvolvimento

A reorganização do projeto (o aplicativo do computador passou para `desktop/`, sem
mudança funcional pretendida) foi integrada à `main` do repositório original no commit `1abe7e8` e **ainda não
foi publicada**. A nova base foi importada com essa reorganização e será
distribuída como 1.0.1 após a validação dos novos pacotes. Resultados históricos
de 8 de dezembro de 2026, no repositório original:

| Verificação | Resultado |
| --- | --- |
| Testes Python (computador e adaptador Android) | 1.019 aprovados, 6 ignorados (específicos do Windows) |
| Testes JavaScript | 122 aprovados |
| Ruff, ESLint, links e documentos embarcados | Sem erros |
| Android JVM | 162 aprovados |
| Android instrumentados (8 classes, Android 15 x86_64) | 37 aprovados, 1 ignorado (condicional) |
| Android lint | 0 erros e 50 avisos, os mesmos da versão publicada |
| APK | Mesmas entradas e componentes do manifesto; bibliotecas nativas idênticas às do APK publicado |
| Wheel e sdist | Mesmos arquivos do pacote anterior; wheel instalada e executada fora do código-fonte |
| AppImage (Ubuntu 22.04) | `validar.py` aprovado, com FUSE; aberto na sessão gráfica real com o navegador padrão |
| RPM (Fedora 45) e DEB (Debian 12) | Atualização da 0.8.2 e substituição da 1.0.0 publicada, com dados preservados e reabertos |
| Windows 11 LTSC e Windows 10 LTSC 2021, VMs, conta comum | Atualização da 0.8.2, substituição da 1.0.0 publicada com dados e termos aceitos, execução, recusa da desinstalação com o programa aberto, encerramento e desinstalação preservando os dados |

Limites desta rodada: os instrumentados cobriram um subconjunto de oito classes;
a evidência gráfica do AppImage é indireta (o registro do servidor e os arquivos
gravados pela interface, sem captura da tela); o navegador padrão da VM com
Windows 10 é o Internet Explorer, que recebe o aviso de navegador antigo; a
licença de avaliação dessa VM está expirada. Os builds não são reprodutíveis
bit a bit, então os instaladores testados têm hashes diferentes dos publicados.

No console do Gradle, o resumo dos instrumentados pode mostrar "Finished 39"
para 38 casos: o teste ignorado por suposição JUnit conta como um evento a mais.
O relatório XML é a referência.

## Ambientes e desempenho

Resultados históricos, medidos nas versões indicadas. Não são requisitos
mínimos, limites garantidos nem benchmarks do código atual.

| Sistema | Ambiente | Versão |
| --- | --- | --- |
| Linux | AppImage no Fedora 45 (Intel i5-13420H), de 96 MB a 2 GB de RAM e de 25% de um núcleo a todos | 0.8.0 |
| Linux | RPM e DEB no Fedora 45, Ubuntu 22.04 e Debian 12, em VM; RPM pela loja do Fedora 45, com **Abrir** | 0.8.0 e 0.8.2 |
| Linux | AppImage extraído no Ubuntu 22.04 e 24.04, Debian 12 e 13, Fedora 43, AlmaLinux 10, openSUSE Leap 15.6 e Arch | 0.8.0 |
| Windows | Windows 11 26H2 em VM, instalação limpa, com 4 GB e 4 núcleos e com 2 GB e 2 núcleos | 0.8.1 |
| Processadores antigos | Emulação de Opteron G1, Conroe, Nehalem e Haswell | 0.8.0 |
| Android | Emuladores Android 8 e 9; Android 12, 15 e 16; Android 15 com páginas de 16 KB | 0.8.0, 0.8.1 e 0.6.0 |
| Interface web | Chromium com processador até 20 vezes mais lento e até 20.000 itens | 0.8.1 |

Os vídeos de teste são do filme livre Big Buck Bunny. Os registros não informam
repetição e dispersão de todas as medidas, e os tempos de rede dependem da origem.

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
| Conversão para MP3 | 41 vezes mais rápida que a duração com um núcleo; 16 com metade; 6 com um quarto |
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

Baixar 288 MB em 1080p levou cerca de 1 minuto num núcleo. Com 1 GB de RAM,
consulta e download funcionaram, com preparo de alguns minutos. O emulador
desenha a tela por software; a fluidez medida nele não vale para um aparelho.

### Situações adversas

| Situação provocada | Computador | Android |
| --- | --- | --- |
| Fechar a janela durante o download | Continua | Continua até o fim |
| Encerrar o programa ou o processo à força | **Interrompido** ao reabrir | **Interrompido** ao reabrir |
| Reiniciar no meio | **Interrompido**, pelas suítes | **Interrompido** |
| Cortar a internet | Falha com o motivo, pelas suítes | Falha com o motivo |
| Tela apagada, com economia profunda de energia (Doze) | — | Concluiu (Android 15, modo `IDLE`) |
| Passar do limite de 6 horas do Android 15, reduzido para 60 s | — | **Interrompido**, "pelo Android" |
| Disco quase cheio | "Espaço insuficiente" | Pelas suítes |
| Marcador de execução vazio ou corrompido | Abre; **Interrompido** | Não se aplica |
| Lista de downloads zerada ou cortada | Abre, guarda a antiga e avisa | Pelas suítes |
| Pasta de downloads ausente | Abre e avisa | Pelas suítes |
| Pasta em exFAT | Recusada, com aviso | Não se aplica |

No Android, os cenários rodaram no 8, no 9 e no 12; no 15, todos menos tirar dos
recentes; no 16, encerrar à força, forçar parada e o limite de 6 horas. O
comportamento esperado está em [Segundo plano](../usuario/segundo-plano.md).

<details>
<summary><strong>Falhas encontradas nos testes da 0.8</strong></summary>

Estavam na 0.8.0, que não foi distribuída, ou em versões de teste; só a última
foi achada na 0.8.1.

| O que a pessoa via | Causa | Correção |
| --- | --- | --- |
| **Windows:** abria na primeira vez e nunca mais | O `atualizacao.json` não era reconhecido, e a pasta de dados era recusada | Arquivo reconhecido; um arquivo a mais não bloqueia uma pasta que já tem o banco |
| **Windows:** abrir "como administrador" uma vez impedia as próximas | O dono da pasta e as permissões excluíam a pessoa sem elevação | Aceita o grupo Administradores no token filtrado e cede a área de trabalho ao usuário |
| **Windows:** mensagem de falha com códigos estranhos | Cores do terminal e pilha de erros na janela | Só a causa é mostrada |
| Depois de uma queda de energia, não abria | Marcador da execução vazio ou cortado | Tratado como interrompido; gravação com `fsync` |
| Com a lista danificada, não abria | Erro do SQLite na abertura | O banco é isolado como `tarefas.sqlite3.ilegivel-…`, com aviso |
| Com o pendrive desconectado, não abria, sem mensagem | Pasta salva inexistente | Abre, explica e retoma quando a pasta volta |
| Conversões longas paravam em computador lento | 10 minutos sem progresso eram vistos como travamento | Só encerra se os arquivos também não mudam; prazos maiores |
| **Windows:** depois de o computador dormir, o download caía | O tempo dormindo contava como inatividade | A suspensão zera a contagem |
| Fechar o programa mostrava "Cancelado" | Estado errado ao encerrar | "Interrompido", com **Tentar novamente** |
| **Linux:** falha ao abrir pelo menu era invisível | A mensagem só saía no terminal | Abre uma página com a explicação |
| **Linux:** não havia como encerrar pela interface | Recurso ausente | **Configurações → Encerrar o MediaFlow** |
| **Windows:** instalador com texto e imagem padrão do NSIS | Páginas sem personalizar | Marca, texto próprio e guia igual às telas |
| **Windows:** encerrar pelo ícone interrompia um download sem perguntar | Só Configurações confirmava | O ícone pergunta, com o mesmo aviso |
| Navegador antigo mostrava uma tela quebrada | Recursos ausentes no navegador | Aviso no topo da página |
| **Android:** a conversão podia parar com a tela apagada (achada na revisão, não reproduzida) | Faltava manter o processador acordado | `PARTIAL_WAKE_LOCK` durante a fila |
| **Linux:** a loja mostrava "mediaflow" com ícone genérico e sem **Abrir** | O RPM e o DEB não traziam a ficha AppStream | Ficha incluída na 0.8.2 |

</details>

<details>
<summary><strong>Como reproduzir</strong></summary>

```bash
python -m pytest -q desktop/tests android/tests
npm test --prefix desktop
# Para incluir o navegador, configure MEDIAFLOW_BROWSER conforme Desenvolvimento.
```

Os limites de memória e processador do Linux usam `systemd-run --user --scope -p
MemoryMax=512M -p CPUQuota=25%`. No emulador, o Doze usa `dumpsys deviceidle
force-idle`, e o limite de 6 horas, `device_config put activity_manager
data_sync_fgs_timeout_duration 60000`. A preparação dos testes Android está em
[Desenvolvimento](desenvolvimento.md#testes-do-android).

</details>

## O que não foi testado

- Outros aparelhos Android físicos e a economia de bateria de cada fabricante.
- Consumo de bateria e aquecimento.
- Windows em ARM e máquinas Windows físicas.
- Placas e processadores antigos reais e discos rígidos lentos.
- Suspensão real do computador durante um download (só nas suítes).
- TV com Android, Chromebook e Android Go.
- Música em segundo plano por horas e durante a economia de energia.

Testou num desses? [Conte como foi](https://github.com/Jczarf/MediaFlow/issues/new/choose).
