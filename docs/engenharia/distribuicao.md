<sub>[Documentação](../README.md) › Engenharia</sub>

# Distribuição

Como as versões são numeradas, conferidas e publicadas.

## Versionamento

Os números abaixo identificam as versões de referência do código. A branch
`main` pode conter mudanças posteriores às tags publicadas, descritas no
[changelog](../../CHANGELOG.md). Os downloads do
[README principal](../../README.md#baixar) apontam para as releases publicadas.
Antes de distribuir um novo artefato, incremente a versão correspondente;
não substitua o arquivo de uma versão já publicada.

Cada plataforma tem seu número, no formato `MAIOR.MENOR.CORREÇÃO`:

| Plataforma | Fonte do número | Versão |
| --- | --- | --- |
| Computador (Linux e Windows) | `desktop/src/mediaflow/__init__.py` | 1.0.1 |
| Android | `versionName` e `versionCode` em `android/app/build.gradle.kts` | 1.0.1 (22) |

- **CORREÇÃO** sobe em correções, inclusive na atualização do yt-dlp ou de
  outro componente incluído.
- **MENOR** sobe em recurso novo, mudança visível ou migração de dados.
- Um número nunca é reaproveitado para um artefato diferente.
- O `versionCode` sobe em toda versão do Android distribuída.
- Nos pacotes Linux, o sufixo `-N` (`0.8.2-1`) é a revisão do empacotamento.

Cada release tem a tag do commit que a gerou: `computador-v1.0.1` ou
`android-v1.0.1`.

## O que vai em cada pacote

O Windows tem um único instalador por release:
`MediaFlow-<versão>-windows-x86_64-Setup.exe`. Esse nome é reconhecido pelo atualizador
das versões já distribuídas. O número da versão consta na tag, nos metadados do EXE e no
aplicativo. A receita mantém o programa x64 e detecta automaticamente a compatibilidade:
Windows 10 a partir da build 17763 ou Windows 11 em Intel/AMD, e Windows 11 em ARM por
emulação (ainda não homologada).

Não são gerados EXEs separados por edição, fabricante ou arquitetura. Não renomeie nem
substitua artefatos das releases anteriores. Use um diretório de saída separado por
versão para não sobrescrever o EXE de um build anterior.

| Componente | Linux (AppImage, RPM, DEB) | Windows | Android |
| --- | --- | --- | --- |
| Python | 3.14.10 (python-build-standalone) | 3.14.10 (embeddable) | 3.15.0 (Chaquopy 17.2.0) |
| yt-dlp / yt-dlp-ejs | 2026.11.23 / 0.8.0 | 2026.11.23 / 0.8.0 | 2026.11.23 / 0.8.0 |
| FFmpeg, FFprobe | 9.1, bibliotecas compartilhadas LGPL, sem TLS | 9.1, DLLs LGPL, TLS pelo Schannel | 9.1, executável próprio, só FFmpeg |
| LAME | 3.100 | 3.100 | 3.100 (estático no FFmpeg) |
| Runtime JavaScript | Node.js 22.23.5 | Node.js 22.23.5 | QuickJS-NG 0.12.0 |

Requisitos: Linux x86_64 com glibc 2.35 ou mais recente; Windows 10 1809
(build 17763) ou Windows 11, de 64 bits (em ARM, só o Windows 11); Android
8.0 (API 26) ou mais recente, com sistema ARM64 ou x86_64.
Consulte os [ambientes testados](testes.md) e a
[compatibilidade](../usuario/compatibilidade.md).

## Homologação

Ter sido compilado para uma arquitetura não comprova que o pacote funciona nela.
Os ambientes em que cada versão foi instalada e executada, os resultados e as
limitações estão em [Testes e homologação](testes.md).

## Reprodução dos builds

As receitas fixam versões e conferem o SHA-256 de cada insumo. O objetivo é obter artefatos funcionalmente equivalentes a partir do mesmo
commit e dos mesmos insumos. Reprodutibilidade bit a bit não foi demonstrada:
datas, ordem de arquivos e otimizações podem alterar o hash.

Para a publicação, construa os quatro pacotes a partir de uma árvore limpa
do mesmo commit aprovado na CI, em diretório de saída novo. Registre o hash
do commit e da árvore, as versões das ferramentas, os insumos e os SHA-256
dos artefatos. O empacotamento RPM/DEB recusa um AppImage cujo código
difira do checkout; não substitui seus módulos. Confira também a
identidade do código embarcado no instalador Windows.

## Integridade e assinatura

- O **checksum** (SHA-256) mostra que o arquivo é idêntico ao publicado. Não
  prova quem o publicou.
- A **assinatura digital** vincula o arquivo a uma chave do autor.

| Artefato | Assinatura |
| --- | --- |
| APK | Chave definitiva do MediaFlow, esquema v2 ou mais recente; impressão digital abaixo |
| Instalador Windows (releases publicadas) | Nenhuma (Authenticode); o SmartScreen pode avisar |
| AppImage, RPM, DEB (releases publicadas) | Nenhuma; confira o SHA-256 |

Os pacotes desktop 1.0.0 foram distribuídos sem assinatura digital,
com SHA-256 publicados no GitHub. Isso não comprova autoria criptográfica.
Ensaios com chaves descartáveis não constituem assinatura dos instaladores.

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

O fluxo atual de distribuição usa a mesma chave para atualizar a instalação.
Sem a chave e sem mecanismo de rotação de assinatura preparado, não é possível
distribuir uma atualização compatível; desinstalar remove os registros privados.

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
download abre no navegador. A versão desktop 1.0.0 consulta a lista
pública de releases com intervalo de 24 h, mesmo após falha, e procura a maior tag `computador-vX.Y.Z` ou `android-vX.Y.Z` que não seja
rascunho nem pré-lançamento. Para o aviso funcionar:

- use exatamente esse formato de tag e os nomes de arquivo gerados;
- o verificador Windows aceita `MediaFlow-Windows.exe` e o nome legado
  versionado, preferindo o novo se ambos estiverem presentes. Versões
  antigas que só reconhecem o nome legado encaminham à página da release;
- escreva as novidades em itens curtos na seção `## Destaques` das notas (a
  tela mostra os seis primeiros);
- mantenha a release entre as 30 mais recentes do repositório.

Uma release retirada deixa de ser oferecida após nova consulta bem-sucedida. Cada versão é um pacote completo, que também
leva o yt-dlp. O banco migra sozinho para a versão nova; uma versão antiga
recusa um banco mais novo em vez de corrompê-lo. O passo a passo está em
[uso.md](../usuario/uso.md#atualização-e-desinstalação).

## Procedimento de publicação

1. Feche CHANGELOG, versões e riscos de segurança; confira a CI do commit.
2. No desktop, use o workflow [Candidato desktop](compilacao.md#candidato-automatizado);
   confira os quatro binários, dois arquivos de fontes, SHA-256 e origem.
3. Homologue os instaladores exatos, inclusive atualização, remoção e
   recuperação de dados. Registre ambientes e limitações.
4. Confira licenças, fontes correspondentes, ausência de dados pessoais
   nos pacotes e política de assinatura. Para Android, confira também
   o APK com `apksigner`.
5. Com aprovação, integre o código testado e crie a tag no commit
   correspondente. Prepare a release em rascunho, com notas, binários,
   hashes e fontes exigidos pelas licenças.
6. Confira os downloads e hashes do rascunho, publique e atualize somente
   os botões e links da plataforma lançada no README. Confirme links,
   aviso de atualização e documentação. Nunca substitua uma versão publicada.
