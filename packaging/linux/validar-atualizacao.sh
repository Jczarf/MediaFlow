#!/usr/bin/env bash
# Somente em uma raiz Linux descartável, sem instalação existente.
set -euo pipefail
if [[ $# != 5 || ${MEDIAFLOW_LAB_DESCARTAVEL:-} != 1 || $(id -u) != 0 || -e /usr/bin/mediaflow ]]; then
    printf 'Use uma raiz descartável limpa (MEDIAFLOW_LAB_DESCARTAVEL=1).\n' >&2
    exit 2
fi
formato=$1
anterior=$(realpath "$2")
versao_anterior=$3
novo=$(realpath "$4")
versao=$5
receita=$(CDPATH='' cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
command -v "${MEDIAFLOW_PYTHON_VALIDACAO:-python3}" >/dev/null
lab=$(mktemp -d)
dados="$lab/dados"
python=/usr/lib/mediaflow/usr/python/bin/python3
case "$formato" in
    rpm) rpm --define '_pkgverify_level digest' -i "$anterior";;
    deb) dpkg -i "$anterior";;
    *) exit 2;;
esac
"$python" -B -I "$receita/validar-migracao.py" criar "$versao_anterior" "$dados"
case "$formato" in
    rpm) rpm --define '_pkgverify_level digest' -U "$novo"; rpm -V mediaflow;;
    deb) dpkg -i "$novo";;
esac
"$python" -B -I "$receita/validar-migracao.py" migrar "$versao" "$dados"
"$python" -B -I "$receita/validar-migracao.py" reabrir "$versao" "$dados"
"$python" -B -I "$receita/validar.py" /usr/bin/mediaflow --versao "$versao" --nativo
case "$formato" in
    rpm) rpm -e mediaflow;;
    deb) dpkg -r mediaflow;;
esac
test ! -e /usr/bin/mediaflow
"${MEDIAFLOW_PYTHON_VALIDACAO:-python3}" -B -I "$receita/validar-migracao.py" preservar "$versao" "$dados"
printf 'ATUALIZACAO_PRESERVACAO_OK\n'
