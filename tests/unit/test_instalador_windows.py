"""Verificações estáticas da receita NSIS; a execução exige Windows."""

from pathlib import Path
import re

RECEITA = Path(__file__).resolve().parents[2] / "packaging/windows/instalador.nsi"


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
