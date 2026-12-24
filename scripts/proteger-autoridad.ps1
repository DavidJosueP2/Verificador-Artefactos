# Inicialización local de la autoridad. Se ejecuta una vez por servidor Windows.
[CmdletBinding()]
param([Parameter(Mandatory)][ValidateRange(1,[long]::MaxValue)][long]$CuentaGithub)
$ErrorActionPreference = 'Stop'

function Proteger-RecursoLocal([string]$Ruta) {
    $objeto = Get-Item -LiteralPath $Ruta -Force
    if ($objeto.Attributes -band [IO.FileAttributes]::ReparsePoint) { throw "Revisa el enlace de $Ruta" }
    $acl = Get-Acl -LiteralPath $objeto.FullName
    $acl.SetAccessRuleProtection($true,$false)
    foreach ($regla in @($acl.Access)) { $acl.RemoveAccessRuleSpecific($regla) }
    $herencia = if ($objeto.PSIsContainer) { 'ContainerInherit, ObjectInherit' } else { 'None' }
    foreach ($sid in @([Security.Principal.WindowsIdentity]::GetCurrent().User.Value,'S-1-5-18','S-1-5-32-544')) {
        $identidad = [Security.Principal.SecurityIdentifier]::new($sid)
        $acl.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new(
            $identidad,'FullControl',$herencia,'None','Allow'))
    }
    Set-Acl -LiteralPath $objeto.FullName -AclObject $acl
}

$directorio = Join-Path $HOME '.consta/autoridad'
New-Item -ItemType Directory -Force -Path $directorio | Out-Null
Proteger-RecursoLocal $directorio
$operadores = Join-Path $directorio 'operadores'
if (!(Test-Path -LiteralPath $operadores)) {
    New-Item -ItemType File -Path $operadores -Value "$CuentaGithub" | Out-Null
} elseif ((Get-Content -LiteralPath $operadores) -notcontains "$CuentaGithub") {
    throw "Ya existe una lista de operadores distinta. Se conserva su contenido."
}
Proteger-RecursoLocal $operadores
$raiz = Split-Path -Parent $PSScriptRoot
foreach ($relativa in @('.env','.github/credentials','backend/data/piloto-overleaf',
        'backend/data/frontend-select-qa/arrancar-backend-firma-foris.ps1',
        'backend/data/frontend-select-qa/arrancar-constructor-foris.ps1',
        'backend/data/frontend-select-qa/autorizaciones-foris-prueba-15.json')) {
    $ruta = Join-Path $raiz $relativa
    if (Test-Path -LiteralPath $ruta) {
        Proteger-RecursoLocal $ruta
        if (Test-Path -LiteralPath $ruta -PathType Container) {
            Get-ChildItem -LiteralPath $ruta -Force -File | ForEach-Object { Proteger-RecursoLocal $_.FullName }
        }
    }
}
Write-Output "Autoridad protegida para la cuenta GitHub $CuentaGithub."
