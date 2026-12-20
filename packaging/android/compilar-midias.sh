#!/usr/bin/env bash
set -euo pipefail
export CCACHE_DISABLE=1

if [[ $# != 3 ]]; then
    printf 'Uso: %s <diretório do NDK r29> <diretório dos fontes compactados> <diretório de trabalho>\n' "$0" >&2
    exit 2
fi

raiz=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)
ndk=$(realpath "$1")
fontes=$(realpath "$2")
trabalho=$(realpath -m "$3")
llvm="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
test -x "$llvm/llvm-ar"
export PATH="$llvm:$PATH"
jobs=${MEDIAFLOW_JOBS:-4}
mkdir -p "$trabalho/nativos" "$trabalho/licencas"

for lista in "$raiz/packaging/linux/fontes-midias.txt" "$raiz/packaging/android/fontes-midias.txt"; do
    while read -r soma nome url; do
        [[ -f "$fontes/$nome" ]] || curl --fail --location --retry 2 --output "$fontes/$nome" "$url"
        printf '%s  %s\n' "$soma" "$fontes/$nome" | sha256sum --check
    done < "$lista"
done

for abi in ${MEDIAFLOW_ANDROID_ABIS:-arm64-v8a x86_64}; do
    case "$abi" in
        arm64-v8a) arquitetura=aarch64 ;;
        x86_64) arquitetura=x86_64 ;;
        *) printf 'ABI desconhecida: %s\n' "$abi" >&2; exit 2 ;;
    esac
    alvo="$arquitetura-linux-android"
    cc="${alvo}26-clang"
    area="$trabalho/$abi"
    mkdir -p "$area"/{lame,ffmpeg,quickjs,prefixo} "$trabalho/nativos/$abi"
    tar -xf "$fontes/lame_3.100.orig.tar.gz" -C "$area/lame" --strip-components=1
    tar -xf "$fontes/ffmpeg-9.1.tar.xz" -C "$area/ffmpeg" --strip-components=1
    tar -xf "$fontes/quickjs-v0.12.0.tar.gz" -C "$area/quickjs" --strip-components=1

    (
        cd "$area/lame"
        CC="$cc" AR=llvm-ar RANLIB=llvm-ranlib CFLAGS='-O2 -fPIC' \
            ./configure --build="$(cc -dumpmachine)" --host="$alvo" --prefix="$area/prefixo" \
                --disable-frontend --enable-static --disable-shared --with-pic
        make -j "$jobs"
        make install
    )

    (
        cd "$area/ffmpeg"
        # O FFmpeg grava a linha do configure no executável (`-buildconf`): as
        # ferramentas vão pelo PATH e os diretórios como caminhos relativos,
        # para que o binário não carregue caminhos da máquina que compilou.
        ./configure --target-os=android --arch="$arquitetura" --enable-cross-compile \
            --cc="${alvo}26-clang" --cxx="${alvo}26-clang++" --ar=llvm-ar --ranlib=llvm-ranlib \
            --nm=llvm-nm --strip=llvm-strip --host-cc=cc \
            --disable-autodetect --disable-x86asm --disable-doc --disable-debug --disable-network \
            --disable-ffplay --disable-ffprobe --disable-avdevice --disable-everything \
            --enable-protocol=file,pipe --enable-demuxer=mov,matroska,ogg,mp3,aac,wav \
            --enable-muxer=mp4,mp3 --enable-decoder=aac,opus,vorbis,mp3,pcm_s16le,pcm_s24le,vp9 \
            --enable-encoder=libmp3lame --enable-parser=aac,mpegaudio,opus,h264,vp9 \
            --enable-bsf=aac_adtstoasc,extract_extradata --enable-filter=aresample,aformat,anull \
            --enable-libmp3lame --enable-static --disable-shared \
            --extra-cflags="-I../prefixo/include" --extra-ldflags="-L../prefixo/lib"
        make -j "$jobs" ffmpeg
    )

    cmake -S "$area/quickjs" -B "$area/qjs-build" -G Ninja \
        -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
        -DANDROID_ABI="$abi" -DANDROID_PLATFORM=android-26 -DCMAKE_BUILD_TYPE=Release
    cmake --build "$area/qjs-build" --target qjs_exe --parallel "$jobs"
    install -m 755 "$area/ffmpeg/ffmpeg" "$trabalho/nativos/$abi/libmf_ffmpeg.so"
    install -m 755 "$area/qjs-build/qjs" "$trabalho/nativos/$abi/libmf_qjs.so"
    "$llvm/llvm-strip" --strip-unneeded "$trabalho/nativos/$abi/"*.so
    install -m 644 "$area/ffmpeg/COPYING.LGPLv2.1" "$trabalho/licencas/FFmpeg-LGPL-2.1"
    install -m 644 "$area/lame/COPYING" "$trabalho/licencas/LAME-LGPL"
    install -m 644 "$area/quickjs/LICENSE" "$trabalho/licencas/QuickJS-NG-MIT"
done
