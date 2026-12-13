$ErrorActionPreference='Stop'
$projectRoot=Split-Path $PSScriptRoot
$folder=Join-Path $projectRoot '.local/backups'
New-Item -ItemType Directory -Path $folder -Force | Out-Null
$name='moviwallet-'+(Get-Date -Format 'yyyyMMdd-HHmmss')+'.dump'
$dest=Join-Path $folder $name
& docker compose --project-directory $projectRoot exec -T db pg_dump -U moviwallet -d moviwallet -n public -Fc -f "/tmp/$name"
if($LASTEXITCODE){throw 'Falló pg_dump'}
& docker compose --project-directory $projectRoot exec -T db pg_restore --list "/tmp/$name" | Out-Null
if($LASTEXITCODE){throw 'No se pudo leer el respaldo'}
& docker compose --project-directory $projectRoot cp "db:/tmp/$name" $dest
if($LASTEXITCODE){throw 'No se pudo copiar el respaldo'}
& docker compose --project-directory $projectRoot exec -T db unlink "/tmp/$name"
Get-Item $dest | Select-Object FullName,Length
