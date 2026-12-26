# Arranque del entorno Windows de Consta Origen. No imprime secretos de .env.
[CmdletBinding()]
param([switch]$Estado, [switch]$SinTunel)

$ErrorActionPreference = 'Stop'
$raiz = $PSScriptRoot
$logs = Join-Path $raiz 'backend/data/inicio'
$piloto = Join-Path $raiz 'backend/data/frontend-select-qa'
$api = 'http://127.0.0.1:8080/verificador-artefactos/api/acceso'
$web = 'http://localhost:4200'
$resultados = [System.Collections.Generic.List[object]]::new()
$shell = (Get-Process -Id $PID).Path

function Mostrar-Servicio($nombre, $ok, $detalle) {
    $marca = if ($ok) { 'OK' } else { 'REVISAR' }
    $color = if ($ok) { 'Green' } else { 'Yellow' }
    Write-Host ('[{0,-7}] {1,-17} {2}' -f $marca,$nombre,$detalle) -ForegroundColor $color
    $resultados.Add([bool]$ok)
}

function Esperar-Servicio([scriptblock]$prueba, [int]$segundos, $proceso = $null) {
    $fin = (Get-Date).AddSeconds($segundos)
    do {
        try { if (& $prueba) { return $true } } catch {}
        if ($Estado -or ($proceso -and $proceso.HasExited) -or (Get-Date) -ge $fin) { return $false }
        Start-Sleep -Seconds 2
    } while ($true)
}

