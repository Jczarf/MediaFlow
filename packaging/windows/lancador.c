#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <wchar.h>

/* Saída de mediaflow.abertura_windows quando a pessoa já viu a explicação. */
#define FALHA_JA_EXPLICADA 3
/* Uma falha ao carregar aparece nos primeiros segundos; depois disso o aplicativo está aberto. */
#define ESPERA_MS 8000

static int falhar(const wchar_t *causa, DWORD codigo)
{
    wchar_t texto[512];
    swprintf(texto, ARRAYSIZE(texto),
             L"Não foi possível abrir o MediaFlow (%ls, código 0x%08lX).\n\n"
             L"Reinstale o aplicativo. Se continuar, envie esta mensagem ao suporte com o arquivo "
             L"%%LOCALAPPDATA%%\\MediaFlow\\logs\\abertura.log, se existir.", causa, codigo);
    MessageBoxW(NULL, texto, L"MediaFlow", MB_OK | MB_ICONERROR);
    return 1;
}

int WINAPI wWinMain(HINSTANCE instancia, HINSTANCE anterior, PWSTR argumentos, int mostrar)
{
    wchar_t pasta[32768];
    wchar_t python[32768];
    wchar_t comando[32768];
    STARTUPINFOW inicio = { .cb = sizeof inicio };
    PROCESS_INFORMATION processo;
    DWORD codigo = 0;
    DWORD tamanho = GetModuleFileNameW(NULL, pasta, ARRAYSIZE(pasta));
    wchar_t *barra = tamanho && tamanho < ARRAYSIZE(pasta) ? wcsrchr(pasta, L'\\') : NULL;

    if (!barra)
        return falhar(L"pasta não encontrada", GetLastError());
    *barra = L'\0';
    if (swprintf(python, ARRAYSIZE(python), L"%ls\\runtime\\pythonw.exe", pasta) < 0
        || swprintf(comando, ARRAYSIZE(comando), L"\"%ls\" -m mediaflow.abertura_windows", python) < 0)
        return falhar(L"caminho longo demais", 0);
    if (!CreateProcessW(python, comando, NULL, NULL, FALSE, 0, NULL, pasta, &inicio, &processo))
        return falhar(L"o programa não iniciou", GetLastError());
    CloseHandle(processo.hThread);
    /* Se terminar cedo com erro e ninguém explicou, explique aqui. */
    if (WaitForSingleObject(processo.hProcess, ESPERA_MS) == WAIT_OBJECT_0)
        GetExitCodeProcess(processo.hProcess, &codigo);
    CloseHandle(processo.hProcess);
    if (codigo != 0 && codigo != FALHA_JA_EXPLICADA)
        return falhar(L"o programa fechou ao abrir", codigo);
    return 0;
}
