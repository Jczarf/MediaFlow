# Componentes de terceiros no AppImage

- Python 3.14.10 e bibliotecas do runtime, da distribuição
  [Python Build Standalone 20261123](https://github.com/astral-sh/python-build-standalone/releases/tag/20261123).
  As licenças do runtime acompanham o Python em `usr/python`.
- [Node.js 22.23.5](https://nodejs.org/dist/v22.23.5/), com suas licenças em
  `usr/share/doc/mediaflow/Node-LICENSE` e [código-fonte da versão](https://github.com/nodejs/node/tree/v22.23.5).
- [Runtime AppImage tipo 2, versão 20251108](https://github.com/AppImage/type2-runtime/tree/20251108).
  O texto da licença MIT fica em `usr/share/doc/mediaflow/AppImage-runtime-LICENSE`.
  Consulte também o [processo de build e as dependências do runtime](https://github.com/AppImage/type2-runtime/blob/20251108/BUILD.md).
- Os pacotes Python estão identificados por versão e hash em
  `requirements-x86_64.lock`. Os metadados e os arquivos de licença
  distribuídos nos wheels são preservados no diretório `site-packages`.
  O pip e o ensurepip são retirados do runtime após a instalação das
  dependências; a atualização é feita pela troca do pacote MediaFlow.

- [FFmpeg 9.1 e FFprobe](https://ffmpeg.org/download.html), compilados
  sem componentes GPL ou nonfree, e [LAME 3.100](https://lame.sourceforge.io/).
  Os executáveis e bibliotecas ficam em `usr/libexec/mediaflow-ffmpeg`.
  As licenças LGPL acompanham os binários no subdiretório `licencas`.
  O MediaFlow chama os executáveis como processos separados. A compilação
  usa bibliotecas compartilhadas.

A interface usa a fonte [Roboto](https://github.com/googlefonts/roboto-classic),
sob a [SIL Open Font License 1.1](https://openfontlicense.org). O texto da
licença está em `mediaflow/documentos/Roboto-OFL-1.1.txt`, no pacote Python.

Os símbolos de YouTube, Instagram, TikTok, Facebook e X são do
[Simple Icons 16.39.0](https://github.com/simple-icons/simple-icons/tree/16.39.0)
([CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/)).
As marcas pertencem aos respectivos titulares.

O arquivo de publicação `MediaFlow-<versão>-codigo-ffmpeg-lame.tar.gz` traz
o código-fonte correspondente, as licenças, o manifesto e a receita de build.
Publique-o com o AppImage na mesma release. Os hashes e endereços dos
insumos estão em `fontes-x86_64.txt` e `fontes-midias.txt`.

O certifi é distribuído sob a MPL 2.0. O código-fonte da versão indicada
em `requirements-x86_64.lock` está disponível em
[PyPI (histórico de versões)](https://pypi.org/project/certifi/#history).
