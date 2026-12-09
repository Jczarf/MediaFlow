<sub>[Documentação](../README.md) › Engenharia</sub>

# Compilação

Como gerar os pacotes de Linux, Windows e Android a partir do código.

## Princípios comuns

- **Insumos com hash.** Cada receita baixa versões fixas (runtimes,
  wheels Python, fontes de FFmpeg, LAME e QuickJS-NG) e recusa qualquer
  arquivo cujo SHA-256 não confira com as listas em `packaging/`.
- **Árvore limpa.** Um pacote para distribuição é gerado a partir de um
  commit identificado, sem alterações locais.
- **Ambiente descartável.** As receitas do computador rodam num Linux
  x86_64 descartável, não na máquina pessoal.
- **Sem caminhos da máquina.** O FFmpeg grava a linha do `configure` no
  executável; as receitas passam ferramentas pelo `PATH` e diretórios
  como caminhos relativos. Confira depois de cada build:
  `strings -a <binário> | grep /home/` não deve encontrar nada.
- **Fontes correspondentes.** Cada pacote sai acompanhado do arquivo com
  os fontes de FFmpeg e LAME (e QuickJS-NG no Android), a receita e as
  licenças. Ele precisa ser publicado junto (obrigação da LGPL; ver
  [licencas.md](../transparencia/licencas.md)).

### Candidato automatizado

O workflow **Candidato desktop** usa a CI e gera os quatro pacotes.
Um push em `release/desktop-*` dispara a homologação, com seleção da
última release desktop estável anterior. Também é possível informar
manualmente a versão e a revisão RPM/DEB (para 1.0.0: 0.8.2 e 1),
quando o workflow estiver na branch padrão. Para a primeira publicação em
um repositório vazio, habilite `primeira_publicacao`: a matriz valida instalação
limpa e remoção; a atualização a partir de instaladores históricos deve ser
validada à parte com os pacotes preservados.

A matriz Linux testa instalação limpa, atualização, migração e remoção.
O artefato `candidato-desktop` contém quatro instaladores, dois arquivos
de fontes, hashes e `CANDIDATO.txt` com o commit de origem. Ao extrair,
restaure a permissão executável do AppImage com `chmod +x`.

O workflow não cria tags, assina ou publica releases. Segurança, testes
Windows e aprovação dos binários exatos continuam necessários; contêineres
não substituem testes de integração gráfica.

### Ambientes descartáveis sem Docker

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

## Linux (AppImage, RPM e DEB)

### Ambiente

Ubuntu 22.04.5 x86_64 descartável: a glibc 2.35 dele define o mínimo
suportado pelos pacotes. Pacotes necessários:

```bash
apt-get install --no-install-recommends curl ca-certificates xz-utils file gcc make nasm pkg-config libc6-dev
```

### AppImage

Na raiz do projeto:

```bash
./packaging/linux/construir.sh dist/
(cd dist && sha256sum -c ./*.sha256)
```

A receita instala o Python 3.14 do python-build-standalone e as wheels de
`packaging/linux/requirements-x86_64.lock` (com hash), copia o pacote
`mediaflow` do checkout, inclui o Node.js, compila FFmpeg e LAME como
bibliotecas compartilhadas privadas (`packaging/linux/compilar-midias.sh`)
e gera `MediaFlow-<versão>-linux-x86_64.AppImage` e
`MediaFlow-<versão>-codigo-ffmpeg-lame.tar.gz`, cada um com seu `.sha256`.

Para construir sem rede, aponte `MEDIAFLOW_INSUMOS` para uma pasta com os
arquivos de `packaging/linux/fontes-x86_64.txt` e `fontes-midias.txt`, e
`MEDIAFLOW_WHEELS` para as wheels do lock; os hashes são conferidos do
mesmo jeito.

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

## Windows (instalador NSIS)

### Ambiente

Linux x86_64 descartável com glibc 2.38 ou mais recente (exigência do
`makensis` usado pela receita) e `GLIBCXX_3.4.31`. Num
Fedora 45, instale:

```bash
dnf install python3-pip gcc make binutils curl patch unzip tar xz
```

### Instalador

```bash
bash packaging/windows/construir.sh dist
```

A receita usa o Python 3.14 embeddable, instala as wheels Windows de
`packaging/windows/requirements-x86_64.lock` com hash, inclui o Node.js, compila FFmpeg
e LAME como DLLs com o LLVM-MinGW (TLS pelo Schannel;
`packaging/windows/compilar-midias.sh`, com o patch `lame-exportacao.patch`), compila o
lançador `MediaFlow.exe` (`lancador.c`) e gera, com o NSIS,
`MediaFlow-<versão>-windows-x86_64-Setup.exe` e
`MediaFlow-<versão>-windows-codigo-ffmpeg-lame.tar.gz`, com os `.sha256`.

O instalador sai sem assinatura Authenticode. O executável do instalador é de 32 bits,
para abrir em qualquer Windows e explicar quando o sistema não serve; o programa
instalado é x64.

Para inspecionar o instalador sem o Windows, extraia-o com o 7-Zip
(`7z x MediaFlow-1.0.0-windows-x86_64-Setup.exe`): o conteúdo é a pasta da instalação.

