"""Verificações estáticas da receita NSIS; a execução exige Windows."""

from pathlib import Path
import re

RECEITA = Path(__file__).resolve().parents[3] / "packaging/windows/instalador.nsi"


def test_troca_de_componentes_sem_sobreposicao():
    texto = RECEITA.read_text()
    secao = texto.split('Section "MediaFlow" SEC_INSTALAR', 1)[1].split("SectionEnd", 1)[0]
    assert secao.index('SetOutPath "${PREPARO}"') < secao.index('File /r "${APP}\\*"')
    assert secao.index('WriteUninstaller "${PREPARO}') < secao.index('!insertmacro Substituir')
    trocas = re.findall(r'!insertmacro Substituir "([^"]+)" (\d+)', secao)
    itens = [item for item, _ in trocas]
    restaurados = re.findall(r'!insertmacro Restaurar "([^"]+)" (\d+)', secao)
    assert itens == ["runtime", "bin", "licencas", "MediaFlow.exe", "mediaflow.cmd", "Desinstalar MediaFlow.exe"]
    assert restaurados == trocas[::-1]
    assert [int(bit) for _, bit in trocas] == [1, 2, 4, 8, 16, 32]
    assert 'RMDir /r "${ANTERIOR}"' not in secao
    assert 'SetOutPath "$INSTDIR"' not in secao
    assert secao.index('Goto registrar') < secao.index("restaurar:") < secao.index("registrar:")


def test_instalacao_e_desinstalacao_protegem_recuperacao():
    texto = RECEITA.read_text()
    for prefixo in ("", "un."):
        funcao = texto.split(f"Function {prefixo}onInit" if prefixo else "Function .onInit", 1)[1].split("FunctionEnd", 1)[0]
        assert f"Call {prefixo}BloquearInstalador" in funcao
        assert f"Call {prefixo}ConferirRecuperacao" in funcao
    assert 'Local\\MediaFlow.Setup' in texto
    assert 'IfFileExists "${ANTERIOR}\\*.*" pendente' in texto
    assert 'IfFileExists "${PREPARO}\\*.*" pendente' in texto


def test_receita_gera_um_instalador_e_verifica_compatibilidade():
    construir = RECEITA.with_name("construir.sh").read_text()
    texto = RECEITA.read_text()
    assert re.findall(r'^instalador="([^"]+)"$', construir, re.M) == ["MediaFlow-$versao-windows-x86_64-Setup.exe"]
    assert construir.count('"-DSAIDA=$trabalho/$instalador"') == 1
    assert 'sha256sum "$instalador" > "$instalador.sha256"' in construir
    inicializacao = texto.split("Function .onInit", 1)[1].split("FunctionEnd", 1)[0]
    for regra in ("${IsNativeAMD64}", "${AtLeastBuild} 17763", "${IsNativeARM64}", "${AtLeastBuild} 22000"):
        assert regra in inicializacao


def test_arquiva_copia_concluida_sem_sobrescrever_recuperacao():
    texto = RECEITA.read_text()
    registrar = texto.split("    registrar:", 1)[1].split("SectionEnd", 1)[0]
    assert registrar.index("IfErrors falha_registro") < registrar.index("procurar_arquivo:")
    assert 'IfFileExists "$2" proximo_arquivo' in registrar
    assert 'Rename "${ANTERIOR}" "$2"' in registrar
    assert registrar.index('Rename "${ANTERIOR}" "$2"') < registrar.index("IfErrors falha_arquivo")
    assert 'RMDir /r "${ANTERIOR}"' not in registrar

def test_desinstalacao_recusa_programa_aberto_antes_de_remover():
    texto = RECEITA.read_text()
    funcao = texto.split("Function ${PREFIXO}ConferirAplicativoFechado", 1)[1].split("FunctionEnd", 1)[0]
    assert 'FindWindow $0 "MediaFlow.Tray" "MediaFlow"' in funcao
    assert "Abort" in funcao and "SendMessage" not in funcao
    secao = texto.split('Section "Uninstall"', 1)[1].split("SectionEnd", 1)[0]
    primeira_remocao = secao.index("RMDir /r")
    assert secao.index("Call un.ConferirAplicativoFechado") < primeira_remocao
    assert secao.index("Call un.ConferirRecuperacao") < primeira_remocao
    assert secao[:primeira_remocao].count("!insertmacro ConferirRaiz") == 4


def test_receita_preserva_avisos_nsis_antes_da_compilacao():
    construir = RECEITA.with_name("construir.sh").read_text()
    aviso = 'install -m644 "$trabalho/nsis/usr/share/doc/nsis-common/copyright" "$app/licencas/NSIS-copyright.txt"'
    assert construir.index('for deb in nsis nsis-common; do') < construir.index(aviso)
    assert construir.index(aviso) < construir.index('/makensis"')
    assert "NSIS-copyright.txt" in RECEITA.with_name("terceiros.md").read_text()
