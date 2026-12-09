# Instalador de 32 bits: abre em qualquer Windows e, quando o sistema não serve, explica o motivo.
# O programa instalado é x64.
Target x86-unicode
RequestExecutionLevel user
SetCompressor /SOLID lzma
Name "MediaFlow"
BrandingText "MediaFlow ${VERSAO}"
OutFile "${SAIDA}"
InstallDir "$LOCALAPPDATA\Programs\MediaFlow"

!include "MUI2.nsh"
!include "LogicLib.nsh"
!include "WinVer.nsh"
!include "x64.nsh"
!define REGISTRO "Software\Microsoft\Windows\CurrentVersion\Uninstall\MediaFlow"
!define PREPARO "$INSTDIR\.mediaflow-preparo"
!define ANTERIOR "$INSTDIR\.mediaflow-anterior"
Var TravaInstalador
Var FalhaRestauracao
Var MovidosAnteriores
Var Promovidos
Var PreparoPronto
!define MUI_ICON "${ICONE}"
!define MUI_UNICON "${ICONE}"
!define MUI_FINISHPAGE_RUN "$INSTDIR\MediaFlow.exe"
!define MUI_FINISHPAGE_RUN_TEXT "Abrir o MediaFlow"
!define MUI_ABORTWARNING
!define MUI_WELCOMEFINISHPAGE_BITMAP "${__FILEDIR__}/instalador-lateral.bmp"
!define MUI_WELCOMEPAGE_TITLE "Instalar o MediaFlow ${VERSAO}"
!define MUI_WELCOMEPAGE_TEXT "Baixe vídeos e áudios para guardar no seu computador.$\r$\n$\r$\nA instalação vale só para esta conta do Windows e não pede senha de administrador. Conclua os downloads e feche o programa antes de atualizar. Os dados ficam fora da pasta de instalação. A cópia da versão anterior será preservada para conferência.$\r$\n$\r$\nClique em Instalar para continuar."
!define MUI_FINISHPAGE_TITLE "MediaFlow instalado"
!define MUI_FINISHPAGE_TEXT_LARGE
!define MUI_FINISHPAGE_TEXT "Clique em Concluir para abrir o MediaFlow no navegador. Depois, ele fica no menu Iniciar.$\r$\n$\r$\nEnquanto estiver aberto, um ícone fica perto do relógio. Para fechar de vez, clique nele com o botão direito e escolha Encerrar o MediaFlow."

!insertmacro MUI_PAGE_WELCOME
!insertmacro MUI_PAGE_INSTFILES
!insertmacro MUI_PAGE_FINISH
!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_LANGUAGE "PortugueseBR"

VIProductVersion "${VERSAO}.0"
VIAddVersionKey "ProductName" "MediaFlow"
VIAddVersionKey "ProductVersion" "${VERSAO}"
VIAddVersionKey "FileVersion" "${VERSAO}.0"
VIAddVersionKey "FileDescription" "Instalador do MediaFlow"
VIAddVersionKey "LegalCopyright" "MediaFlow — licença MIT"
VIAddVersionKey "Comments" "Código do MediaFlow sob licença MIT. Consulte licencas."

!macro ConferirAplicativo PREFIXO
!if "${PREFIXO}" == "un."
Function ${PREFIXO}ConferirAplicativoFechado
    # A desinstalação não encerra tarefas sem confirmação do usuário.
    FindWindow $0 "MediaFlow.Tray" "MediaFlow"
    ${If} $0 != 0
        MessageBox MB_OK|MB_ICONEXCLAMATION "Conclua as tarefas e encerre o MediaFlow pelo ícone perto do relógio (botão direito, Encerrar o MediaFlow) antes de desinstalar." /SD IDOK
        SetErrorLevel 1
        Abort
    ${EndIf}
    Call ${PREFIXO}ConferirTerminal
FunctionEnd
!endif

Function ${PREFIXO}ConferirTerminal
    # Um servidor iniciado pelo terminal não tem janela de bandeja.
    ${If} ${FileExists} "$INSTDIR\runtime\python314.dll"
        System::Call 'kernel32::CreateFileW(w "$INSTDIR\runtime\python314.dll", i 0x40000000, i 7, p 0, i 3, i 0x80, p 0) p .r0'
        ${If} $0 == -1
!if "${PREFIXO}" == ""
            ${If} $PreparoPronto == 1
                RMDir /r "${PREPARO}"
            ${EndIf}
!endif
            MessageBox MB_OK|MB_ICONEXCLAMATION "Encerre o MediaFlow no terminal e tente novamente." /SD IDOK
            SetErrorLevel 1
            Abort
        ${EndIf}
        System::Call 'kernel32::CloseHandle(p r0)'
    ${EndIf}
FunctionEnd
!macroend
!insertmacro ConferirAplicativo ""
!insertmacro ConferirAplicativo "un."

