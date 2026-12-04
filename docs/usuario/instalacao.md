<div align="center">

<img src="../assets/marca/logo.svg" width="88" alt="">

# Instalar o MediaFlow

Escolha o pacote adequado ao seu sistema.

</div>

## Qual arquivo baixar?

| Tenho | Baixo o arquivo que termina em | Guia |
| --- | --- | --- |
| Computador com Windows | `.exe` | [Windows](instalar-windows.md) |
| Celular ou tablet Android | `.apk` | [Android](instalar-android.md) |
| Fedora e derivados | `.rpm` | [Linux](instalar-linux.md) |
| Ubuntu, Debian, Mint e derivados | `.deb` | [Linux](instalar-linux.md) |
| Outro Linux | `.AppImage` | [Linux](instalar-linux.md) |
| iPhone, iPad ou Mac | Ainda não há versão | |

Confira os [requisitos e ambientes homologados](compatibilidade.md) antes de baixar.

Os arquivos ficam na [página inicial](../../README.md#baixar) e em
[Releases](https://github.com/Jczarf/MediaFlow/releases). O motor de mídia está incluído; não é necessário instalar Python, FFmpeg ou Node.js separadamente.

## Por que aparece um aviso?

Os pacotes são distribuídos pelo GitHub. O Windows e o Android podem apresentar avisos de reputação ou origem. Um aviso de reputação pode indicar que o sistema ainda não reconhece o programa. Uma detecção de ameaça é diferente: nesse caso, não prossiga.

Antes de continuar, confira três coisas:

1. Você baixou de **github.com/Jczarf/MediaFlow**, e não de um site de terceiros.
2. Ninguém pediu para você instalar por telefone, mensagem ou anúncio.
3. Compare o SHA-256 do arquivo com o publicado na mesma release antes de executá-lo. O nome do arquivo, sozinho, não comprova autenticidade.

> [!CAUTION]
> Não desative o antivírus, o SmartScreen nem o Play Protect. Nenhum passo destes
> guias precisa disso.

<details>
<summary><strong>Quero conferir se o arquivo é mesmo o original</strong></summary>

O SHA-256 permite verificar se o arquivo corresponde ao publicado na release.
Não comprova, sozinho, que o programa é seguro ou quem o assinou. Cada guia
mostra como comparar. Informações sobre assinaturas estão em
[Distribuição](../engenharia/distribuicao.md#integridade-e-assinatura).

</details>

## Depois de instalar

Leia os termos na primeira abertura e siga o [guia de uso](uso.md).
Consulte a [solução de problemas](solucao-de-problemas.md) e o guia de
[execução em segundo plano](segundo-plano.md) se necessário.

---

[Documentação](../README.md) · **Próximo: [como usar](uso.md)** · [Onde roda](compatibilidade.md)
