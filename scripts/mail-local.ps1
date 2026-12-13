param([Parameter(Mandatory)][string]$Correo,[ValidateSet('verify','reset')][string]$Tipo='reset')
$sha=[Security.Cryptography.SHA256]::Create()
try {
 $bytes=$sha.ComputeHash([Text.Encoding]::UTF8.GetBytes($Correo.Trim().ToLowerInvariant()))
 $key=[BitConverter]::ToString($bytes).Replace('-','').ToLowerInvariant()
 $path=Join-Path (Split-Path $PSScriptRoot) ".local/mail/local/$key-$Tipo.txt"
 if(!(Test-Path -LiteralPath $path)){throw 'No hay un mensaje local para esa solicitud.'}
 if((Get-Item -LiteralPath $path).LastWriteTime -lt (Get-Date).AddMinutes(-10)){throw 'El código venció. Solicita otro.'}
 Get-Content -LiteralPath $path -Encoding UTF8
}finally{$sha.Dispose()}
