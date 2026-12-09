# Roteiro destrutivo somente em uma conta descartável de VM Windows.
param(
    [Parameter(Mandatory)][string]$Anterior,
    [Parameter(Mandatory)][string]$Novo
)
$ErrorActionPreference = 'Stop'
$identidade = [Security.Principal.WindowsIdentity]::GetCurrent()
if ($identidade.Groups.Value -contains 'S-1-5-32-544') {
    throw 'Execute com a conta comum da VM descartável.'
}
$pasta = Join-Path $env:LOCALAPPDATA 'Programs\MediaFlow'
$dados = Join-Path $env:LOCALAPPDATA 'MediaFlow'
$preparo = Join-Path $pasta '.mediaflow-preparo'
$copia = Join-Path $pasta '.mediaflow-anterior'
$registro = 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\MediaFlow'
$Anterior = (Resolve-Path $Anterior).Path
$Novo = (Resolve-Path $Novo).Path
if ($Anterior -eq $Novo) { throw 'Use os dois instaladores distintos.' }
if ((Test-Path $pasta) -or (Test-Path $dados) -or (Test-Path $registro)) {
    throw 'A conta não está limpa. Não use dados reais neste teste.'
}
function Instalar([string]$arquivo) {
    (Start-Process -FilePath $arquivo -ArgumentList '/S' -Wait -PassThru).ExitCode
}
function Diagnosticar {
    & (Join-Path $pasta 'mediaflow.cmd') --diagnostico
    if ($LASTEXITCODE -ne 0) { throw 'Diagnóstico do motor falhou.' }
}
if ((Instalar $Anterior) -ne 0) { throw 'Instalação anterior falhou.' }
Diagnosticar
$site = Join-Path $pasta 'runtime\Lib\site-packages'
$obsoleto = Join-Path $site 'mediaflow_teste_obsoleto.dist-info'
New-Item -ItemType Directory -Path $obsoleto | Out-Null
Set-Content (Join-Path $obsoleto 'METADATA') 'Marcador de dependência antiga.'
$marcador = Join-Path $dados 'downloads\validacao-preservacao.txt'
New-Item -ItemType Directory -Force -Path (Split-Path $marcador) | Out-Null
Set-Content $marcador 'Dados sintéticos preservados.'
$extra = Join-Path $pasta 'arquivo-nao-gerenciado.txt'
Set-Content $extra 'Arquivo fora dos componentes gerenciados.'
$hash = (Get-FileHash $marcador -Algorithm SHA256).Hash
$launcher = Join-Path $pasta 'MediaFlow.exe'
$hashLauncher = (Get-FileHash $launcher -Algorithm SHA256).Hash
$versaoAnterior = (Get-ItemProperty $registro).DisplayVersion

# Bloqueia o lançador, após o runtime e o bin terem sido trocados.
# Um erro de renomeação deve restaurar os componentes já substituídos.
$trava = [IO.File]::Open($launcher, 'Open', 'Read', 'None')
try { $codigo = Instalar $Novo } finally { $trava.Dispose() }
if ($codigo -eq 0) { throw 'A substituição de um arquivo bloqueado deveria falhar.' }
if (!(Test-Path $obsoleto) -or (Test-Path $preparo) -or (Test-Path $copia)) {
    throw 'Recuperação não restaurou o estado anterior. Preserve o ambiente para inspeção.'
}
if ((Get-FileHash $launcher -Algorithm SHA256).Hash -ne $hashLauncher -or
    (Get-ItemProperty $registro).DisplayVersion -ne $versaoAnterior) {
    throw 'A tentativa interrompida alterou o lançador ou o registro anterior.'
}
Diagnosticar
'RECUPERACAO_OK'

$programas = Split-Path $pasta
function ArquivosRecuperacao {
    @(Get-ChildItem -LiteralPath $programas -Directory -Filter 'MediaFlow-recuperacao-*' |
        Select-Object -ExpandProperty FullName)
}
$antes = @(ArquivosRecuperacao)
if ((Instalar $Novo) -ne 0) { throw 'Atualização falhou.' }
$arquivos = @(ArquivosRecuperacao | Where-Object { $_ -notin $antes })
if ($arquivos.Count -ne 1) { throw 'A atualização não arquivou exatamente uma cópia.' }
$preservada = $arquivos[0]
if ((Test-Path $obsoleto) -or !(Test-Path (Join-Path $preservada 'runtime\Lib\site-packages\mediaflow_teste_obsoleto.dist-info'))) {
    throw 'Dependência obsoleta não foi isolada na cópia anterior.'
}
if ((Test-Path $preparo) -or (Test-Path $copia) -or !(Test-Path $extra) -or (Get-FileHash $marcador -Algorithm SHA256).Hash -ne $hash) {
    throw 'A atualização alterou dados ou deixou transação pendente.'
}
Diagnosticar
'ATUALIZACAO_OK'

# Reinstalação normal não exige mover a cópia anterior.
if ((Instalar $Novo) -ne 0) { throw 'Atualização subsequente falhou.' }
if ((Test-Path $copia) -or !(Test-Path $preservada) -or
    @(ArquivosRecuperacao | Where-Object { $_ -notin $antes }).Count -ne 2) {
    throw 'Uma cópia anterior foi alterada ou a instalação deixou recuperação pendente.'
}
Diagnosticar
'ATUALIZACAO_SUBSEQUENTE_OK'

# Uma transação incompleta continua bloqueada e preservada.
New-Item -ItemType Directory -Path $copia | Out-Null
$sentinela = Join-Path $copia 'validacao-pendente.txt'
Set-Content $sentinela 'Recuperação pendente sintética'
if ((Instalar $Novo) -eq 0) { throw 'Instalador deveria bloquear recuperação pendente.' }
if (!(Test-Path $sentinela) -or (Get-FileHash $marcador -Algorithm SHA256).Hash -ne $hash) {
    throw 'A tentativa alterou a recuperação pendente ou os dados.'
}
Remove-Item -LiteralPath $sentinela
Remove-Item -LiteralPath $copia
'PROTECAO_RECUPERACAO_OK'
"Conferência concluída. Cópia preservada: $preservada"
