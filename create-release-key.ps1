# Crée la clé de signature de Serein, une seule fois pour toute la vie de l'app.
# Le mot de passe est tapé ici (des étoiles s'affichent) et passé à keytool par une variable
# d'environnement de ce seul processus : il n'est écrit dans aucun fichier.
$ErrorActionPreference = "Stop"

$dir = Join-Path $env:USERPROFILE ".keystores"
$key = Join-Path $dir "serein-release.jks"
$keytool = "C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe"

if (Test-Path $key) {
    Write-Host "La clé existe déjà : $key"
    Write-Host "Rien n'a été changé."
    exit 1
}

function Read-Secret([string]$prompt) {
    $sec = Read-Host $prompt -AsSecureString
    $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($sec)
    try { return [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr) }
}

Write-Host ""
Write-Host "Choisis un mot de passe d'au moins 12 caractères pour la clé de Serein."
Write-Host "Range-le tout de suite dans ton gestionnaire de mots de passe : sans lui, plus aucune mise à jour possible."
Write-Host ""
$first = Read-Secret "Mot de passe"
if ($first.Length -lt 12) { Write-Host "Trop court : 12 caractères au moins. Relance le script."; exit 1 }
$second = Read-Secret "Le même, une deuxième fois"
if ($first -ne $second) { Write-Host "Les deux ne sont pas identiques. Relance le script."; exit 1 }

New-Item -ItemType Directory -Force $dir | Out-Null
$env:SEREIN_KEYSTORE_PASSWORD = $first
try {
    & $keytool -genkeypair -keystore $key -storetype PKCS12 -alias serein `
        -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Serein" `
        -storepass:env SEREIN_KEYSTORE_PASSWORD -keypass:env SEREIN_KEYSTORE_PASSWORD
    if ($LASTEXITCODE -ne 0) { throw "keytool a échoué." }
    Write-Host ""
    Write-Host "Empreinte de la clé (à garder avec le mot de passe) :"
    & $keytool -list -keystore $key -alias serein -storepass:env SEREIN_KEYSTORE_PASSWORD |
        Select-String "SHA-256|SHA256" | ForEach-Object { Write-Host $_.Line.Trim() }
} finally {
    Remove-Item Env:SEREIN_KEYSTORE_PASSWORD -ErrorAction SilentlyContinue
    $first = $null; $second = $null
}

Write-Host ""
Write-Host "Clé créée : $key"
Write-Host "Fais maintenant une copie de ce fichier sur une clé USB ou dans ton gestionnaire de mots de passe."
