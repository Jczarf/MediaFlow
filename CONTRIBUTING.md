<a href="README.md#projeto"><picture>
  <source media="(max-width: 600px)" srcset="docs/assets/marca/faixas/projeto-celular.svg">
  <img src="docs/assets/marca/faixas/projeto.svg" width="840" alt="Documentação: Projeto. Voltar ao índice">
</picture></a>

# Como contribuir

Relatos, sugestões e correções são bem-vindos. É um projeto pessoal, sem
prazo garantido de resposta.

[Relatar um problema](#relatar-um-problema) · [Enviar código](#enviar-código)

<p align="center"><picture><source media="(max-width: 600px)" srcset="docs/assets/marca/faixas/divisor-celular.svg"><img src="docs/assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Relatar um problema

Abra uma [issue](https://github.com/Jczarf/MediaFlow/issues/new/choose) com
a versão, o sistema, os passos, o resultado esperado e o observado.
Se necessário, [gere um diagnóstico e revise o conteúdo](docs/usuario/solucao-de-problemas.md#relatar-um-problema)
antes de anexá-lo.

Não publique links de conteúdo privado, cookies, tokens ou dados pessoais.
Falhas de segurança seguem a [política de segurança](SECURITY.md), nunca
uma issue pública.

<p align="center"><picture><source media="(max-width: 600px)" srcset="docs/assets/marca/faixas/divisor-celular.svg"><img src="docs/assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

## Enviar código

1. Para mudanças grandes, abra uma issue antes de começar.
2. Prepare o ambiente pelo [guia de desenvolvimento](docs/engenharia/desenvolvimento.md).
3. Limite a mudança ao problema; inclua um teste de regressão quando aplicável.
4. Execute a análise estática e os testes pertinentes, descritos no mesmo guia,
   e informe os resultados na pull request. Para documentação, execute:

   ```bash
   python packaging/conferir-documentacao.py
   python packaging/gerar-documentos.py --conferir
   ```

5. Atualize a documentação e o [changelog](CHANGELOG.md) quando a mudança afetar
   o comportamento ou a distribuição.

### Convenções para o código

- **Nomes e texto.** Use português nos identificadores de domínio,
  mensagens e documentação. Funções e variáveis usam `snake_case` em
  Python e `camelCase` em JavaScript e Kotlin. Preserve nomes definidos
  por bibliotecas, protocolos e formatos persistidos.
- **Compatibilidade.** Preserve a indentação de quatro espaços. Para
  renomear uma interface pública, explique a necessidade e como os
  consumidores atuais continuam funcionando.
- **Interface.** Use as cores e os componentes do projeto. Confira
  movimento reduzido, teclado, toque e os testes de navegador.

### Enviar a revisão

Use um prefixo funcional (`fix:`, `feat:`, `docs:`, `refactor:`, `test:`,
`build:`, `ci:` ou `chore:`) e uma descrição curta em português,
no presente do indicativo e sem ponto final, como `fix: corrige a paginação da fila`.
Faça um commit por alteração lógica. Explique a motivação no corpo se necessário.

O MediaFlow aceita contribuições sob a [MIT](LICENSE) e mantém a
distribuição sem telemetria, anúncios ou recursos para contornar DRM,
login ou conteúdo pago.

<p align="center"><picture><source media="(max-width: 600px)" srcset="docs/assets/marca/faixas/divisor-celular.svg"><img src="docs/assets/marca/faixas/divisor.svg" width="840" alt=""></picture></p>

**Veja também**

[![Desenvolvimento: desktop com Python e FastAPI](docs/assets/marca/cartoes/desenvolvimento.svg)](docs/engenharia/desenvolvimento.md)
[![Código de conduta: regras de participação](docs/assets/marca/cartoes/conduta.svg)](CODE_OF_CONDUCT.md)
[![Testes e homologação: resultados por versão](docs/assets/marca/cartoes/testes.svg)](docs/engenharia/testes.md)
