#!/usr/bin/env bash
# Gere o instalador em um contêiner Linux x86_64 descartável.
set -euo pipefail

if [[ $# != 1 || $(uname -sm) != "Linux x86_64" ]]; then
    printf 'Uso em Linux x86_64: %s DIRETÓRIO_DE_SAÍDA\n' "$0" >&2
    exit 2
fi

pacote=$(CDPATH='' cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
fonte=$(CDPATH='' cd -- "$pacote/../.." && pwd)
codigo="$fonte/desktop/src"
mkdir -p -- "$1"
saida=$(realpath "$1")
trabalho=$(mktemp -d)
trap 'rm -rf -- "$trabalho"' EXIT
app="$trabalho/app"
runtime="$app/runtime"
site="$runtime/Lib/site-packages"
mkdir -p "$site" "$app/bin" "$app/licencas" "$trabalho/"{insumos,llvm,nsis}

while read -r hash nome url; do
    arquivo="$trabalho/insumos/$nome"
    if [[ -n ${MEDIAFLOW_INSUMOS:-} && -f "$MEDIAFLOW_INSUMOS/$nome" ]]; then
        cp -- "$MEDIAFLOW_INSUMOS/$nome" "$arquivo"
    else
        curl --fail --location --silent --show-error --retry 2 --proto '=https' "$url" -o "$arquivo"
    fi
    printf '%s  %s\n' "$hash" "$arquivo" | sha256sum --check --status
done < <(cat "$pacote/fontes-x86_64.txt" "$pacote/fontes-midias.txt")

unzip -q "$trabalho/insumos/python.zip" -d "$runtime"
printf '%s\r\n' 'python314.zip' '.' 'Lib\site-packages' 'import site' > "$runtime/python314._pth"
python=${MEDIAFLOW_PYTHON:-python3}
"$python" -I "$fonte/packaging/gerar-documentos.py" --conferir
install -m644 "$fonte/LICENSE" "$app/licencas/MediaFlow-MIT.txt"
pip_args=()
if [[ -n ${MEDIAFLOW_WHEELS:-} ]]; then
    pip_args=(--no-index --find-links "$MEDIAFLOW_WHEELS")
fi
"$python" -I -m pip --disable-pip-version-check --no-cache-dir install \
    --platform win_amd64 --implementation cp --abi cp314 --python-version 3.14 \
    --only-binary=:all: --require-hashes --no-deps --no-compile --target "$site" \
    "${pip_args[@]}" -r "$pacote/requirements-x86_64.lock"
# Os pontos de entrada produzidos pelo pip foram gerados no host Linux.
rm -rf -- "$site/bin" "$site/Scripts"
tar --exclude='__pycache__' --exclude='*.pyc' -C "$codigo" -cf - mediaflow | tar -C "$site" -xf -
versao=$("$python" -I -c 'import runpy, sys; print(runpy.run_path(sys.argv[1])["__version__"])' "$codigo/mediaflow/__init__.py")

node_raiz=$(unzip -Z1 "$trabalho/insumos/node.zip" | sed -n 's@^\([^/]*\)/node\.exe$@\1@p')
unzip -p "$trabalho/insumos/node.zip" "$node_raiz/node.exe" > "$app/bin/node.exe"
unzip -p "$trabalho/insumos/node.zip" "$node_raiz/LICENSE" > "$app/licencas/Node-LICENSE"
mv -- "$runtime/LICENSE.txt" "$app/licencas/Python-LICENSE"
install -m644 "$pacote/"{terceiros.md,fontes-x86_64.txt,fontes-midias.txt,requirements-x86_64.lock} "$app/licencas/"
sed 's/$/\r/' "$pacote/mediaflow.cmd" > "$app/mediaflow.cmd"

tar --strip-components=1 -xJf "$trabalho/insumos/llvm-mingw.tar.xz" -C "$trabalho/llvm"
install -m644 "$trabalho/llvm/LICENSE.TXT" "$app/licencas/LLVM-LICENSE"
mingw="$trabalho/llvm/bin"
bash "$pacote/compilar-midias.sh" "$trabalho/insumos" "$mingw" "$app"
icone="$codigo/mediaflow/static/favicon.ico"
printf '1 ICON "%s"\n' "$icone" > "$trabalho/icone.rc"
"$mingw/x86_64-w64-mingw32-windres" -O coff "$trabalho/icone.rc" "$trabalho/icone.o"
"$mingw/x86_64-w64-mingw32-clang" -O2 -municode -mwindows -s \
    "$pacote/lancador.c" "$trabalho/icone.o" -lshell32 -o "$app/MediaFlow.exe"

for deb in nsis nsis-common; do
    ar p "$trabalho/insumos/$deb.deb" data.tar.xz | tar -xJ -C "$trabalho/nsis"
done
install -m644 "$trabalho/nsis/usr/share/doc/nsis-common/copyright" "$app/licencas/NSIS-copyright.txt"
instalador="MediaFlow-$versao-windows-x86_64-Setup.exe"
NSISDIR="$trabalho/nsis/usr/share/nsis" "$trabalho/nsis/usr/bin/makensis" \
    -INPUTCHARSET UTF8 "-DAPP=$app" "-DICONE=$icone" "-DVERSAO=$versao" \
    "-DSAIDA=$trabalho/$instalador" "$pacote/instalador.nsi"

fontes="MediaFlow-$versao-windows-codigo-ffmpeg-lame"
mkdir "$trabalho/$fontes"
while read -r _ nome _; do
    cp -- "$trabalho/insumos/$nome" "$trabalho/$fontes/"
done < "$pacote/fontes-midias.txt"
cp -- "$pacote/"{compilar-midias.sh,fontes-midias.txt,lame-exportacao.patch,fontes-x86_64.txt} "$trabalho/$fontes/"
install -m644 "$app/licencas/"{FFmpeg-LGPL-2.1,LAME-LGPL,terceiros.md} "$trabalho/$fontes/"
tar --sort=name --owner=0 --group=0 --numeric-owner \
    -C "$trabalho" -czf "$trabalho/$fontes.tar.gz" "$fontes"
install -m755 "$trabalho/$instalador" "$saida/"
install -m644 "$trabalho/$fontes.tar.gz" "$saida/"
(
    cd -- "$saida"
    sha256sum "$instalador" > "$instalador.sha256"
    sha256sum "$fontes.tar.gz" > "$fontes.tar.gz.sha256"
)
