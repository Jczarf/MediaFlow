param(
    [Parameter(Mandatory)]
    [ValidateSet('Instalar', 'Interface', 'Remover')]
    [string]$Etapa,
    [string]$Instalador
)

$ErrorActionPreference = 'Stop'
$identidade = [Security.Principal.WindowsIdentity]::GetCurrent()
if ($identidade.Groups.Value -contains 'S-1-5-32-544') {
    throw 'Execute com a conta comum da VM descartável.'
}

$pasta = Join-Path $env:LOCALAPPDATA 'Programs\MediaFlow'
$dados = Join-Path $env:LOCALAPPDATA 'MediaFlow'
$atalho = Join-Path ([Environment]::GetFolderPath('Programs')) 'MediaFlow.lnk'
$registro = 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\MediaFlow'
$base = 'http://127.0.0.1:8000'
$marcador = Join-Path $dados 'downloads\validacao-preservacao.txt'

if ($Etapa -eq 'Instalar') {
    if ((Test-Path $pasta) -or (Test-Path $dados)) {
        throw 'Use uma conta descartável sem uma instalação anterior.'
    }
    $inst = Start-Process -FilePath $Instalador -ArgumentList '/S' -Wait -PassThru
    if ($inst.ExitCode -ne 0 -or !(Test-Path $atalho) -or !(Test-Path $registro)) {
        throw 'O instalador não criou o atalho ou o registro de desinstalação.'
    }
    Get-ItemProperty $registro -Name DisplayVersion | Select-Object -ExpandProperty DisplayVersion
    & (Join-Path $pasta 'mediaflow.cmd') --diagnostico
    if ($LASTEXITCODE -ne 0) { throw 'Diagnóstico do motor falhou.' }
    'INSTALACAO_OK'
    return
}

if ($Etapa -eq 'Interface') {
    Start-Process $atalho
    $fim = (Get-Date).AddSeconds(90)
    $info = $null
    do {
        Start-Sleep -Seconds 1
        try { $info = Invoke-RestMethod "$base/api/info" -TimeoutSec 3 } catch {}
    } until ($info -or (Get-Date) -gt $fim)
    if ($info.nome -ne 'MediaFlow') { throw 'O atalho não iniciou o servidor local.' }
    'SERVIDOR_OK'

    $token = (Get-Content (Join-Path $dados 'sessao.token') -Raw).Trim()
    $cab = @{ Authorization = "Bearer $token"; 'X-MediaFlow' = '1' }
    # Este perfil descartável segue o aceite exigido pelo aplicativo.
    $termos = Invoke-RestMethod "$base/api/termos" -Headers $cab
    if (!$termos.aceito) {
        if ((Invoke-RestMethod "$base/api/motor" -Headers $cab).pronto) {
            throw 'O motor ficou pronto antes do aceite dos termos.'
        }
        $aceite = @{ versao = $termos.versao; sha256 = $termos.sha256; confirmado = $true } | ConvertTo-Json
        Invoke-RestMethod "$base/api/termos" -Method Post -Headers $cab `
            -ContentType 'application/json' -Body $aceite | Out-Null
    }
    $estado = Invoke-RestMethod "$base/api/motor" -Headers $cab
    if (!$estado.pronto) { throw 'O motor instalado não ficou pronto.' }
    $destino = Join-Path $dados 'downloads'
    if (!(Test-Path $destino -PathType Container)) { throw 'Destino padrão ausente.' }
    $resposta = Invoke-WebRequest "$base/api/destino/abrir" -Method Post -Headers $cab `
        -ContentType 'application/json' -Body '{}' -UseBasicParsing -TimeoutSec 10
    if ($resposta.StatusCode -ne 204) { throw 'A API falhou ao abrir a pasta.' }
    $shell = New-Object -ComObject Shell.Application
    $achou = $false
    $fim = (Get-Date).AddSeconds(30)
    do {
        Start-Sleep -Seconds 1
        foreach ($janela in $shell.Windows()) {
            if ($janela.LocationURL -like 'file://*' -and ([uri]$janela.LocationURL).LocalPath -eq $destino) {
                $achou = $true
            }
        }
    } until ($achou -or (Get-Date) -gt $fim)
    if (!$achou) { throw 'O Explorer não mostrou a pasta de downloads.' }
    'EXPLORER_OK'
    'Confirme no desktop que o navegador padrão exibe o MediaFlow autorizado.'
    Set-Content $marcador -Value 'Arquivo descartável do teste de desinstalação.'
    return
}

if (!(Test-Path $marcador)) { throw 'Execute antes a etapa Interface.' }
$desinstalador = Join-Path $pasta 'Desinstalar MediaFlow.exe'
$remocao = Start-Process -FilePath $desinstalador -ArgumentList '/S' -Wait -PassThru
$fim = (Get-Date).AddSeconds(20)
while ((Test-Path $pasta) -and (Get-Date) -lt $fim) { Start-Sleep -Seconds 1 }
if ($remocao.ExitCode -ne 0 -or (Test-Path $pasta) -or (Test-Path $atalho) -or (Test-Path $registro)) {
    throw 'A desinstalação deixou arquivos, atalhos ou registros do programa.'
}
foreach ($arquivo in @('sessao.token', 'tarefas.sqlite3', 'downloads\validacao-preservacao.txt')) {
    if (!(Test-Path (Join-Path $dados $arquivo))) { throw 'A desinstalação alterou os dados do usuário.' }
}
if (Get-Process pythonw -ErrorAction SilentlyContinue) { throw 'O processo da interface ficou ativo.' }
'DESINSTALACAO_OK'