# Impede dois instaladores/desinstaladores de alterarem a mesma instalação.
!macro Trava PREFIXO
Function ${PREFIXO}BloquearInstalador
    System::Call 'kernel32::CreateMutexW(p 0, i 0, w "Local\MediaFlow.Setup") p .r0 ?e'
    Pop $1
    StrCpy $TravaInstalador $0
    ${If} $0 == 0
    ${OrIf} $1 == 183
        MessageBox MB_OK|MB_ICONEXCLAMATION "Já existe outra operação de instalação do MediaFlow ou não foi possível obter acesso exclusivo." /SD IDOK
        SetErrorLevel 1
        Abort
    ${EndIf}
FunctionEnd

Function ${PREFIXO}ConferirRecuperacao
    IfFileExists "${PREPARO}\*.*" pendente
    IfFileExists "${ANTERIOR}\*.*" pendente
    IfFileExists "${PREPARO}" pendente
    IfFileExists "${ANTERIOR}" pendente
    Return
    pendente:
        MessageBox MB_OK|MB_ICONEXCLAMATION "Há uma cópia de instalação anterior ou uma atualização interrompida em $INSTDIR. Preserve essas pastas e consulte o guia de recuperação antes de continuar." /SD IDOK
        SetErrorLevel 1
        Abort
FunctionEnd
!macroend
!insertmacro Trava ""
!insertmacro Trava "un."

# Junções e links não são diretórios de programa gerenciáveis com segurança.
!macro ConferirRaiz CAMINHO
    System::Call 'kernel32::GetFileAttributesW(w "${CAMINHO}") i .r0'
    ${If} $0 != -1
        IntOp $1 $0 & 0x400
        ${If} $1 != 0
            MessageBox MB_OK|MB_ICONSTOP "A instalação contém um caminho redirecionado. Preserve os arquivos e consulte o guia antes de continuar." /SD IDOK
            SetErrorLevel 1
            Abort
        ${EndIf}
    ${EndIf}
!macroend

# Cada componente é renomeado no mesmo volume, sem sobreposição de arquivos.
# Guarda exatamente quais renomeações foram concluídas nesta execução.
!macro Substituir ITEM BIT
    System::Call 'kernel32::GetFileAttributesW(w "$INSTDIR\${ITEM}") i .r0 ?e'
    Pop $1
    ${If} $0 != -1
        ClearErrors
        Rename "$INSTDIR\${ITEM}" "${ANTERIOR}\${ITEM}"
        IfErrors restaurar
        IntOp $MovidosAnteriores $MovidosAnteriores | ${BIT}
    ${ElseIf} $1 != 2
    ${AndIf} $1 != 3
        Goto restaurar
    ${EndIf}
    ClearErrors
    Rename "${PREPARO}\${ITEM}" "$INSTDIR\${ITEM}"
    IfErrors restaurar
    IntOp $Promovidos $Promovidos | ${BIT}
!macroend

# Recolhe somente os itens promovidos e devolve os antigos que foram movidos.
# Em caso de falha, nunca apaga a cópia de recuperação.
!macro Restaurar ITEM BIT
    IntOp $0 $Promovidos & ${BIT}
    ${If} $0 != 0
        ClearErrors
        Rename "$INSTDIR\${ITEM}" "${PREPARO}\${ITEM}"
        ${If} ${Errors}
            StrCpy $FalhaRestauracao 1
        ${EndIf}
    ${EndIf}
    IntOp $0 $MovidosAnteriores & ${BIT}
    ${If} $0 != 0
        ClearErrors
        Rename "${ANTERIOR}\${ITEM}" "$INSTDIR\${ITEM}"
        ${If} ${Errors}
            StrCpy $FalhaRestauracao 1
        ${EndIf}
    ${EndIf}
!macroend

Function .onInit
    ${If} ${IsNativeAMD64}
        ${IfNot} ${AtLeastBuild} 17763
            MessageBox MB_OK|MB_ICONSTOP "O MediaFlow precisa do Windows 10 versão 1809 ou mais recente, ou do Windows 11. Atualize pelo Windows Update e tente novamente." /SD IDOK
            SetErrorLevel 1
            Abort
        ${EndIf}
    ${ElseIf} ${IsNativeARM64}
        # A emulação de programas x64 só existe no Windows 11 para ARM.
        ${IfNot} ${AtLeastBuild} 22000
            MessageBox MB_OK|MB_ICONSTOP "Em computadores ARM, o MediaFlow precisa do Windows 11." /SD IDOK
            SetErrorLevel 1
            Abort
        ${EndIf}
    ${Else}
        MessageBox MB_OK|MB_ICONSTOP "O MediaFlow precisa de um Windows de 64 bits. Este computador usa a versão de 32 bits." /SD IDOK
        SetErrorLevel 1
        Abort
    ${EndIf}
    SetShellVarContext current
    StrCpy $INSTDIR "$LOCALAPPDATA\Programs\MediaFlow"
    Call BloquearInstalador
    Call ConferirRecuperacao
