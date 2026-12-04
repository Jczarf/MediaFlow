# Como contribuir

Relatos, sugestões e correções são bem-vindos. É um projeto pessoal, sem
prazo garantido de resposta.

## Relatar um problema

Abra uma [issue](https://github.com/Jczarf/MediaFlow/issues/new/choose) com
a versão, o sistema, os passos, o resultado esperado e o observado.
Se necessário, inclua o diagnóstico: no computador, **Ajuda → Gerar relatório
de problema** (ou `mediaflow --relatorio`); no Android, **Configurações →
Diagnóstico**. Revise o conteúdo antes de compartilhar. A redução de dados
identificáveis não garante anonimização integral.

Não publique links de conteúdo privado, cookies, tokens ou dados pessoais.
Falhas de segurança seguem a [política de segurança](SECURITY.md), nunca
uma issue pública.

## Enviar código

1. Para mudanças grandes, abra uma issue antes de começar.
2. Prepare o ambiente pelo [guia de desenvolvimento](docs/engenharia/desenvolvimento.md).
3. Limite a mudança ao problema; inclua um teste de regressão quando aplicável.
4. Execute as verificações pertinentes e informe os resultados na pull request:
   [análise estática](docs/engenharia/desenvolvimento.md#análise-estática),
   [testes do computador](docs/engenharia/desenvolvimento.md#testes-do-computador)
   e [testes Android](docs/engenharia/desenvolvimento.md#testes-do-android).
   Para documentação, execute os comandos abaixo.

   ```bash
   python packaging/conferir-documentacao.py
   python packaging/gerar-documentos.py --conferir
   ```

5. Atualize a documentação e o [changelog](CHANGELOG.md) quando a mudança afetar
   o comportamento ou a distribuição.

Use português nos identificadores de domínio, mensagens e documentação.
Em Python, funções e variáveis usam snake_case; em JavaScript e Kotlin,
camelCase. Preserve nomes exigidos por bibliotecas, protocolos e formatos
persistidos. Mantenha a indentação existente (quatro espaços) e evite renomear
interfaces públicas sem uma razão técnica e um plano de compatibilidade.

Mudanças visuais seguem a marca, as cores e os componentes existentes.
Respeite movimento reduzido, navegação por teclado e dispositivos de toque.
Para mudanças na interface, execute também os
[testes de navegador](docs/engenharia/desenvolvimento.md#testes-do-computador).
Não são aceitas mudanças para contornar DRM, login ou conteúdo pago,
nem telemetria ou anúncios.

Use mensagens de commit curtas, que descrevam a alteração. Exemplo:
`fix: corrigir paginação da fila`. Explique a motivação no corpo se necessário.

Ao contribuir, você concorda em licenciar sua parte sob a [MIT](LICENSE).
