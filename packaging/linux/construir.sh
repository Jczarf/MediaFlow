#!/usr/bin/env bash
# Gere o AppImage em um contêiner Linux x86_64 descartável.
set -euo pipefail

if [[ $# != 1 || $(uname -sm) != "Linux x86_64" ]]; then
    printf 'Uso em Linux x86_64: %s DIRETÓRIO_DE_SAÍDA\n' "$0" >&2
    exit 2
fi

pacote=$(CDPATH='' cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
fonte=$(CDPATH='' cd -- "$pacote/../.." && pwd)
codigo="$fonte/desktop/src"
mkdir -p -- "$1"
saida=$(CDPATH='' cd -- "$1" && pwd)
trabalho=$(mktemp -d)
trap 'rm -rf -- "$trabalho"' EXIT
appdir="$trabalho/MediaFlow.AppDir"
mkdir -p "$appdir/usr/bin" "$appdir/usr/share/doc/mediaflow" "$trabalho/insumos"

while read -r hash nome url; do
    alvo="$trabalho/insumos/$nome"
    if [[ -n ${MEDIAFLOW_INSUMOS:-} && -f "$MEDIAFLOW_INSUMOS/$nome" ]]; then
        cp -- "$MEDIAFLOW_INSUMOS/$nome" "$alvo"
    else
        curl --fail --location --silent --show-error --retry 2 --proto '=https' "$url" -o "$alvo"
    fi
    printf '%s  %s\n' "$hash" "$alvo" | sha256sum --check --status
done < <(cat "$pacote/fontes-x86_64.txt" "$pacote/fontes-midias.txt")

tar -xzf "$trabalho/insumos/python.tar.gz" -C "$appdir/usr"
python="$appdir/usr/python/bin/python3"
"$python" -I "$fonte/packaging/gerar-documentos.py" --conferir
site=$("$python" -I -c 'import sysconfig; print(sysconfig.get_path("purelib"))')
pip_args=()
if [[ -n ${MEDIAFLOW_WHEELS:-} ]]; then
    pip_args=(--no-index --find-links "$MEDIAFLOW_WHEELS")
fi
"$python" -I -m pip --disable-pip-version-check --no-cache-dir install \
    --only-binary=:all: --require-hashes --no-compile --target "$site" \
    "${pip_args[@]}" -r "$pacote/requirements-x86_64.lock"
# O runtime distribuído não instala nem atualiza wheels.
"$python" -I -m pip --disable-pip-version-check uninstall -y pip
stdlib=$("$python" -I -c 'import sysconfig; print(sysconfig.get_path("stdlib"))')
if [[ $(realpath -- "$stdlib") != "$appdir/usr/python/"* ]]; then
    printf 'Diretório da biblioteca padrão fora do runtime privado.\n' >&2
    exit 1
fi
rm -rf -- "$stdlib/ensurepip"
"$python" -I -c 'import importlib.util; assert all(importlib.util.find_spec(n) is None for n in ("pip", "ensurepip"))'
tar --exclude='__pycache__' --exclude='*.pyc' -C "$codigo" -cf - mediaflow |
    tar -C "$site" -xf -
versao=$("$python" -I -c 'from mediaflow import __version__; print(__version__)')

node=$(basename -- "$trabalho"/insumos/node-*.tar.xz .tar.xz)
tar -xJf "$trabalho/insumos/$node.tar.xz" -C "$trabalho" "$node/bin/node" "$node/LICENSE"
install -m755 "$trabalho/$node/bin/node" "$appdir/usr/bin/node"
install -m644 "$trabalho/$node/LICENSE" "$appdir/usr/share/doc/mediaflow/Node-LICENSE"
install -m644 "$trabalho/insumos/runtime-LICENSE" "$appdir/usr/share/doc/mediaflow/AppImage-runtime-LICENSE"
install -m644 "$fonte/LICENSE" "$appdir/usr/share/doc/mediaflow/MediaFlow-MIT.txt"
install -m644 "$pacote/terceiros.md" "$pacote/fontes-x86_64.txt" "$pacote/requirements-x86_64.lock" "$appdir/usr/share/doc/mediaflow/"
install -m755 "$pacote/AppRun" "$appdir/AppRun"
install -m644 "$pacote/mediaflow.desktop" "$appdir/mediaflow.desktop"
install -m644 "$codigo/mediaflow/static/favicon.svg" "$appdir/mediaflow.svg"
ln -s mediaflow.svg "$appdir/.DirIcon"

chmod +x "$trabalho/insumos/appimagetool.AppImage"
arquivo="MediaFlow-$versao-linux-x86_64.AppImage"
motor="$appdir/usr/libexec/mediaflow-ffmpeg"
"$pacote/compilar-midias.sh" "$trabalho/insumos" "$motor"
for nome in ffmpeg ffprobe; do
    install -m755 "$pacote/ffmpeg-exec" "$appdir/usr/bin/$nome"
done
install -m644 "$pacote/fontes-midias.txt" "$appdir/usr/share/doc/mediaflow/"

fontes="MediaFlow-$versao-codigo-ffmpeg-lame"
mkdir "$trabalho/$fontes"
while read -r _ nome _; do
    cp -- "$trabalho/insumos/$nome" "$trabalho/$fontes/"
done < "$pacote/fontes-midias.txt"
cp -- "$pacote/compilar-midias.sh" "$pacote/fontes-midias.txt" "$trabalho/$fontes/"
cp -r -- "$motor/licencas" "$trabalho/$fontes/"
tar --sort=name --owner=0 --group=0 --numeric-owner \
    -C "$trabalho" -czf "$trabalho/$fontes.tar.gz" "$fontes"
(
    cd -- "$trabalho"
    ARCH=x86_64 APPIMAGE_EXTRACT_AND_RUN=1 "$trabalho/insumos/appimagetool.AppImage" \
        --runtime-file "$trabalho/insumos/runtime-x86_64" "$appdir" "$arquivo"
)
install -m755 "$trabalho/$arquivo" "$saida/$arquivo"
install -m644 "$trabalho/$fontes.tar.gz" "$saida/$fontes.tar.gz"
(
    cd -- "$saida"
    sha256sum "$arquivo" > "$arquivo.sha256"
    sha256sum "$fontes.tar.gz" > "$fontes.tar.gz.sha256"
)
printf 'Artefato: %s/%s\n' "$saida" "$arquivo"
