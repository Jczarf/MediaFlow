<a href="../../README.md#engenharia"><picture>
  <source media="(max-width: 600px)" srcset="../assets/marca/faixas/engenharia-celular.svg">
  <img src="../assets/marca/faixas/engenharia.svg" width="840" alt="Documentação: Engenharia. Voltar ao índice">
</picture></a>

# Preparar uma versão

O candidato nasce de um commit identificado. Os mesmos binários passam
pela homologação e, depois de conferidos, entram na release junto dos
hashes, das fontes correspondentes e das notas.

1. **Defina a versão.** Confira o [número e a tag](#versionamento).
2. **Gere os pacotes.** Use o [candidato desktop](#candidato-automatizado),
   as receitas de [Linux](#linux-appimage-rpm-e-deb) e [Windows](#windows-instalador-nsis)
   ou o fluxo de [APK e fontes](#android-apk).
3. **Confira os artefatos.** Valide [hashes e assinatura](#integridade-e-assinatura)
   e registre a [homologação](testes.md).
4. **Publique.** Use o [checklist da release](#procedimento-de-publicação)
   para reunir binários, notas e fontes correspondentes.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Versionamento

- Os números abaixo identificam a versão do código em desenvolvimento.
- A branch `main` pode conter mudanças posteriores às tags publicadas, descritas no
  [changelog](../../CHANGELOG.md).
- Os downloads do [README principal](../../README.md#baixar) apontam para os pacotes publicados.
- Quando uma versão for publicada, faça as correções em uma nova versão.

Cada plataforma tem seu número, no formato `MAIOR.MENOR.CORREÇÃO`:

| Plataforma | Fonte do número | Versão |
| --- | --- | --- |
| Computador (Linux e Windows) | [`mediaflow.__version__`](../../desktop/src/mediaflow/__init__.py) | 1.3.0 |
| Android | `versionName` e `versionCode` no [Gradle do app](../../android/app/build.gradle.kts) | 1.4.1 (27) |

- **CORREÇÃO** sobe em correções, inclusive na atualização do yt-dlp ou de
  outro componente incluído.
- **MENOR** sobe em recurso novo, mudança visível ou migração de dados.
- Um número nunca é reaproveitado para um artefato diferente.
- O `versionCode` sobe em toda versão do Android distribuída.
- Nos pacotes Linux, o sufixo `-N` (`0.8.2-1`) é a revisão do empacotamento.

As tags das releases atuais são `computador-v1.3.0` e `android-v1.4.1`.
Cada tag deve apontar para o commit que gerou os pacotes.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## O que vai em cada pacote

O Windows gera um único instalador por release,
`MediaFlow-<versão>-windows-x86_64-Setup.exe`. O nome atende os
atualizadores das versões já distribuídas. A receita empacota o app x64,
com a versão na tag, nos metadados do EXE e no aplicativo.

| Componente | Linux (AppImage, RPM, DEB) | Windows | Android |
| --- | --- | --- | --- |
| Python | Runtime do python-build-standalone | CPython embeddable | Runtime do Chaquopy |
| yt-dlp e yt-dlp-ejs | Wheels do lock Linux | Wheels do lock Windows | Wheels fixadas no Gradle |
| FFmpeg e FFprobe | Executáveis com bibliotecas LGPL compartilhadas, sem TLS | Executáveis com DLLs LGPL e TLS pelo Schannel | Executável próprio, sem FFprobe |
| LAME | Biblioteca compartilhada | DLL | Biblioteca estática ligada ao FFmpeg |
| Runtime JavaScript | Node.js | Node.js | QuickJS-NG |

Confira os [arquivos que definem as versões e hashes](desenvolvimento.md#onde-cada-versão-é-definida),
os [requisitos por sistema](../usuario/compatibilidade.md) e a
[homologação por versão](testes.md).

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Candidato automatizado

O workflow [Candidato desktop](../../.github/workflows/candidato-desktop.yml)
roda a CI e monta os quatro pacotes desktop. Escolha a execução conforme
o histórico de releases **deste repositório**:

| Cenário | Como executar | O que a matriz Linux valida |
| --- | --- | --- |
| **Primeira publicação** | Acione manualmente com `primeira_publicacao`. A verificação exige que o repositório não tenha releases. | Instalação limpa e remoção. Se houver instaladores históricos de outro repositório, valide a migração separadamente. |
| **Atualização** | Acione com push em `release/desktop-*` ou manualmente. A base padrão é a última release desktop estável. No disparo manual, `versao_anterior` e `revisao_anterior` escolhem a base. | Instalação limpa, remoção e atualização com persistência de dados. |

O conjunto `candidato-desktop` contém quatro instaladores, dois arquivos
de fontes, arquivos `.sha256` individuais e `SHA256SUMS`. O
[verificador do candidato](../../packaging/conferir-candidato.py) grava
em `CANDIDATO.txt` o commit, a versão e `status=homologacao-pendente`.
Depois de extrair, restaure a permissão executável do AppImage com `chmod +x`.

Teste os binários exatos no Windows e em uma sessão gráfica real.
O workflow termina com o candidato. A aprovação, a tag e a publicação
seguem o [procedimento de publicação](#procedimento-de-publicação).

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Reprodução dos builds

As receitas fixam versões e conferem o SHA-256 de cada insumo. Builds
feitos do mesmo commit com os mesmos insumos devem ser funcionalmente
equivalentes. Datas, ordem de arquivos e otimizações ainda podem mudar
os hashes dos binários.

1. **Prepare o ambiente.** Use Linux x86_64 descartável, com a árvore
   limpa no commit aprovado na CI e um diretório de saída novo.
2. **Registre a origem.** Anote o hash do commit e da árvore, as versões
   das ferramentas, os insumos e o SHA-256 dos quatro pacotes desktop.
3. **Confira o código embarcado.** Veja o procedimento de
   [inspeção do instalador Windows](#instalador). No Linux, a receita de
   RPM e DEB recusa o AppImage se seus módulos diferirem do checkout.
4. **Confira o motor.** O FFmpeg guarda a linha de configuração no
   binário. Use caminhos relativos e procure vestígios do ambiente com
   `strings`. Inclua a [fonte correspondente](../transparencia/licencas.md#ffmpeg-e-lame-obrigações),
   a receita e as licenças na publicação.

<details>
<summary><strong>Montar um ambiente descartável sem Docker</strong></summary>

As receitas podem rodar sem Docker nem Podman, em
sistemas de arquivos raiz oficiais executados como root num namespace de
usuário:

- Ubuntu Base 22.04.5 (`cdimage.ubuntu.com/ubuntu-base`, SHA-256 da lista
  oficial);
- `debian:12` e `fedora:45` do Docker Hub, baixados pela API do registro,
  com o SHA-256 da camada conferido.

```bash
export R=/caminho/do/rootfs   # sistema de arquivos raiz extraído
mkdir -p "$R/src" "$R/dev" "$R/proc"
unshare --map-auto --map-root-user --mount --pid --fork \
  bash -c 'mount --rbind /dev "$R/dev"; mount -t proc proc "$R/proc";
           mount --bind "$PWD" "$R/src"; chroot "$R" /bin/bash -c "cd /src && exec bash"'
```

(`--map-auto` exige faixas em `/etc/subuid` e `/etc/subgid`.) A rede é a
do hospedeiro; copie `/etc/resolv.conf` para dentro, substituindo o link
simbólico do Ubuntu. Isso basta para compilar e para testar instalação,
execução e atualização, mas não testa sessão gráfica, FUSE nem integração
com o ambiente de trabalho.

</details>

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Linux (AppImage, RPM e DEB)

### Ambiente

Ubuntu 22.04.5 x86_64 descartável: a glibc 2.35 dele define o mínimo
suportado pelos pacotes. Pacotes necessários:

```bash
apt-get install --no-install-recommends curl ca-certificates xz-utils file gcc make nasm pkg-config libc6-dev python3
```

### AppImage

Na raiz do projeto:

```bash
./packaging/linux/construir.sh dist/
(cd dist && sha256sum -c ./*.sha256)
```

A receita:

1. instala o Python 3.14 do python-build-standalone e as wheels de
   `packaging/linux/requirements-x86_64.lock` (com hash)
2. copia o pacote `mediaflow` do checkout e inclui o Node.js
3. compila FFmpeg e LAME como bibliotecas compartilhadas privadas
   (`packaging/linux/compilar-midias.sh`)
4. gera `MediaFlow-<versão>-linux-x86_64.AppImage` e
   `MediaFlow-<versão>-codigo-ffmpeg-lame.tar.gz`, cada um com seu `.sha256`

Para construir sem rede, aponte as variáveis abaixo. Os hashes são conferidos do mesmo jeito.

| Variável | Pasta com |
| --- | --- |
| `MEDIAFLOW_INSUMOS` | Os arquivos de `packaging/linux/fontes-x86_64.txt` e `fontes-midias.txt` |
| `MEDIAFLOW_WHEELS` | As wheels do lock |

### RPM e DEB

Num ambiente com `rpmbuild` e `dpkg-deb` (por exemplo, Fedora com
`rpm-build dpkg`), a partir do AppImage da mesma versão e do seu
`.sha256`:

```bash
versao=$(PYTHONPATH=desktop/src python3 -c "from mediaflow import __version__; print(__version__)")
./packaging/linux/construir-nativos.sh "dist/MediaFlow-$versao-linux-x86_64.AppImage" dist/ 1
(cd dist && sha256sum -c ./*.sha256)
```

A receita reaproveita o Python, o motor e os módulos do AppImage, confere
se o código embarcado corresponde ao checkout e registra o lançador
(`/usr/bin/mediaflow`), o atalho e o ícone. O último argumento é a revisão do empacotamento
(por exemplo, `0.6.2-1`).

### Validação

O `validar.py` testa dependências, a chamada ao navegador padrão, a
sessão, a interface e o reinício, com dados temporários. Ele roda com o
Python do ambiente; o pacote usa o seu próprio.

```bash
versao=$(PYTHONPATH=desktop/src python3 -c "from mediaflow import __version__; print(__version__)")
python3 packaging/linux/validar.py "dist/MediaFlow-$versao-linux-x86_64.AppImage" --versao "$versao"
python3 packaging/linux/validar.py /usr/bin/mediaflow --versao "$versao" --nativo   # depois de instalar RPM ou DEB
```

Num desktop com FUSE, valide também com `--fuse` e abra o arquivo pelo
gerenciador para conferir a sessão no navegador real.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Windows (instalador NSIS)

### Ambiente

Linux x86_64 descartável com glibc 2.38 ou mais recente (exigência do
`makensis` usado pela receita) e `GLIBCXX_3.4.31`. Num
Fedora 45, instale:

```bash
dnf install python3-pip gcc make binutils curl patch unzip tar xz 7zip
```

### Instalador

```bash
python3 -m venv build/windows-venv
MEDIAFLOW_PYTHON="$PWD/build/windows-venv/bin/python" bash packaging/windows/construir.sh dist
(cd dist && sha256sum -c ./*.sha256)
```

- **Programa e runtime.** A receita usa o Python 3.14 embeddable, instala
  as wheels com os hashes de `packaging/windows/requirements-x86_64.lock`,
  inclui o Node.js e compila o lançador `MediaFlow.exe` a partir de `lancador.c`.
- **Motor de mídia.** `packaging/windows/compilar-midias.sh` usa LLVM-MinGW
  para compilar FFmpeg e LAME como DLLs, com TLS pelo Schannel e o patch
  `lame-exportacao.patch`.
- **Saídas.** O NSIS gera `MediaFlow-<versão>-windows-x86_64-Setup.exe`. A receita gera também
  `MediaFlow-<versão>-windows-codigo-ffmpeg-lame.tar.gz` e o `.sha256` de cada saída. Confira a
  [assinatura dos artefatos](#integridade-e-assinatura).
- **32 e 64 bits.** O instalador é de 32 bits para poder exibir um diagnóstico em sistemas
  incompatíveis. O programa instalado é x64.

#### Inspecionar o instalador no Linux

```bash
versao=$(PYTHONPATH=desktop/src python3 -c "from mediaflow import __version__; print(__version__)")
7z x "dist/MediaFlow-$versao-windows-x86_64-Setup.exe" -obuild/extracao
```

A CI compara `.mediaflow-preparo/runtime/Lib/site-packages/mediaflow`,
extraído do pacote, com o código do checkout.

### Atualização e recuperação no Windows

Conclua os downloads, encerre o MediaFlow e reserve espaço para os
binários das duas versões.

| O que fica guardado | Local padrão |
| --- | --- |
| Programa | `%LOCALAPPDATA%\Programs\MediaFlow` |
| Histórico e configurações | `%LOCALAPPDATA%\MediaFlow` |
| Mídias | `%LOCALAPPDATA%\MediaFlow\downloads`, ou o destino escolhido |

> [!IMPORTANT]
> Copie o banco antes de atualizar. A 1.2.0 migra para o schema 9, que a
> 1.1.0 recusa sem alterar. Para voltar a uma versão anterior, restaure
> também um banco compatível. A 1.3.0 migra para o schema 10, que a 1.2.0
> recusa. Consulte as [migrações do SQLite](arquitetura.md#schema-e-migrações).

#### Como a troca acontece

1. **Preparar.** O [instalador NSIS](../../packaging/windows/instalador.nsi)
   extrai e verifica os novos componentes em `.mediaflow-preparo`.
2. **Substituir.** Ele move os componentes antigos para
   `.mediaflow-anterior` e os novos para o local definitivo por
   renomeação no mesmo volume. A troca cobre `runtime`, `bin`, `licencas`,
   os dois lançadores e o desinstalador. Os demais arquivos da raiz
   permanecem onde estavam.
3. **Arquivar.** Após registrar a instalação, o instalador move a cópia
   anterior para `%LOCALAPPDATA%\Programs\MediaFlow-recuperacao-<versão>-<número>`.
   O nome é exclusivo e as cópias arquivadas permitem instalar novamente
   ou desinstalar.

#### Quando o instalador pede recuperação

Se uma renomeação falhar, o instalador tenta restaurar os componentes
que já foram movidos. A mensagem final orienta o próximo passo.

- **A instalação anterior foi restaurada.** Encerre o MediaFlow e tente de novo.
- **A nova versão foi instalada, mas a cópia anterior não pôde ser
  arquivada.** A cópia permanece em `.mediaflow-anterior`.
- **A recuperação, o registro ou o atalho ficaram incompletos.**
  Preserve as pastas indicadas no aviso e os dados locais.

> [!WARNING]
> Se `.mediaflow-preparo` ou `.mediaflow-anterior` ficarem na
> instalação, a próxima instalação ou desinstalação será bloqueada.
> Se a troca ficou incompleta, aguarde a recuperação antes de abrir o app.

<details>
<summary><strong>Como tratar uma pasta deixada por um instalador antigo</strong></summary>

A presença de `.mediaflow-anterior` por si só não identifica o
resultado da operação. Preserve as pastas, confira os componentes e,
se precisar, restaure a partir de uma cópia compatível ou reinstale com
assistência. Remova cópias já arquivadas só depois de conferir o
programa e os dados.

</details>

### Validação no Windows

Use uma conta comum em uma VM Windows 10 (1809 ou mais recente) ou
Windows 11 x64 descartável.

#### Instalação, interface e remoção

1. Execute [`validar.ps1`](../../packaging/windows/validar.ps1) com
   `-Etapa Instalar -Instalador <arquivo>` para testar o EXE, o atalho,
   o registro e o motor a partir de uma conta limpa.
2. Rode `-Etapa Interface`. Confira na sessão gráfica se o navegador
   padrão abriu o aplicativo com acesso autorizado.
3. Encerre o MediaFlow e rode `-Etapa Remover`. A validação confere a
   remoção do programa e a preservação dos dados.

#### Atualização e recuperação

Em outra conta limpa da VM, passe ao
[roteiro de atualização](../../packaging/windows/validar-atualizacao.ps1)
os instaladores anterior e novo.

```powershell
.\packaging\windows\validar-atualizacao.ps1 `
    -Anterior C:\testes\anterior.exe -Novo C:\testes\novo.exe
```

O roteiro bloqueia o lançador para forçar uma falha de troca, confere a
restauração e tenta novamente. Depois verifica a substituição de
dependências obsoletas, a preservação de dados e de cópias arquivadas e o
bloqueio quando há recuperação pendente.

> [!NOTE]
> Compilar com NSIS e extrair o EXE no Linux conferem o pacote. Valide as
> renomeações, os bloqueios e a recuperação no Windows.

#### Testes de integração

No checkout, use o [ambiente de desenvolvimento no Windows](desenvolvimento.md#no-windows).
Os testes cobrem bloqueio exclusivo, cancelamento por Job Object,
recuperação após queda, ACL do token e inicialização pelo CLI.

```powershell
.\.venv\Scripts\python.exe -m pytest -q `
    desktop/tests/integration/test_windows.py `
    desktop/tests/integration/test_download_integracao.py
```

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Android (APK)

### Ambiente

Testado em Fedora 45 x86_64:

| Ferramenta | Versão |
| --- | --- |
| JDK | 17 (Temurin 17.0.21.1) |
| Gradle | 8.13, pelo Wrapper incluído (`./gradlew`, que confere o SHA-256 da distribuição) |
| Android SDK | Platform 36, Build-Tools 36.0.0 |
| NDK | r29 (`29.0.14206865`) |
| CMake e Ninja | os do sistema (CMake 3.31 ou mais recente) |
| Python | 3.15, usado pelo Chaquopy no build (`MEDIAFLOW_BUILD_PYTHON`) |
| Compilador C do host | `cc`, `make`, `curl`, `tar` com xz |

O alvo é o Android 16 (API 36), o mínimo é o Android 8.0 (API 26) e o APK
leva código nativo para `arm64-v8a` e `x86_64`.

### Compilar

Da raiz do projeto, confira a equivalência do documento e da MIT
empacotados com `python3 packaging/gerar-documentos.py --conferir`.

Use um diretório de trabalho próprio para os caches do Gradle, a pasta do
Android e o motor: fora do repositório ou em `build/`, que o Git ignora. Prefira
um caminho sem espaços; os scripts do `sdkmanager` falham quando o SDK ou o JDK
ficam num diretório com espaços.

```bash
lab="$HOME/mediaflow-android"   # ou outro diretório de sua escolha
mkdir -p "$lab"/{fontes,tmp,home}
export JAVA_HOME=/caminho/do/jdk-17 ANDROID_HOME=/caminho/do/android-sdk
export TMPDIR="$lab/tmp" GRADLE_USER_HOME="$lab/gradle" ANDROID_USER_HOME="$lab/home/.android"

# 1. Motor nativo (alguns minutos)
bash packaging/android/compilar-midias.sh "$ANDROID_HOME/ndk/29.0.14206865" "$lab/fontes" "$lab/motor"

# 2. APK, testes e lint
cd android
export MEDIAFLOW_ANDROID_MOTOR="$lab/motor/nativos" MEDIAFLOW_BUILD_PYTHON=/caminho/do/python3.15
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

O script baixa os fontes de FFmpeg 9.1, LAME 3.100 e QuickJS-NG 0.12.0
e confere o SHA-256 de cada pacote. O [Gradle do app](../../android/app/build.gradle.kts)
confere os executáveis em `motor/nativos/<abi>/` nas duas ABIs e as três
licenças em `motor/licencas/`. Termos e licença MIT entram em `assets/documentos/`.

> [!NOTE]
> `app/build/outputs/apk/debug/app-debug.apk` permite depuração e usa a
> chave de `ANDROID_USER_HOME`. Em um ambiente novo, a chave muda. Use
> [a chave de distribuição](#assinatura-do-android) ao produzir um APK
> para atualizar instalações da release.

### Arquivo de fontes do motor

Separe os arquivos abaixo em `MediaFlow-<versão>-android-fontes-motor/`.

- os três pacotes de `$lab/fontes` e as licenças de `$lab/motor/licencas`
- a pasta `packaging/android` e `packaging/linux/fontes-midias.txt`
- um `README.md` com a versão, o commit e o comando exato
- `BINARIOS.sha256` com os hashes dos quatro executáveis

**Empacotar.** Gere o `.tar.gz` com
`tar --sort=name --owner=0 --group=0 --numeric-owner` para normalizar
usuário e grupo no arquivo. Gere o `.sha256` ao lado.

**Recompilar.** Extraia o pacote e use o NDK r29 e um diretório de saída
sem espaços. Confira o binário recompilado para cada ABI.

**Testar a religação.** Em uma cópia das fontes, altere o LAME, recompile
a biblioteca estática e ligue o FFmpeg de novo. Distribua as fontes originais
correspondentes ao APK.

### Verificações do APK

```bash
bt=$ANDROID_HOME/build-tools/36.0.0
$bt/aapt2 dump badging app.apk | grep -E "^package|native-code|debuggable"
$bt/aapt2 dump permissions app.apk
$bt/apksigner verify --print-certs app.apk
$bt/zipalign -c -P 16 -v 4 app.apk | tail -1          # alinhamento do ZIP para páginas de 16 KB
python packaging/android/conferir-elf.py app.apk
python packaging/android/conferir-pacote.py app.apk fontes-motor.tar.gz
unzip -p app.apk lib/x86_64/libmf_ffmpeg.so | strings -a | grep -c /home/   # deve ser 0
```

Alinhamento do ZIP, alinhamento dos segmentos ELF e funcionamento no
aparelho são verificações diferentes. Compilar para `arm64-v8a` não
comprova que o app roda em ARM64.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Integridade e assinatura

- O **checksum** (SHA-256) mostra que o arquivo é idêntico ao publicado. Não
  prova quem o publicou.
- A **assinatura digital** vincula o arquivo a uma chave do autor.

| Artefato | Assinatura |
| --- | --- |
| APK | Chave definitiva do MediaFlow, esquema v2 ou mais recente; impressão digital abaixo |
| Instalador Windows (releases publicadas) | Nenhuma (Authenticode); o SmartScreen pode avisar |
| AppImage, RPM, DEB (releases publicadas) | Nenhuma; confira o SHA-256 |

Impressão SHA-256 do certificado do APK (`apksigner verify --print-certs`):

```text
d3ad6ea011d963462907b622b0dbeda1863a45861fcdcee81863260ec56bcfa9
```

> [!WARNING]
> Não desative o SmartScreen, o Play Protect nem o antivírus. No Windows, o
> aviso tem a opção **Mais informações → Executar assim mesmo**.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Assinatura do Android

> [!CAUTION]
> Perder a chave é irreversível. Guarde-a com a senha em dois lugares
> independentes, fora do repositório.

O fluxo atual de distribuição usa a mesma chave para atualizar a instalação.
Sem a chave e sem mecanismo de rotação de assinatura preparado, não é possível
distribuir uma atualização compatível; desinstalar remove os registros privados.

A chave fica num `.jks` descrito por um `assinatura.properties`:

```properties
storeFile=/caminho/absoluto/mediaflow-release.jks
storePassword=...
keyAlias=mediaflow
keyPassword=...
```

```bash
cd android
MEDIAFLOW_ASSINATURA=/caminho/assinatura.properties ./gradlew :app:assembleRelease
$ANDROID_HOME/build-tools/36.0.0/apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
```

Sem `MEDIAFLOW_ASSINATURA`, o APK sai sem assinatura e não instala. Um fork
deve usar chave e `applicationId` próprios.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Atualizações

O aplicativo abre no navegador a página da versão ou o arquivo da release. Cada versão é um pacote
completo, que também leva o yt-dlp. O passo a passo está no
[guia de atualização](../usuario/uso.md#atualização-e-desinstalação).

### Como o aviso escolhe a versão

O [desktop](../../desktop/src/mediaflow/services/infraestrutura/atualizacao.py) e o
[Android](../../android/app/src/main/java/com/mediaflow/android/sistema/Atualizacao.kt) consultam as 30
releases públicas mais recentes.

| App | Tag procurada | Consulta automática, após o aceite e com o aviso ativo |
| --- | --- | --- |
| Computador 1.3.0 | `computador-vX.Y.Z` | Até uma tentativa por execução do servidor local |
| Android 1.4.1 | `android-vX.Y.Z` | Até uma tentativa por sessão de abertura. A sessão dura até o encerramento da atividade principal e sobrevive à rotação |

- Cada um seleciona a maior versão publicada que supere a instalada, excluindo pré-lançamentos e
  rascunhos.
- Uma falha consome a tentativa automática. A verificação manual independe desse limite.
- Uma release retirada deixa de ser oferecida após nova consulta bem-sucedida.
- O banco migra sozinho para a versão nova. Uma versão antiga recusa um banco mais novo em vez de
  corrompê-lo.

### Para o aviso funcionar

- Use exatamente esse formato de tag e os nomes de arquivo gerados.
- No Windows, a receita gera `MediaFlow-<versão>-windows-x86_64-Setup.exe`. O verificador também
  reconhece `MediaFlow-Windows.exe` e o prefere se os dois estiverem presentes.
- Escreva as novidades em itens curtos na seção `## Destaques` das notas. A tela usa até seis itens, de
  até 180 caracteres cada.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Procedimento de publicação

1. Feche CHANGELOG, versões e riscos de segurança; confira a CI do commit.
2. No desktop, use o workflow [Candidato desktop](#candidato-automatizado) e confira quatro binários, dois arquivos de fontes, SHA-256 e origem. No Android, [construa o APK](#android-apk), [assine a release](#assinatura-do-android) e gere o arquivo de fontes do motor.
3. Homologue os instaladores exatos, incluindo atualização, remoção e
   recuperação de dados. Registre os resultados e os limites em [Testes e homologação](testes.md).
4. Confira licenças, fontes correspondentes, ausência de dados pessoais
   nos pacotes e política de assinatura. Para Android, confira também
   o APK com `apksigner`.
5. Com aprovação, integre o código testado e crie a tag no commit
   correspondente. Prepare a release em rascunho, com notas, binários,
   hashes e fontes exigidos pelas licenças.
6. Confira os downloads e hashes do rascunho, publique e atualize somente
   os botões e links da plataforma lançada no README. Confirme links,
   aviso de atualização e documentação. Nunca substitua uma versão publicada.

<p align="center"><picture><source media="(max-width: 600px)" srcset="../assets/marca/faixas/divisor-celular.svg"><img src="../assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

**Veja também**

[![Testes e homologação: resultados por versão](../assets/marca/cartoes/testes.svg)](../engenharia/testes.md)
[![Licenças: código próprio e de terceiros](../assets/marca/cartoes/licencas.svg)](../transparencia/licencas.md)
[![Histórico de mudanças: alterações por versão](../assets/marca/cartoes/historico.svg)](../../CHANGELOG.md)
