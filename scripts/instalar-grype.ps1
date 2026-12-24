# Instalación local para Windows amd64. La actualización de datos corre en el backend.
$ErrorActionPreference = 'Stop'
$binGrype = Join-Path $PSScriptRoot '../backend/data/herramientas-piloto'
New-Item -ItemType Directory -Force -Path $binGrype | Out-Null
$zipGrype = Join-Path $binGrype 'grype_0.124.0_windows_amd64.zip'
$esperado = 'e9d699622f579ee1b0d59b2bac2a1acdde839a47f7fe38226310c694c278bcbb'
if (!(Test-Path -LiteralPath $zipGrype) -or (Get-FileHash -LiteralPath $zipGrype -Algorithm SHA256).Hash -ne $esperado) {
    Invoke-WebRequest -OutFile $zipGrype -Uri 'https://github.com/anchore/grype/releases/download/v0.124.0/grype_0.124.0_windows_amd64.zip'
}
if ((Get-FileHash -LiteralPath $zipGrype -Algorithm SHA256).Hash -ne $esperado) {
    throw 'El SHA-256 de la descarga de Grype no coincide.'
}
Add-Type -AssemblyName System.IO.Compression.FileSystem
$grypeExe = Join-Path $binGrype 'grype.exe'
$zipHandle = [System.IO.Compression.ZipFile]::OpenRead($zipGrype)
try {
    [System.IO.Compression.ZipFileExtensions]::ExtractToFile($zipHandle.GetEntry('grype.exe'), $grypeExe, $true)
} finally {
    $zipHandle.Dispose()
}
& $grypeExe version