### Atualização e recuperação no Windows

A atualização prepara os novos arquivos em
`%LOCALAPPDATA%\Programs\MediaFlow\.mediaflow-preparo` antes de substituir
os componentes gerenciados. Encerre o aplicativo e conclua os downloads
antes de instalar. As pastas `runtime`, `bin`, `licencas` e os três arquivos
de programa são trocados por renomeação no mesmo volume; os componentes
anteriores ficam em `.mediaflow-anterior`. Arquivos na raiz que não fazem
parte desses componentes não são removidos. O diretório de dados padrão,
`%LOCALAPPDATA%\MediaFlow`, não é alterado pelo instalador.

Se uma troca falhar, o instalador tenta devolver os componentes anteriores. Se houver
uma interrupção, falha na recuperação ou uma cópia anterior ainda presente, a próxima
instalação ou desinstalação é bloqueada para não sobrescrever a evidência. Não execute o
programa se a troca estiver incompleta.

Preserve as duas pastas e os dados locais em um lugar seguro; verifique os componentes
e, se necessário, restaure o ambiente a partir de um backup compatível ou reinstale com
assistência. Um banco SQLite migrado para o schema 8 não pode ser aberto por uma versão
anterior que só suporte o schema 7 ou inferior. Preserve um backup do banco anterior
antes de atualizar; restaurar apenas os binários não reverte a migração.

Depois de registrar a instalação, o instalador renomeia a cópia para
`%LOCALAPPDATA%\Programs\MediaFlow-recuperacao-<versão>-<número>`. Cada
arquivo de recuperação tem um nome exclusivo; nenhum backup anterior é
sobrescrito ou apagado. A cópia de uma operação incompleta permanece
protegida em `.mediaflow-anterior`; não é possível inferir a conclusão
de operações feitas por instaladores antigos apenas pela existência da
pasta. Confira o novo programa e preserve os dados antes de remover
cópias de que não precisa. Evite guardar mídias ou dados de trabalho em
pastas de binários. A preparação exige espaço para dois conjuntos.

O roteiro `packaging/windows/validar-atualizacao.ps1` exercita uma
instalação anterior, uma tentativa com o lançador bloqueado, a
recuperação, a substituição de dependências obsoletas e a preservação
de dados, em uma conta descartável. Execute com os dois instaladores:

```powershell
.\packaging\windows\validar-atualizacao.ps1 -Anterior C:\testes\anterior.exe -Novo C:\testes\novo.exe
```

A compilação NSIS e a extração do pacote em Linux não validam o
comportamento de renomeação, bloqueios e recuperação no Windows.

### Validação no Windows

Numa VM Windows 10 (1809 ou mais recente) ou 11 x64 descartável, `packaging/windows/validar.ps1`
repete as etapas `Instalar`, `Interface` e `Remover` com uma conta comum.
Passe o caminho do instalador em `-Instalador` na primeira etapa e
confira a abertura autorizada do navegador na segunda. Rode também os
testes do Windows com o runtime instalado:

```powershell
.\.venv\Scripts\python.exe -m pytest -q desktop/tests/integration/test_windows.py desktop/tests/integration/test_download_integracao.py
```

Eles cobrem bloqueio exclusivo, cancelamento de descendentes por Job
Object, recuperação após queda, ACL do token e inicialização pelo CLI.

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

O script do motor baixa os fontes de FFmpeg 9.1, LAME 3.100 e QuickJS-NG
0.12.0, confere o SHA-256 de cada um e grava os executáveis em
`motor/nativos/<abi>/` e as licenças em `motor/licencas/`. O Gradle
recusa o build se algum executável estiver faltando.

A receita inclui os termos e a MIT em `assets/documentos/`.

O resultado, `app/build/outputs/apk/debug/app-debug.apk`, é de
**desenvolvimento**: assinado com a chave de depuração de
`ANDROID_USER_HOME`, que muda a cada ambiente novo, e `debuggable`. Um APK de desenvolvimento só atualiza outro com assinatura compatível;
a chave de depuração normalmente difere da chave de distribuição. O APK de distribuição, com a chave
definitiva, está descrito em
[distribuicao.md](distribuicao.md#assinatura-do-android).

### Arquivo de fontes do motor

Junte num diretório `MediaFlow-<versão>-android-fontes-motor/` os três pacotes de
`$lab/fontes`, as licenças de `$lab/motor/licencas`, a pasta `packaging/android`,
`packaging/linux/fontes-midias.txt` e um `README.md` com a versão, o commit e o comando
exato. Inclua `BINARIOS.sha256` com os hashes dos quatro executáveis.

Gere o `.tar.gz` com `tar --sort=name --owner=0 --group=0 --numeric-owner` para
neutralizar os metadados de usuário e grupo do arquivo externo. Gere o `.sha256` e teste
a receita a partir do conteúdo extraído, com NDK r29 e diretório de saída sem espaços.
Confira o binário recompilado para cada ABI. Para testar religação, altere o LAME numa
cópia das fontes, recompile a biblioteca estática e ligue de novo o FFmpeg. O pacote
distribuído deve manter as fontes originais correspondentes ao APK.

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