FunctionEnd

Function un.onInit
    SetShellVarContext current
    # O desinstalador preservado na cópia anterior não pode remover o ativo.
    ${If} $INSTDIR != "$LOCALAPPDATA\Programs\MediaFlow"
        MessageBox MB_OK|MB_ICONEXCLAMATION "Execute o desinstalador pela instalação ativa do MediaFlow." /SD IDOK
        SetErrorLevel 1
        Abort
    ${EndIf}
    Call un.BloquearInstalador
    Call un.ConferirRecuperacao
FunctionEnd

Section "MediaFlow" SEC_INSTALAR
    Call ConferirRecuperacao
    !insertmacro ConferirRaiz "$INSTDIR"
    !insertmacro ConferirRaiz "$INSTDIR\runtime"
    !insertmacro ConferirRaiz "$INSTDIR\bin"
    !insertmacro ConferirRaiz "$INSTDIR\licencas"
    FindWindow $0 "MediaFlow.Tray" "MediaFlow"
    ${If} $0 != 0
        MessageBox MB_OK|MB_ICONEXCLAMATION "Conclua as tarefas e encerre o MediaFlow antes de atualizar." /SD IDOK
        SetErrorLevel 1
        Abort
    ${EndIf}
    Call ConferirTerminal
    # Extrai e prepara o desinstalador antes de alterar a instalação ativa.
    ClearErrors
    SetOutPath "${PREPARO}"
    IfErrors falha_preparo
    File /r "${APP}\*"
    IfErrors falha_preparo
    ClearErrors
    WriteUninstaller "${PREPARO}\Desinstalar MediaFlow.exe"
    IfErrors falha_preparo
    IfFileExists "${PREPARO}\runtime\python314.dll" 0 falha_preparo
    IfFileExists "${PREPARO}\bin\ffmpeg.exe" 0 falha_preparo
    IfFileExists "${PREPARO}\licencas\MediaFlow-MIT.txt" 0 falha_preparo
    IfFileExists "${PREPARO}\MediaFlow.exe" 0 falha_preparo
    IfFileExists "${PREPARO}\mediaflow.cmd" 0 falha_preparo
    IfFileExists "${PREPARO}\Desinstalar MediaFlow.exe" 0 falha_preparo

    SetOutPath "$TEMP"
    FindWindow $0 "MediaFlow.Tray" "MediaFlow"
    ${If} $0 != 0
        RMDir /r "${PREPARO}"
        MessageBox MB_OK|MB_ICONEXCLAMATION "Conclua as tarefas e encerre o MediaFlow pelo ícone perto do relógio antes de atualizar." /SD IDOK
        SetErrorLevel 1
        Abort
    ${EndIf}
    StrCpy $PreparoPronto 1
    Call ConferirTerminal
    StrCpy $PreparoPronto 0
    ClearErrors
    CreateDirectory "${ANTERIOR}"
    IfErrors falha_preparo
    StrCpy $MovidosAnteriores 0
    StrCpy $Promovidos 0
    !insertmacro Substituir "runtime" 1
    !insertmacro Substituir "bin" 2
    !insertmacro Substituir "licencas" 4
    !insertmacro Substituir "MediaFlow.exe" 8
    !insertmacro Substituir "mediaflow.cmd" 16
    !insertmacro Substituir "Desinstalar MediaFlow.exe" 32
    ClearErrors
    RMDir "${PREPARO}"
    IfErrors falha_registro
    Goto registrar

    restaurar:
        StrCpy $FalhaRestauracao 0
        !insertmacro Restaurar "Desinstalar MediaFlow.exe" 32
        !insertmacro Restaurar "mediaflow.cmd" 16
        !insertmacro Restaurar "MediaFlow.exe" 8
        !insertmacro Restaurar "licencas" 4
        !insertmacro Restaurar "bin" 2
        !insertmacro Restaurar "runtime" 1
        ${If} $FalhaRestauracao == 0
            RMDir /r "${PREPARO}"
            RMDir "${ANTERIOR}"
            MessageBox MB_OK|MB_ICONEXCLAMATION "Não foi possível substituir os arquivos. A instalação anterior foi restaurada. Feche o MediaFlow e tente novamente." /SD IDOK
        ${Else}
            MessageBox MB_OK|MB_ICONSTOP "A recuperação não pôde ser concluída. Preserve as pastas .mediaflow-preparo e .mediaflow-anterior em $INSTDIR e consulte o guia." /SD IDOK
        ${EndIf}
        SetErrorLevel 1
        Abort

    falha_preparo:
        SetOutPath "$TEMP"
        MessageBox MB_OK|MB_ICONSTOP "Não foi possível preparar a instalação. Os arquivos ativos não foram substituídos. Confira o espaço livre e a pasta .mediaflow-preparo em $INSTDIR." /SD IDOK
        SetErrorLevel 1
        Abort

    registrar:
        ClearErrors
        CreateShortcut "$SMPROGRAMS\MediaFlow.lnk" "$INSTDIR\MediaFlow.exe"
        WriteRegStr HKCU "${REGISTRO}" "DisplayName" "MediaFlow"
        WriteRegStr HKCU "${REGISTRO}" "DisplayVersion" "${VERSAO}"
        WriteRegStr HKCU "${REGISTRO}" "Publisher" "MediaFlow"
        WriteRegStr HKCU "${REGISTRO}" "InstallLocation" "$INSTDIR"
        WriteRegStr HKCU "${REGISTRO}" "DisplayIcon" "$INSTDIR\MediaFlow.exe"
        WriteRegStr HKCU "${REGISTRO}" "UninstallString" '$\"$INSTDIR\Desinstalar MediaFlow.exe$\"'
        WriteRegStr HKCU "${REGISTRO}" "QuietUninstallString" '$\"$INSTDIR\Desinstalar MediaFlow.exe$\" /S'
        WriteRegDWORD HKCU "${REGISTRO}" "NoModify" 1
        WriteRegDWORD HKCU "${REGISTRO}" "NoRepair" 1
        SectionGetSize ${SEC_INSTALAR} $0
        WriteRegDWORD HKCU "${REGISTRO}" "EstimatedSize" $0
        IfErrors falha_registro
    RMDir "${ANTERIOR}"
    IfFileExists "${ANTERIOR}" 0 concluido
    # A troca terminou. A cópia passa a ser um arquivo de recuperação independente,
    # sem sobrescrever backups anteriores nem bloquear novas instalações.
    StrCpy $1 1
    procurar_arquivo:
        StrCpy $2 "$LOCALAPPDATA\Programs\MediaFlow-recuperacao-${VERSAO}-$1"
        IfFileExists "$2" proximo_arquivo
        IfFileExists "$2\*.*" proximo_arquivo
        ClearErrors
        Rename "${ANTERIOR}" "$2"
        IfErrors falha_arquivo
        MessageBox MB_OK|MB_ICONINFORMATION "A versão anterior foi preservada em $2. Não é necessário movê-la para atualizar ou desinstalar." /SD IDOK
        Goto concluido
    proximo_arquivo:
        IntOp $1 $1 + 1
        IntCmp $1 1000 falha_arquivo procurar_arquivo falha_arquivo
    falha_arquivo:
        MessageBox MB_OK|MB_ICONEXCLAMATION "A nova versão foi instalada, mas a cópia anterior não pôde ser arquivada. Ela permanece em $INSTDIR\.mediaflow-anterior. Preserve a cópia e consulte o guia." /SD IDOK
        SetErrorLevel 1
        Abort
    falha_registro:
        MessageBox MB_OK|MB_ICONEXCLAMATION "Os novos arquivos foram instalados, mas o registro ou atalho não pôde ser concluído. A cópia anterior foi preservada. Consulte o guia." /SD IDOK
        SetErrorLevel 1
        Abort
    concluido:
