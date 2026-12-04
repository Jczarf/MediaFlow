<div align="center">

# Distribuição e versões

Como as versões são numeradas, conferidas e publicadas.

[Versionamento](#versionamento) ·
[Conteúdo dos pacotes](#o-que-vai-em-cada-pacote) ·
[Homologação](#matriz-de-homologação) ·
[Integridade](#integridade-e-assinatura) ·
[Assinatura do Android](#assinatura-do-android) ·
[Atualizações](#atualizações) ·
[Publicação](#procedimento-de-publicação)

</div>

> **Visão geral:** computador e Android têm números próprios, e um número nunca é
> reaproveitado. Cada pacote sai com o `.sha256` e os arquivos de fontes na
> mesma página. As receitas estão em [Compilação](compilacao.md).

## Versionamento

Os números abaixo identificam as versões de referência do código. A branch
`main` pode conter mudanças posteriores às tags publicadas, descritas na seção
**Em desenvolvimento** do [changelog](../../CHANGELOG.md). Os downloads do
[README principal](../../README.md#baixar) apontam para as releases publicadas.
Antes de distribuir um novo artefato, incremente a versão correspondente;
não substitua o arquivo de uma versão já publicada.

Cada plataforma tem seu número, no formato `MAIOR.MENOR.CORREÇÃO`:

| Plataforma | Fonte do número | Versão |
| --- | --- | --- |
| Computador (Linux e Windows) | `mediaflow/__init__.py` | 0.8.2 |
| Android | `versionName` e `versionCode` em `android/app/build.gradle.kts` | 0.8.1 (20) |

- **CORREÇÃO** sobe em correções, inclusive na atualização do yt-dlp ou de
  outro componente incluído.
- **MENOR** sobe em recurso novo, mudança visível ou migração de dados.
- Um número nunca é reaproveitado para um artefato diferente.
- O `versionCode` sobe em toda versão do Android distribuída.
- Nos pacotes Linux, o sufixo `-N` (`0.8.2-1`) é a revisão do empacotamento.

Cada release tem a tag do commit que a gerou: `computador-v0.8.2` ou
`android-v0.8.1`.

## O que vai em cada pacote

| Componente | Linux (AppImage, RPM, DEB) | Windows | Android |
| --- | --- | --- | --- |
| Python | 3.14.10 (python-build-standalone) | 3.14.10 (embeddable) | 3.15.0 (Chaquopy 17.2.0) |
| yt-dlp / yt-dlp-ejs | 2026.11.23 / 0.8.0 | 2026.11.23 / 0.8.0 | 2026.11.23 / 0.8.0 |
| FFmpeg, FFprobe | 9.1, bibliotecas compartilhadas LGPL, sem TLS | 9.1, DLLs LGPL, TLS pelo Schannel | 9.1, executável próprio, só FFmpeg |
| LAME | 3.100 | 3.100 | 3.100 (estático no FFmpeg) |
| Runtime JavaScript | Node.js 22.23.5 | Node.js 22.23.5 | QuickJS-NG 0.12.0 |

Requisitos: Linux x86_64 com glibc 2.35 ou mais recente; Windows 10 1809
(build 17763) ou Windows 11, de 64 bits (em ARM, só o Windows 11); Android
8.0 (API 26) ou mais recente.

## Matriz de homologação

Onde os pacotes rodaram de fato. Ter sido compilado para uma arquitetura não
comprova que funciona nela.

| Plataforma | Executado em | Versão |
| --- | --- | --- |
| AppImage | Fedora 45, com limites de memória e processador | 0.8.0 |
| RPM e DEB | Fedora 45 (DNF), Ubuntu 22.04 e Debian 12 (APT), em VM, com a primeira abertura | 0.8.0 |
| RPM | Fedora 45 ao vivo, pela loja de programas: instalação, ficha com nome, ícone e descrição, e **Abrir** | 0.8.2 |
| AppImage, extraído | Ubuntu 22.04 e 24.04, Debian 12 e 13, Fedora 43, AlmaLinux 10, openSUSE Leap 15.6, Arch | 0.8.0 |
| Windows 11 x64 | VM com 2 e 4 GB: instalação, atualização, downloads, queda de energia e segundo plano | 0.8.1 |
| Windows 11 x64 | VM, conta sem administrador: assistente de instalação, primeira abertura no Edge e encerramento pelo ícone perto do relógio, com e sem download | 0.8.1 |
| Android x86_64 | Emuladores Android 8 e 9; instalação pelo app Arquivos no Android 15 | 0.8.0 |
| Android x86_64 | Emuladores Android 12, 15 e 16 | 0.8.1 |
| Android x86_64 | Emulador Android 15 com páginas de 16 KB | 0.6.0 |

A 0.8.1 e a 0.8.2 passaram pelas suítes de teste e pela conferência dos
arquivos (checksums, licenças, configuração do FFmpeg, caminhos da máquina
de build e, no Android, a assinatura; na 0.8.2, também a ficha das lojas do
Linux). Ainda não há teste registrado em
Android ARM64 físico, em Windows ARM nem de atualização do Windows 0.6.x.

## Reprodução dos builds

As receitas fixam versões e conferem o SHA-256 de cada insumo. A mesma
receita no mesmo commit produz um artefato funcionalmente equivalente, mas
não idêntico bit a bit: datas, ordem de arquivos e otimizações mudam o hash.

## Integridade e assinatura

- O **checksum** (SHA-256) mostra que o arquivo é idêntico ao publicado. Não
  prova quem o publicou.
- A **assinatura digital** vincula o arquivo a uma chave do autor.

| Artefato | Assinatura |
| --- | --- |
| APK | Chave definitiva do MediaFlow, esquema v2 ou mais recente; impressão digital abaixo |
| Instalador Windows | Nenhuma (Authenticode); o SmartScreen avisa |
| AppImage, RPM, DEB | Nenhuma; confira o SHA-256 |

Impressão SHA-256 do certificado do APK (`apksigner verify --print-certs`):

```text
d3ad6ea011d963462907b622b0dbeda1863a45861fcdcee81863260ec56bcfa9
```

> [!WARNING]
> Não desative o SmartScreen, o Play Protect nem o antivírus. No Windows, o
> aviso tem a opção **Mais informações → Executar assim mesmo**.

## Assinatura do Android

> [!CAUTION]
> Perder a chave é irreversível. Guarde-a com a senha em dois lugares
> independentes, fora do repositório.

O Android só instala uma atualização com a mesma assinatura da versão
instalada. Perder a chave impede qualquer atualização futura: as pessoas
teriam de desinstalar e perderiam a biblioteca privada do app.

A chave fica num `.jks` descrito por um `assinatura.properties`:

```properties
storeFile=/caminho/absoluto/mediaflow-release.jks
storePassword=...
keyAlias=mediaflow
keyPassword=...
```

```bash
cd android
MEDIAFLOW_ASSINATURA=/caminho/assinatura.properties ./gradlew :app:assembleRelease
$ANDROID_HOME/build-tools/36.0.0/apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
```

Sem `MEDIAFLOW_ASSINATURA`, o APK sai sem assinatura e não instala. Um fork
deve usar chave e `applicationId` próprios.

## Atualizações

O aplicativo avisa quando há versão nova, mas não baixa nem instala: o
download abre no navegador. Ele lê a lista pública de releases uma vez por dia
e procura a maior tag `computador-vX.Y.Z` ou `android-vX.Y.Z` que não seja
rascunho nem pré-lançamento. Para o aviso funcionar:

- use exatamente esse formato de tag e os nomes de arquivo gerados;
- escreva as novidades em itens curtos na seção `## Destaques` das notas (a
  tela mostra os seis primeiros);
- mantenha a release entre as 30 mais recentes do repositório.

Uma release retirada deixa de ser oferecida. Cada versão é um pacote completo, que também
leva o yt-dlp. O banco migra sozinho para a versão nova; uma versão antiga
recusa um banco mais novo em vez de corrompê-lo. O passo a passo está em
[uso.md](../usuario/uso.md#atualização-e-desinstalação).

## Procedimento de publicação

1. Commit limpo, testes aprovados, CHANGELOG e versões atualizados.
2. Artefatos gerados pelas receitas a partir desse commit, com os fontes
   correspondentes de FFmpeg, LAME e QuickJS-NG.
3. `.sha256` conferidos; APK verificado com `apksigner`.
4. Busca por caminhos e dados pessoais nos artefatos extraídos.
5. Licenças presentes no artefato, não só no repositório.
6. Release com a tag no commit, os pacotes, os `.sha256`, os arquivos de
   fontes (**obrigatórios pela LGPL, na mesma página**) e as limitações
   conhecidas.
7. Baixar os arquivos do rascunho e conferir os hashes antes de publicar.

---

[Documentação](../README.md) · **Próximo: [licenças](../transparencia/licencas.md)** · [Testes e desempenho](testes.md)

Ao publicar, atualize os badges e os cinco links de download no README para as releases efetivamente publicadas, marque a versão no CHANGELOG e rode a conferência documental. Os guias de instalação apontam para a tabela do README; exemplos e capturas identificam a versão utilizada. Antes de divulgar, confirme no GitHub que as releases não estão em rascunho e que cada artefato e seu SHA-256 estão disponíveis.
