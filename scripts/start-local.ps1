$ErrorActionPreference='Stop'
$projectRoot=Split-Path $PSScriptRoot
$node=(Get-Command node.exe -ErrorAction Stop).Source
$logs=Join-Path $projectRoot '.local'
New-Item -ItemType Directory -Path $logs -Force | Out-Null
if(-not (Test-Path (Join-Path $projectRoot '.env'))){throw 'Ejecuta primero scripts/setup-local.ps1'}
& docker compose --project-directory $projectRoot up -d --wait
if($LASTEXITCODE -ne 0){throw 'No se pudo iniciar PostgreSQL. Abre Docker Desktop.'}
function Test-LocalUrl([string]$url) {
 try { $r=Invoke-WebRequest -Uri $url -TimeoutSec 5 -UseBasicParsing; return $r.StatusCode -eq 200 } catch {return $false}
}
if(-not (Get-NetTCPConnection -State Listen -LocalPort 3001 -ErrorAction SilentlyContinue)) {
 Start-Process -FilePath $node -ArgumentList '--env-file=../../.env','dist/main.js' -WorkingDirectory (Join-Path $projectRoot 'services/api') -WindowStyle Hidden -RedirectStandardOutput (Join-Path $logs 'api.log') -RedirectStandardError (Join-Path $logs 'api-error.log') | Out-Null
}
if(-not (Get-NetTCPConnection -State Listen -LocalPort 3000 -ErrorAction SilentlyContinue)) {
 Start-Process -FilePath $node -ArgumentList '../../node_modules/next/dist/bin/next','dev','--hostname','127.0.0.1','--port','3000' -WorkingDirectory (Join-Path $projectRoot 'apps/admin') -WindowStyle Hidden -RedirectStandardOutput (Join-Path $logs 'admin.log') -RedirectStandardError (Join-Path $logs 'admin-error.log') | Out-Null
}
$ready=$false
for($attempt=0;$attempt -lt 15;$attempt++) {
 if((Test-LocalUrl 'http://127.0.0.1:3001/api/v1/health') -and (Test-LocalUrl 'http://localhost:3000')){$ready=$true;break}
 Start-Sleep -Seconds 1
}
if(-not $ready){throw 'Los servicios no respondieron a tiempo. Consulta .local/api-error.log y .local/admin-error.log.'}
Write-Host 'Servidor y panel disponibles en segundo plano. Panel: http://localhost:3000. Registros en .local.'
