#!/usr/bin/env bash
# Compila os executáveis e DLLs LGPL do motor para Windows x64.
set -euo pipefail

if [[ $# != 3 ]]; then
    printf 'Uso: %s DIRETÓRIO_DOS_TARBALLS BIN_DO_LLVM_MINGW DIRETÓRIO_DE_SAÍDA\n' "$0" >&2
    exit 2
fi

receita=$(CDPATH='' cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
origem=$(realpath "$1")
export PATH="$(realpath "$2"):$PATH"
mkdir -p -- "$3"
destino=$(realpath "$3")
trabalho=$(mktemp -d)
trap 'rm -rf -- "$trabalho"' EXIT
jobs=${MEDIAFLOW_JOBS:-$(getconf _NPROCESSORS_ONLN)}
alvo=x86_64-w64-mingw32

while read -r hash nome _; do
    printf '%s  %s\n' "$hash" "$origem/$nome" | sha256sum --check --status
done < "$receita/fontes-midias.txt"

mkdir -p "$trabalho/lame" "$trabalho/ffmpeg"
tar --strip-components=1 -xzf "$origem/lame_3.100.orig.tar.gz" -C "$trabalho/lame"
tar --strip-components=1 -xJf "$origem/ffmpeg-9.1.tar.xz" -C "$trabalho/ffmpeg"
patch -d "$trabalho/lame" -p1 < "$receita/lame-exportacao.patch"
# Instalação em DESTDIR com prefixo neutro: o FFmpeg grava a linha do
# configure nos binários, e ela não deve levar caminhos desta máquina.
prefixo="$trabalho/instalado/mediaflow"

(
    cd -- "$trabalho/lame"
    CC="$alvo-clang" AR="$alvo-ar" RANLIB="$alvo-ranlib" STRIP="$alvo-strip" \
        ./configure --build="$(gcc -dumpmachine)" --host="$alvo" --prefix=/mediaflow \
        --disable-frontend --disable-static --enable-shared
    make -j "$jobs"
    make DESTDIR="$trabalho/instalado" install
)
(
    cd -- "$trabalho/ffmpeg"
    ./configure --prefix=/mediaflow --target-os=mingw32 --arch=x86_64 --enable-cross-compile \
        --cross-prefix="$alvo-" --cc="$alvo-clang" --cxx="$alvo-clang++" --host-cc=/usr/bin/gcc \
        --disable-autodetect --disable-doc --disable-debug --disable-x86asm \
        --disable-ffplay --disable-avdevice --disable-static --enable-shared \
        --enable-schannel --enable-libmp3lame \
        --extra-cflags="-I../instalado/mediaflow/include" --extra-ldflags="-L../instalado/mediaflow/lib" \
        || { tail -n 65 ffbuild/config.log >&2; exit 1; }
    make -j "$jobs"
    make DESTDIR="$trabalho/instalado" install
)

mkdir -p "$destino/bin" "$destino/licencas"
install -m644 "$prefixo/bin/"*.dll "$prefixo/bin/ffmpeg.exe" "$prefixo/bin/ffprobe.exe" "$destino/bin/"
install -m644 "$trabalho/ffmpeg/COPYING.LGPLv2.1" "$destino/licencas/FFmpeg-LGPL-2.1"
install -m644 "$trabalho/lame/COPYING" "$destino/licencas/LAME-LGPL"
