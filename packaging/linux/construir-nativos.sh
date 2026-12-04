#!/usr/bin/env bash
# Gera RPM e DEB em um contêiner descartável, sem instalar o aplicativo.
set -euo pipefail

if [[ $# -lt 2 || $# -gt 3 || $(uname -sm) != "Linux x86_64" || ! ${3:-1} =~ ^(0|[1-9][0-9]*)$ ]]; then
    printf 'Uso em Linux x86_64: %s APPIMAGE DIRETÓRIO_DE_SAÍDA [REVISÃO_NUMÉRICA]\n' "$0" >&2
    exit 2
fi
for ferramenta in sha256sum dpkg-deb rpmbuild; do
    if ! command -v "$ferramenta" >/dev/null; then
        printf 'Ferramenta de empacotamento indisponível: %s\n' "$ferramenta" >&2
        exit 2
    fi
done
umask 022
receita=$(CDPATH='' cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
fonte=$(CDPATH='' cd -- "$receita/../.." && pwd)
imagem=$(realpath -- "$1")
nome=${imagem##*/}
revisao=${3:-1}
if [[ ! $nome =~ ^MediaFlow-([0-9]+\.[0-9]+\.[0-9]+)-linux-x86_64\.AppImage$ ]]; then
    printf 'Use o AppImage Linux x86_64 gerado pela receita do MediaFlow.\n' >&2
    exit 2
fi
versao=${BASH_REMATCH[1]}
read -r hash arquivo < "$imagem.sha256"
if [[ ! $hash =~ ^[[:xdigit:]]{64}$ || $arquivo != "$nome" ]]; then
    printf 'Arquivo de verificação inválido: %s.sha256\n' "$imagem" >&2
    exit 2
fi
printf '%s  %s\n' "$hash" "$imagem" | sha256sum --check --strict --status

mkdir -p -- "$2"
saida=$(CDPATH='' cd -- "$2" && pwd)
trabalho=$(mktemp -d)
trap 'rm -rf -- "$trabalho"' EXIT
cd -- "$trabalho"
"$imagem" --appimage-extract > extracao.log
extraido="$trabalho/squashfs-root"
python="$extraido/usr/python/bin/python3"
"$python" -I "$fonte/packaging/gerar-documentos.py" --conferir
site=$("$python" -I -c 'import sysconfig; print(sysconfig.get_path("purelib"))')
if [[ $site != "$extraido/usr/python/"* || ! -d "$site/mediaflow" ]]; then
    printf 'O AppImage não contém a instalação privada esperada.\n' >&2
    exit 1
fi
if [[ $("$python" -I -c 'from mediaflow import __version__; print(__version__)') != "$versao" ]]; then
    printf 'A versão no AppImage não corresponde ao nome do arquivo.\n' >&2
    exit 1
fi

# Reaproveita as dependências e o motor do AppImage. Atualiza os módulos
# próprios pelo checkout para incluir a orientação de atualização nativa.
mv -- "$site/mediaflow" "$trabalho/mediaflow-appimage"
tar --exclude='__pycache__' --exclude='*.pyc' -C "$fonte" -cf - mediaflow | tar -C "$site" -xf -
if [[ $("$python" -I -c 'from mediaflow import __version__; print(__version__)') != "$versao" ]]; then
    printf 'A versão do checkout não corresponde ao AppImage.\n' >&2
    exit 1
fi

raiz="$trabalho/raiz"
mkdir -p "$raiz"/usr/{bin,lib/mediaflow,share/applications,share/metainfo,share/doc/mediaflow,share/icons/hicolor/scalable/apps}
install -m755 "$receita/mediaflow-lancador" "$raiz/usr/bin/mediaflow"
install -m755 "$extraido/AppRun" "$raiz/usr/lib/mediaflow/AppRun"
mv -- "$extraido/usr" "$raiz/usr/lib/mediaflow/"
install -m644 "$receita/mediaflow.desktop" "$raiz/usr/share/applications/"
# Ficha das lojas de programas: nome, ícone, descrição e botão Abrir.
install -m644 "$receita/mediaflow.metainfo.xml" "$raiz/usr/share/metainfo/io.github.jczarf.MediaFlow.metainfo.xml"
install -m644 "$extraido/mediaflow.svg" "$raiz/usr/share/icons/hicolor/scalable/apps/"
install -m644 "$receita/terceiros.md" "$raiz/usr/share/doc/mediaflow/"
install -m644 "$fonte/LICENSE" "$raiz/usr/share/doc/mediaflow/MediaFlow-MIT.txt"
{
    cat "$fonte/LICENSE"
    printf '\nLicenças de terceiros\n\n'
    cat "$receita/terceiros.md"
} > "$raiz/usr/share/doc/mediaflow/copyright"
tar -C "$raiz" -cf "$trabalho/mediaflow-payload.tar" usr

topo="$trabalho/rpmbuild"
mkdir -p "$topo/SOURCES"
mv -- "$trabalho/mediaflow-payload.tar" "$topo/SOURCES/"
# O cabeçalho RPM registra o host. Use um nome neutro na distribuição.
rpmbuild -bb --target x86_64 --define "_topdir $topo" --define '_rpmformat 4' \
    --define '_buildhost mediaflow-build' \
    --define "versao_mediaflow $versao" --define "revisao_mediaflow $revisao" "$receita/mediaflow.spec"
rpm="mediaflow-$versao-$revisao.x86_64.rpm"

deb="mediaflow_${versao}-${revisao}_amd64.deb"
tamanho=$(du -sk "$raiz/usr" | cut -f1)
mkdir "$raiz/DEBIAN"
cat > "$raiz/DEBIAN/control" <<CONTROL
Package: mediaflow
Version: $versao-$revisao
Architecture: amd64
Section: video
Priority: optional
Maintainer: MediaFlow
Installed-Size: $tamanho
Depends: libc6 (>= 2.35), libstdc++6
Recommends: xdg-utils
Description: Gerenciador local de mídia
 Interface no navegador padrão e motor de mídia incluído.
CONTROL
(cd "$raiz" && find usr -type f -print0 | sort -z | xargs -0 md5sum > DEBIAN/md5sums)
dpkg-deb --root-owner-group --build "$raiz" "$trabalho/$deb"
install -m644 "$topo/RPMS/x86_64/$rpm" "$trabalho/$deb" "$saida/"
(
    cd -- "$saida"
    sha256sum "$rpm" > "$rpm.sha256"
    sha256sum "$deb" > "$deb.sha256"
)
printf 'Pacotes: %s/%s e %s/%s\n' "$saida" "$rpm" "$saida" "$deb"
