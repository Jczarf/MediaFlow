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
!define MUI_ICON "${ICONE}"
!define MUI_UNICON "${ICONE}"
!define MUI_FINISHPAGE_RUN "$INSTDIR\MediaFlow.exe"
!define MUI_FINISHPAGE_RUN_TEXT "Abrir o MediaFlow"
!define MUI_ABORTWARNING
!define MUI_WELCOMEFINISHPAGE_BITMAP "${__FILEDIR__}/instalador-lateral.bmp"
!define MUI_WELCOMEPAGE_TITLE "Instalar o MediaFlow ${VERSAO}"
!define MUI_WELCOMEPAGE_TEXT "Baixe vídeos e áudios para guardar no seu computador.$\r$\n$\r$\nA instalação vale só para esta conta do Windows e não pede senha de administrador. Se uma versão anterior estiver aberta, ela é fechada e atualizada; seus downloads e o histórico ficam.$\r$\n$\r$\nClique em Instalar para continuar."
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
VIAddVersionKey "Comments" "Código do MediaFlow sob licença MIT. Consulte licencas."

!macro EncerrarNaBandeja PREFIXO
Function ${PREFIXO}EncerrarNaBandeja
    FindWindow $0 "MediaFlow.Tray" "MediaFlow"
    ${If} $0 != 0
        SendMessage $0 ${WM_CLOSE} 0 0 /TIMEOUT=1500
        StrCpy $1 0
        ${DoWhile} $0 != 0
            Sleep 300
            FindWindow $0 "MediaFlow.Tray" "MediaFlow"
            IntOp $1 $1 + 1
            ${If} $1 >= 100
                ${ExitDo}
            ${EndIf}
        ${Loop}
        ${If} $0 != 0
            MessageBox MB_OK|MB_ICONEXCLAMATION "Encerre o MediaFlow pelo ícone perto do relógio (botão direito, Encerrar o MediaFlow) e tente novamente." /SD IDOK
            SetErrorLevel 1
            Abort
        ${EndIf}
        Sleep 300
    ${EndIf}
    # Um servidor iniciado pelo terminal não tem janela de bandeja.
    ${If} ${FileExists} "$INSTDIR\runtime\python314.dll"
        System::Call 'kernel32::CreateFileW(w "$INSTDIR\runtime\python314.dll", i 0x40000000, i 7, p 0, i 3, i 0x80, p 0) p .r0'
        ${If} $0 == -1
            MessageBox MB_OK|MB_ICONEXCLAMATION "Encerre o MediaFlow no terminal e tente novamente." /SD IDOK
            SetErrorLevel 1
            Abort
        ${EndIf}
        System::Call 'kernel32::CloseHandle(p r0)'
    ${EndIf}
FunctionEnd
!macroend
!insertmacro EncerrarNaBandeja ""
!insertmacro EncerrarNaBandeja "un."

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
FunctionEnd

Section "MediaFlow" SEC_INSTALAR
    Call EncerrarNaBandeja
    SetOutPath "$INSTDIR"
    File /r "${APP}\*"
    WriteUninstaller "$INSTDIR\Desinstalar MediaFlow.exe"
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
SectionEnd

Section "Uninstall"
    SetShellVarContext current
    Call un.EncerrarNaBandeja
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