function Iniciar-ProcesoLocal($nombre, $programa, $argumentos, $carpeta = $raiz) {
    Write-Host "Iniciando $nombre..."
    $archivo = Join-Path $logs ($nombre + '-' + (Get-Date -Format 'yyyyMMdd-HHmmss'))
    Start-Process -FilePath $programa -WorkingDirectory $carpeta -WindowStyle Hidden -PassThru `
        -ArgumentList $argumentos -RedirectStandardOutput "$archivo.log" -RedirectStandardError "$archivo.err.log"
}

function Probar-Puerto($puerto) {
    return [bool]([Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners() |
        Where-Object Port -eq $puerto)
}

function Comprobar-Local($nombre, $puerto, $prueba, $arrancar, $espera, $direccion) {
    try {
        $proceso = $null
        if (!(Esperar-Servicio $prueba 0) -and !$Estado -and !(Probar-Puerto $puerto)) {
            $proceso = & $arrancar
        }
        $ok = Esperar-Servicio $prueba $espera $proceso
        if ($ok) { Mostrar-Servicio $nombre $true $direccion }
        elseif (Probar-Puerto $puerto) { Mostrar-Servicio $nombre $false "Puerto $puerto ocupado, respuesta inesperada." }
        else { Mostrar-Servicio $nombre $false "Sin respuesta en $puerto. Consulta los registros." }
        return $ok
    } catch {
        Mostrar-Servicio $nombre $false $_.Exception.Message
        return $false
    }
}

function Consultar-Postgres($sql) {
    $valor = docker compose exec -T postgres psql -U verificador -d verificador -At -c $sql 2>$null
    if ($LASTEXITCODE -eq 0) { return $valor }
}

function Probar-Relay {
    try {
        Invoke-WebRequest 'http://127.0.0.1:8081/' -UseBasicParsing -TimeoutSec 3 | Out-Null
        return $false
    } catch {
        if (!$_.Exception.Response -or [int]$_.Exception.Response.StatusCode -ne 404) { return $false }
        $listener = Get-NetTCPConnection -LocalPort 8081 -State Listen | Select-Object -First 1
        return (Get-CimInstance Win32_Process -Filter "ProcessId=$($listener.OwningProcess)").CommandLine -match 'webhook_local\.py'
    }
}

function Buscar-Tunel {
    foreach ($p in Get-CimInstance Win32_Process -Filter "Name='cloudflared.exe'") {
        if ($p.CommandLine -notmatch '127\.0\.0\.1:8081\b') { continue }
        foreach ($socket in Get-NetTCPConnection -OwningProcess $p.ProcessId -State Listen -ErrorAction SilentlyContinue) {
            $base = "http://127.0.0.1:$($socket.LocalPort)"
            try {
                if ((Invoke-RestMethod "$base/ready" -TimeoutSec 2).readyConnections -lt 1) { continue }
                $dominio = (Invoke-RestMethod "$base/quicktunnel" -TimeoutSec 2).hostname
                if ($dominio -match '^[a-z0-9-]+\.trycloudflare\.com$') {
                    return "https://$dominio/verificador-artefactos/api/github/webhook"
                }
            } catch {}
        }
    }
}

Push-Location $raiz
try {
    if (!$Estado) { New-Item -ItemType Directory -Force -Path $logs | Out-Null }
    Write-Host 'Consta Origen | Entorno local' -ForegroundColor Cyan
    $motor = { docker info --format '{{.ServerVersion}}' *> $null; $LASTEXITCODE -eq 0 }
    $dockerOk = Esperar-Servicio $motor 0
    if (!$dockerOk -and !$Estado) {
        $desktop = Join-Path $env:ProgramFiles 'Docker/Docker/Docker Desktop.exe'
        if (Test-Path $desktop) {
            Write-Host 'Esperando Docker Desktop...'
            if (!(Get-Process 'Docker Desktop' -ErrorAction SilentlyContinue)) {
                Start-Process $desktop -WindowStyle Hidden
            }
            $dockerOk = Esperar-Servicio $motor 120
        }
    }
    Mostrar-Servicio 'Docker' $dockerOk $(if ($dockerOk) {'Motor disponible'} else {'Comprueba Docker Desktop'})
    $probarDb = { (Consultar-Postgres 'SELECT 1') -eq '1' }
    $db = $dockerOk -and (Esperar-Servicio $probarDb 0)
    if (!$db -and $dockerOk -and !$Estado) {
        Write-Host 'Iniciando PostgreSQL...'
        docker compose up -d --no-recreate postgres *> "$logs/postgres.log"
        $db = Esperar-Servicio $probarDb 90
    }
    Mostrar-Servicio 'PostgreSQL' $db $(if ($db) {'Consulta SQL correcta'} else {'Base verificador no disponible'})

    $backend = Comprobar-Local 'Backend' 8080 {
        $null -ne (Invoke-RestMethod $api -TimeoutSec 4).githubDisponible
    } {
        if (!$db) { throw 'Requiere PostgreSQL.' }
        $archivo = Join-Path $piloto 'arrancar-backend-firma-foris.ps1'
        if (!(Test-Path $archivo)) { throw "Falta el lanzador local $archivo" }
        Iniciar-ProcesoLocal 'backend' $shell "-NoProfile -File `"$archivo`""
    } 180 'http://localhost:8080/verificador-artefactos'

    $front = Comprobar-Local 'Angular' 4200 {
        (Invoke-WebRequest $web -UseBasicParsing -TimeoutSec 5).Content -match '<app-root'
    } {
        if (!(Test-Path frontend/node_modules/.bin/ng.cmd)) { throw 'Ejecuta npm ci en frontend para instalar Angular.' }
        Iniciar-ProcesoLocal 'angular' (Get-Command node.exe -ErrorAction Stop).Source 'node_modules/@angular/cli/bin/ng.js serve --host 0.0.0.0 --proxy-config proxy.conf.json' (Join-Path $raiz 'frontend')
    } 150 $web
    $github = $false
    if ($front -and $backend) {
        try { $github = (Invoke-RestMethod "$web/verificador-artefactos/api/acceso" -TimeoutSec 5).githubDisponible } catch {}
    }
    Mostrar-Servicio 'Proxy y GitHub' $github $(if ($github) {'API accesible y App configurada'} else {'Revisa el proxy y .env'})

    if ($db) {
        $contacto = { (Consultar-Postgres "SELECT consultado_en > now()-interval '30 seconds' FROM constructor_contacto") -eq 't' }
        $worker = Get-CimInstance Win32_Process -Filter "Name='python.exe'" |
            Where-Object { $_.CommandLine -match 'constructor\.py' -and $_.CommandLine -match 'construcciones-foris' }
        $proceso = $null
        try {
            if (!$worker -and !$Estado -and $github) {
                $archivo = Join-Path $piloto 'arrancar-constructor-foris.ps1'
                if (!(Test-Path $archivo)) { throw "Falta el lanzador local $archivo" }
                $proceso = Iniciar-ProcesoLocal 'worker' $shell "-NoProfile -File `"$archivo`""
            }
            $activo = ($worker -or $proceso) -and (Esperar-Servicio $contacto 18 $proceso)
            if (!$activo -and ($worker -or $proceso)) {
                $activo = (Consultar-Postgres "SELECT EXISTS(SELECT FROM github_construccion WHERE estado='COMPILANDO' AND actividad_en>now()-interval '30 seconds')") -eq 't'
            }
            Mostrar-Servicio 'Worker' $activo $(if ($activo) {'Proceso y actividad recientes'} else {'Sin contacto reciente con la cola'})
        } catch { Mostrar-Servicio 'Worker' $false $_.Exception.Message }
        $base = Esperar-Servicio { (Consultar-Postgres "SELECT valida AND construida>now()-interval '120 hours' FROM sca_base") -eq 't' } 0
        Mostrar-Servicio 'Grype' $base $(if ($base) {'Base vigente registrada'} else {'Base pendiente o vencida'})
    } else {
        Mostrar-Servicio 'Worker y Grype' $false 'Sin PostgreSQL no se puede confirmar su estado.'
    }

    $relay = Comprobar-Local 'Relay' 8081 ${function:Probar-Relay} {
        Iniciar-ProcesoLocal 'relay' 'python.exe' '-u scripts/webhook_local.py'
    } 15 'http://127.0.0.1:8081'
    if (!$SinTunel) {
        try {
            $tunel = Buscar-Tunel
            if (!$tunel -and $relay -and !$Estado) {
                $cf = Iniciar-ProcesoLocal 'cloudflare' 'cloudflared.exe' 'tunnel --url http://127.0.0.1:8081'
                $fin = (Get-Date).AddSeconds(45)
                do {
                    Start-Sleep -Seconds 3
                    $tunel = Buscar-Tunel
                } until ($tunel -or $cf.HasExited -or (Get-Date) -gt $fin)
            }
            Mostrar-Servicio 'Cloudflare' ([bool]$tunel) $(if ($tunel) {'Conectado al relay'} else {'Sin conexiones activas al puerto 8081'})
            if ($tunel) {
                Write-Host "Webhook para GitHub: $tunel"
                Write-Host 'Si la URL cambio, actualizala en la GitHub App.'
            }
        } catch { Mostrar-Servicio 'Cloudflare' $false $_.Exception.Message }
    }
    $fallos = @($resultados | Where-Object { !$_ }).Count
    Write-Host "Servicios correctos: $($resultados.Count-$fallos)/$($resultados.Count) | Registros: $logs"
    if ($front) { Write-Host "$web/proyectos" -ForegroundColor Cyan }
    if ($fallos) { exit 1 }
} finally {
    Pop-Location
}
