# Como contribuir

Relatos, sugestões e correções são bem-vindos. É um projeto pessoal, sem
prazo garantido de resposta.

## Relatar um problema

Abra uma [issue](https://github.com/Jczarf/MediaFlow/issues/new/choose) com
a versão, o sistema, os passos e o resultado. No computador, anexe o
relatório gerado em **Ajuda → Gerar relatório de problema** (ou
`mediaflow --relatorio`). Ele omite a pasta pessoal, o token e os parâmetros
dos endereços; mesmo assim, leia-o antes de publicar.

Não publique links de conteúdo privado, cookies, tokens ou dados pessoais.
Falhas de segurança seguem a [política de segurança](SECURITY.md), nunca
uma issue pública.

## Enviar código

1. Para mudanças grandes, abra uma issue antes de começar.
2. Prepare o ambiente conforme [docs/engenharia/desenvolvimento.md](docs/engenharia/desenvolvimento.md).
3. Mantenha a mudança pequena, com teste que falhe sem ela.
4. Rode antes de enviar:

   ```bash
   python packaging/conferir-documentacao.py
   python packaging/gerar-documentos.py --conferir
   python -m ruff check .
   npm ci --ignore-scripts
   npm run lint
   python -m pytest -q
   python -m pytest -q android/tests
   node --test tests/frontend/test_*.mjs
   ```

5. Atualize o [CHANGELOG](CHANGELOG.md) se o comportamento mudar.

Use português nos identificadores de domínio, mensagens e documentação.
Em Python, funções e variáveis usam snake_case; em JavaScript e Kotlin,
camelCase. Preserve nomes exigidos por bibliotecas, protocolos e formatos
persistidos. Mantenha a indentação existente (quatro espaços) e evite renomear
interfaces públicas sem uma razão técnica e um plano de compatibilidade.

Mudanças visuais seguem a marca, as cores e os componentes existentes.
Prefira transições curtas e interrompíveis, com propriedades explícitas,
sem crescimento a partir de escala zero. Respeite movimento reduzido e
dispositivos de toque. Para mudanças na interface, execute também os
[testes de navegador](docs/engenharia/desenvolvimento.md#testes-do-computador).
Não são aceitas mudanças para contornar DRM, login ou conteúdo pago,
nem telemetria ou anúncios.

Ao contribuir, você concorda em licenciar sua parte sob a [MIT](LICENSE).
