"""Comando `mediaflow`: inicia o servidor local e abre a interface.

Escuta somente em 127.0.0.1. Uma segunda execução com o mesmo MediaFlow já
ativo apenas abre a interface dele, sem disputar o banco. Uma versão
diferente, ou uma instância que não responde direito, é encerrada e a versão
instalada assume; uma porta ocupada por outro programa é contornada (até 20
portas seguintes, quando a porta não foi escolhida pela pessoa). Quem abre
pelo menu não vê o terminal: os avisos também aparecem numa página local.
"""

import argparse
import os
import sys
import threading
import time
import webbrowser
from pathlib import Path
from urllib.parse import urlencode

from mediaflow import __version__
from mediaflow.services.infraestrutura import janela
from mediaflow.services.infraestrutura.instancias import (
    HOST, baixando, encerrar, porta_livre, saudavel, versao_em,
)

PORTA_PADRAO = 8000
# Sem porta explícita, procura uma porta livre após a padrão.
PORTAS_ALTERNATIVAS = 20


def _porta(valor):
    try:
        numero = int(valor)
    except ValueError:
        raise argparse.ArgumentTypeError("informe um número de porta.") from None
    if not 1 <= numero <= 65535:
        raise argparse.ArgumentTypeError("a porta deve estar entre 1 e 65535.")
    return numero


def analisar(argv=None):
    parser = argparse.ArgumentParser(
        prog="mediaflow", description="Gerenciador local de mídia com interface web.",
    )
    parser.add_argument("--porta", type=_porta,
                        default=None,
                        help="porta local (padrão: 8000 ou MEDIAFLOW_PORT)")
    dados_padrao = "%%LOCALAPPDATA%%\\MediaFlow" if sys.platform == "win32" else "~/.local/share/mediaflow"
    parser.add_argument("--dados", type=Path, default=None,
                        help=f"diretório de dados (padrão: MEDIAFLOW_DATA_DIR ou {dados_padrao})")
    parser.add_argument("--sem-navegador", action="store_true", help="não abrir a interface; mostra o endereço")
    parser.add_argument("--diagnostico", action="store_true", help="verifica FFmpeg, FFprobe e Node.js sem iniciar o servidor")
    parser.add_argument("--relatorio", action="store_true",
                        help="mostra o relatório de problema (versão, sistema, dependências e registro, sem dados pessoais)")
    parser.add_argument("--versao", action="version", version=f"MediaFlow {__version__}")
    args = parser.parse_args(argv)
    # Porta escolhida (argumento ou MEDIAFLOW_PORT) é respeitada; a padrão pode ser contornada.
    args.porta_escolhida = args.porta is not None or "MEDIAFLOW_PORT" in os.environ
    if args.porta is None:
        try:
            args.porta = _porta(os.environ.get("MEDIAFLOW_PORT", str(PORTA_PADRAO)))
        except argparse.ArgumentTypeError as erro:
            parser.error(f"argument --porta: {erro}")
    return args


def mediaflow_em(porta, timeout=2.0):
    """Versão do MediaFlow respondendo na porta, ou None se for outro serviço."""
    return versao_em(porta, timeout)


def avisar(mensagem, dados, *, abrir_pagina):
    """
    Aviso que a pessoa precisa ver. No terminal, vai para a saída de erro;
    aberto pelo menu (sem terminal), vira também uma página local no navegador.
    """
    print(mensagem, file=sys.stderr, flush=True)
    if not abrir_pagina or (sys.stderr is not None and sys.stderr.isatty()):
        return
    from html import escape
    try:
        # Em logs/, que é do MediaFlow: um arquivo estranho na raiz faria a pasta de dados ser recusada no Windows.
        pagina = Path(dados) / "logs" / "aviso.html"
        pagina.parent.mkdir(parents=True, exist_ok=True)
        pagina.write_text(
            '<!DOCTYPE html><html lang="pt-BR"><head><meta charset="UTF-8"><title>MediaFlow</title>'
            '<style>body{font:16px/1.5 system-ui,sans-serif;color:#20201e;background:#f6f6f4;margin:0;padding:48px 24px}'
            'main{max-width:36rem;margin:auto}code{font-family:ui-monospace,monospace}</style></head>'
            f'<body><main><h1>MediaFlow {escape(__version__)}</h1><p>{escape(mensagem)}</p>'
            '<p>Se precisar de ajuda, rode <code>mediaflow --relatorio</code> no terminal e envie o resultado ao suporte.</p>'
            '</main></body></html>', encoding="utf-8")
        webbrowser.open(pagina.resolve().as_uri())
    except OSError:
        pass


def endereco_autorizado(endereco, token):
    return f"{endereco}/?{urlencode({'token': token})}" if token else endereco


def _abrir_quando_pronto(servidor, app, endereco):
    prazo = time.monotonic() + 30
    while not servidor.started:
        if servidor.should_exit or time.monotonic() > prazo:
            return
        time.sleep(0.05)
    janela.abrir(endereco_autorizado(endereco, app.state.token), app.state.dados)


def _abrir_existente(endereco, token, args, dados):
    # Instância do mesmo usuário: o token do diretório de dados autoriza a janela.
    autorizado = endereco_autorizado(endereco, token)
    if args.sem_navegador:
        print(f"Abra: {autorizado}")
    else:
        janela.abrir(autorizado, dados)
    return 0


