"""Permissões NTFS para dados que não podem ser lidos por outro usuário."""

import win32api
import win32con
import win32security as seguranca


def sid_usuario():
    token = seguranca.OpenProcessToken(win32api.GetCurrentProcess(), win32con.TOKEN_QUERY)
    try:
        sid, _ = seguranca.GetTokenInformation(token, seguranca.TokenUser)
        return sid
    finally:
        token.Close()


def _donos_aceitos():
    """
    O usuário e o dono padrão do que ele cria. Sem UAC (ou na conta
    Administrador), o Windows grava o grupo Administradores como dono: as
    pastas que o próprio MediaFlow criou precisam continuar sendo aceitas.
    """
    token = seguranca.OpenProcessToken(win32api.GetCurrentProcess(), win32con.TOKEN_QUERY)
    try:
        return sid_usuario(), seguranca.GetTokenInformation(token, seguranca.TokenOwner)
    finally:
        token.Close()


def pertence_ao_usuario(caminho):
    descritor = seguranca.GetNamedSecurityInfo(str(caminho), seguranca.SE_FILE_OBJECT,
                                               seguranca.OWNER_SECURITY_INFORMATION)
    return descritor.GetSecurityDescriptorOwner() in _donos_aceitos()


def restringir(caminho, *, diretorio=False):
    sid = seguranca.ConvertSidToStringSid(sid_usuario())
    flags = "OICI" if diretorio else ""
    descritor = seguranca.ConvertStringSecurityDescriptorToSecurityDescriptor(
        f"D:P(A;{flags};FA;;;{sid})(A;{flags};FA;;;SY)", seguranca.SDDL_REVISION_1,
    )
    seguranca.SetNamedSecurityInfo(
        str(caminho), seguranca.SE_FILE_OBJECT,
        seguranca.DACL_SECURITY_INFORMATION | seguranca.PROTECTED_DACL_SECURITY_INFORMATION,
        None, None, descritor.GetSecurityDescriptorDacl(), None,
    )