SectionEnd

Section "Uninstall"
    SetShellVarContext current
    Call un.ConferirRecuperacao
    !insertmacro ConferirRaiz "$INSTDIR"
    !insertmacro ConferirRaiz "$INSTDIR\runtime"
    !insertmacro ConferirRaiz "$INSTDIR\bin"
    !insertmacro ConferirRaiz "$INSTDIR\licencas"
    Call un.ConferirAplicativoFechado
    SetOutPath "$TEMP"
    RMDir /r "$INSTDIR\runtime"
    RMDir /r "$INSTDIR\bin"
    RMDir /r "$INSTDIR\licencas"
    ${If} ${FileExists} "$INSTDIR\runtime\*"
    ${OrIf} ${FileExists} "$INSTDIR\bin\*"
    ${OrIf} ${FileExists} "$INSTDIR\licencas\*"
        MessageBox MB_OK|MB_ICONEXCLAMATION "Feche os terminais que executam o MediaFlow e tente novamente." /SD IDOK
        SetErrorLevel 1
        Abort
    ${EndIf}
    Delete "$INSTDIR\MediaFlow.exe"
    Delete "$INSTDIR\mediaflow.cmd"
    Delete "$INSTDIR\Desinstalar MediaFlow.exe"
    Delete "$SMPROGRAMS\MediaFlow.lnk"
    DeleteRegKey HKCU "${REGISTRO}"
    RMDir "$INSTDIR"
SectionEnd