def main(argv=None, *, executar_servidor=None):
    args = analisar(argv)
    if args.relatorio:
        from mediaflow.app import diretorio_dados
        from mediaflow.services.infraestrutura.relatorio import gerar
        print(gerar(diretorio_dados(args.dados)), end="")
        return 0
    if args.diagnostico:
        from mediaflow.services.infraestrutura.prontidao import diagnosticar
        problemas = diagnosticar()
        for problema in problemas:
            print(problema, file=sys.stderr)
        if problemas:
            return 1
        print("FFmpeg, FFprobe e Node.js disponíveis.")
        return 0

    endereco = f"http://{HOST}:{args.porta}"

    from mediaflow.app import diretorio_dados
    from mediaflow.services.infraestrutura.sessao import ler_token
    dados = diretorio_dados(args.dados)

    abrir_pagina = not args.sem_navegador
    token = ler_token(dados)
    candidatas = [args.porta] if args.porta_escolhida else [
        p for p in range(args.porta, args.porta + PORTAS_ALTERNATIVAS) if p <= 65535
    ]
    # Um MediaFlow já aberto em qualquer das portas: reaproveitar ou substituir.
    escolhida = None
    for porta in candidatas:
        if porta_livre(porta):
            continue
        versao = mediaflow_em(porta)
        if versao is None:
            continue
        endereco = f"http://{HOST}:{porta}"
        mesma = versao == __version__
        if mesma and saudavel(porta):
            print(f"MediaFlow {versao} já está em execução em {endereco}.")
            return _abrir_existente(endereco, token, args, dados)
        if saudavel(porta) and baixando(porta, token):
            # Não interrompe um download: abre a instância ativa e explica como trocar de versão.
            avisar(f"O MediaFlow {versao} está aberto e baixando. Ele continua até terminar; "
                   f"depois, feche-o e abra de novo para usar a versão {__version__}.", dados, abrir_pagina=abrir_pagina)
            return _abrir_existente(endereco, token, args, dados)
        motivo = f"a versão {versao}" if not mesma else f"um MediaFlow {versao} que não respondia corretamente"
        print(f"Encerrando {motivo} em {endereco} para abrir a {__version__}…", flush=True)
        if not encerrar(porta, token):
            avisar(f"Há um MediaFlow {versao} aberto em {endereco} que não pôde ser encerrado automaticamente. "
                   "Feche-o (ou reinicie a sessão) e abra o MediaFlow de novo.", dados, abrir_pagina=abrir_pagina)
            return 2
        escolhida = porta
        break
    if escolhida is None:
        escolhida = next((p for p in candidatas if porta_livre(p)), None)
    if escolhida is None:
        if args.porta_escolhida:
            avisar(f"A porta {args.porta} já está em uso por outro programa. "
                   f"Use --porta para escolher outra.", dados, abrir_pagina=abrir_pagina)
        else:
            avisar(f"As portas {candidatas[0]} a {candidatas[-1]} estão em uso por outros programas. "
                   f"Use --porta para escolher outra.", dados, abrir_pagina=abrir_pagina)
        return 2
    if escolhida != args.porta:
        print(f"A porta {args.porta} está em uso por outro programa; usando a {escolhida}.", flush=True)
    args.porta = escolhida
    endereco = f"http://{HOST}:{args.porta}"

    import uvicorn
    from mediaflow.app import criar_app

    app = criar_app(dados)
    # Uma versão nova pode pedir a esta que encerre (POST /api/encerrar), em ordem.
    app.state.encerrar = lambda: setattr(servidor, "should_exit", True)
    servidor = uvicorn.Server(uvicorn.Config(
        app, host=HOST, port=args.porta,
        proxy_headers=False, server_header=False, log_level="warning", workers=1,
    ))
    if not args.sem_navegador:
        threading.Thread(target=_abrir_quando_pronto, args=(servidor, app, endereco), daemon=True).start()
    print(f"MediaFlow {__version__} em {endereco}. Pressione Ctrl+C para encerrar.", flush=True)
    if args.sem_navegador:
        # O token já existe ou é criado agora; o servidor usará o mesmo valor.
        from mediaflow.services.infraestrutura.privado import preparar_diretorio
        from mediaflow.services.infraestrutura.sessao import carregar_ou_criar
        preparar_diretorio(dados)
        print(f"Abra: {endereco_autorizado(endereco, carregar_ou_criar(dados))}", flush=True)
    try:
        # Ctrl+C: o uvicorn encerra a fila e o supervisor e então re-emite o sinal (saída 130).
        if executar_servidor is None:
            servidor.run()
        else:
            executar_servidor(servidor, app, endereco)
    except SystemExit:
        # Falha no lifespan: o uvicorn encerra com código próprio; explicar ao usuário.
        if servidor.started:
            raise
    if not servidor.started:
        print("Não foi possível iniciar o MediaFlow. Veja a mensagem acima.", file=sys.stderr)
        if os.name == "nt":
            return 1  # A abertura do Windows mostra a causa em uma janela.
        avisar("Não foi possível iniciar o MediaFlow. Reinicie o computador e tente de novo. Se continuar, o arquivo "
               f"{dados / 'logs' / 'mediaflow.log'} traz o motivo.", dados, abrir_pagina=abrir_pagina)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
