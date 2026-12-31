# Componentes de terceiros no instalador Windows

O instalador inclui CPython, Node.js, FFmpeg, FFprobe, LAME e os
pacotes Python listados em `requirements-x86_64.lock`. O arquivo
`fontes-x86_64.txt` identifica os binários e ferramentas de compilação.
Os avisos do CPython e do Node.js estão nesta pasta. Os avisos dos
pacotes Python estão em `runtime/Lib/site-packages`, nas pastas
`.dist-info` de cada pacote.

O instalador usa NSIS, incluindo o módulo LZMA e os plugins System e
nsDialogs. Os avisos da distribuição Debian estão em
`NSIS-copyright.txt`. Consulte as [licenças do NSIS](https://nsis.sourceforge.io/License)
e o [código-fonte do pacote NSIS 3.13-1](https://sources.debian.org/src/nsis/3.13-1/),
incluindo as alterações Debian. A versão dos insumos está em
`fontes-x86_64.txt`.

O MediaFlow executa FFmpeg e FFprobe como programas separados. Eles
carregam as bibliotecas FFmpeg e LAME de `bin`. O código correspondente
está no arquivo `MediaFlow-<versão>-windows-codigo-ffmpeg-lame.tar.gz`
disponível junto do instalador. Ele inclui as fontes, a receita e a
alteração da lista de símbolos exportados pelo LAME. As bibliotecas
podem ser substituídas por versões compatíveis com a mesma ABI.

A interface usa a fonte [Roboto](https://github.com/googlefonts/roboto-classic),
sob a [SIL Open Font License 1.1](https://openfontlicense.org). O texto da
licença está em `mediaflow/documentos/Roboto-OFL-1.1.txt`, no pacote Python.

Os símbolos das plataformas são do [Simple Icons 16.39.0](https://github.com/simple-icons/simple-icons/tree/16.39.0)
([CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/)).
As marcas pertencem aos respectivos titulares.

O certifi é distribuído sob a MPL 2.0. O código-fonte da versão indicada
em `requirements-x86_64.lock` está disponível em
[PyPI (histórico de versões)](https://pypi.org/project/certifi/#history).
