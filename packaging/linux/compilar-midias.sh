#!/usr/bin/env bash
# Compila os utilitários separados do MediaFlow e suas bibliotecas compartilhadas.
set -euo pipefail
if [[ $# != 2 ]]; then
    printf 'Uso: %s DIRETÓRIO_DOS_TARBALLS DIRETÓRIO_DE_SAÍDA\n' "$0" >&2
    exit 2
fi

receita=$(CDPATH='' cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
origem=$(CDPATH='' cd -- "$1" && pwd)
mkdir -p -- "$2"
destino=$(CDPATH='' cd -- "$2" && pwd)
trabalho=$(mktemp -d)
trap 'rm -rf -- "$trabalho"' EXIT
jobs=${MEDIAFLOW_JOBS:-$(getconf _NPROCESSORS_ONLN)}
lame="$trabalho/lame"
ffmpeg="$trabalho/ffmpeg"
mkdir -p "$lame" "$ffmpeg"
while read -r hash nome _; do
    printf '%s  %s\n' "$hash" "$origem/$nome" | sha256sum --check --status
done < "$receita/fontes-midias.txt"
tar --strip-components=1 -xzf "$origem/lame_3.100.orig.tar.gz" -C "$lame"
tar --strip-components=1 -xJf "$origem/ffmpeg-9.1.tar.xz" -C "$ffmpeg"

(
    cd -- "$lame"
    ./configure --prefix=/usr --disable-frontend --disable-static --enable-shared
    make -j "$jobs"
    make DESTDIR="$trabalho/dependencias" install
)
libs="$trabalho/dependencias/usr/lib"
(
    cd -- "$ffmpeg"
    # Caminhos relativos: a linha do configure fica gravada nos binários.
    ./configure --prefix=/usr --disable-autodetect --disable-doc --disable-debug \
        --disable-ffplay --disable-static --enable-shared --enable-libmp3lame \
        --extra-cflags="-I../dependencias/usr/include" \
        --extra-ldflags="-L../dependencias/usr/lib"
    make -j "$jobs"
    make DESTDIR="$trabalho/dependencias" install
)

mkdir -p "$destino/bin" "$destino/lib" "$destino/licencas"
install -m755 "$trabalho/dependencias/usr/bin/ffmpeg" "$trabalho/dependencias/usr/bin/ffprobe" "$destino/bin/"
# Somente os SONAMEs e arquivos versionados usados em tempo de execução.
cp -a "$libs"/*.so.* "$destino/lib/"
install -m644 "$ffmpeg/COPYING.LGPLv2.1" "$destino/licencas/FFmpeg-LGPL-2.1"
install -m644 "$lame/COPYING" "$destino/licencas/LAME-LGPL"
