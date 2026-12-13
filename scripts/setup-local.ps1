$ErrorActionPreference='Stop'
Push-Location (Split-Path $PSScriptRoot)
try {
 if(-not (Test-Path '.env')) {
  function New-LocalSecret { $bytes=New-Object byte[] 24; $rng=[Security.Cryptography.RandomNumberGenerator]::Create(); try { $rng.GetBytes($bytes); return [BitConverter]::ToString($bytes).Replace('-','') } finally { $rng.Dispose() } }
  $dbPass=New-LocalSecret
  @("POSTGRES_PASSWORD=$dbPass","DATABASE_URL=postgresql://moviwallet:$dbPass@localhost:54329/moviwallet","ADMIN_EMAIL=admin@moviwallet.test","ADMIN_PASSWORD=$(New-LocalSecret)","READER_A_PASSWORD=$(New-LocalSecret)","READER_B_PASSWORD=$(New-LocalSecret)","API_PORT=3001","ADMIN_ORIGIN=http://localhost:3000") | Set-Content .env
 }
 & docker compose up -d --wait
 if($LASTEXITCODE -ne 0){throw 'No se pudo iniciar PostgreSQL. Abre Docker Desktop.'}
 & npm.cmd ci
 if($LASTEXITCODE -ne 0){throw 'No se pudieron instalar las dependencias.'}
 & npm.cmd run build
 if($LASTEXITCODE -ne 0){throw 'Falló la compilación.'}
 Write-Host 'Listo. Abre dos terminales: npm run api y npm run admin. Credenciales locales en .env (no compartir ni subir).'
} finally { Pop-Location }
