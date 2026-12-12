# Construit l'APK de release signé de Serein, prêt pour le Solana dApp Store.
# Le mot de passe de la clé est tapé ici (des étoiles s'affichent) et n'est écrit dans aucun fichier.
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

$key = Join-Path $env:USERPROFILE ".keystores\serein-release.jks"
if (-not (Test-Path $key)) {
    Write-Host "Clé introuvable : $key"
    Write-Host "Crée-la d'abord avec create-release-key.ps1."
    exit 1
}

$apk = "app\build\outputs\apk\release\app-release.apk"
Remove-Item $apk -ErrorAction SilentlyContinue

$sec = Read-Host "Mot de passe de la clé Serein" -AsSecureString
$ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($sec)
try {
    $env:SEREIN_KEYSTORE_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr)
    $env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
    Write-Host "Construction en cours (2 à 4 minutes)..."
    # --no-daemon: no Gradle process keeps the password in memory after the build.
    & .\gradlew.bat --no-daemon --console=plain -q :app:assembleRelease
    if ($LASTEXITCODE -ne 0) { throw "La construction a échoué." }
} finally {
    Remove-Item Env:SEREIN_KEYSTORE_PASSWORD -ErrorAction SilentlyContinue
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr)
}

if (-not (Test-Path $apk)) {
    Write-Host "Aucun APK signé : le mot de passe n'est sans doute pas le bon."
    exit 1
}

$buildTools = Get-ChildItem "$env:LOCALAPPDATA\Android\Sdk\build-tools" | Sort-Object { [version]$_.Name } | Select-Object -Last 1
$apksigner = Join-Path $buildTools.FullName "apksigner.bat"
$certs = & $apksigner verify --print-certs $apk
if ($LASTEXITCODE -ne 0) { throw "La signature de l'APK n'est pas valide." }
$certs | Where-Object { $_ -match "DN:|SHA-256" } | ForEach-Object { Write-Host $_ }
if ($certs -match "CN=Android Debug") { throw "APK signé avec la clé de debug : à ne pas envoyer." }

$version = (Select-String -Path "app\build.gradle.kts" -Pattern 'versionName = "(.+)"').Matches[0].Groups[1].Value
$code = (Select-String -Path "app\build.gradle.kts" -Pattern 'versionCode = (\d+)').Matches[0].Groups[1].Value
$out = Join-Path $PSScriptRoot "dist\serein-$version-$code.apk"
New-Item -ItemType Directory -Force (Split-Path $out) | Out-Null
Copy-Item $apk $out -Force
Write-Host ""
Write-Host "APK prêt : $out"
