# Renders the dApp Store visuals from store\src\visuals.html with headless Chrome:
# icon-512.png, banner-1200x600.png and screenshots\01..07.png. Run from anywhere: .\store\make-visuals.ps1
$ErrorActionPreference = "Stop"
$project = Split-Path $PSScriptRoot -Parent
$out = Join-Path $PSScriptRoot "visuels"
New-Item -ItemType Directory -Force (Join-Path $out "captures") | Out-Null
$chrome = @("C:\Program Files\Google\Chrome\Application\chrome.exe", "C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe") | Where-Object { Test-Path $_ } | Select-Object -First 1
if (-not $chrome) { throw "Chrome ou Edge introuvable." }
$profileDir = Join-Path $env:TEMP "serein-visuals-profile"
$port = 3126
$env:PORT = "$port"
$server = Start-Process -FilePath "node" -ArgumentList @("`"$project\tools\serve-site.js`"", "`"$project`"") -PassThru -WindowStyle Hidden
try {
  Start-Sleep -Milliseconds 800
  $jobs = @(@{ q = "icon"; size = "512,512"; file = "icone-512.png" }, @{ q = "banner"; size = "1200,600"; file = "banniere-1200x600.png" })
  1..7 | ForEach-Object { $jobs += @{ q = "shot=$_"; size = "1080,1920"; file = ("captures\{0:D2}.png" -f $_) } }
  foreach ($j in $jobs) {
    $target = Join-Path $out $j.file
    Start-Process -FilePath $chrome -Wait -WindowStyle Hidden -ArgumentList @(
      "--headless=new", "--disable-gpu", "--hide-scrollbars", "--no-first-run", "--force-device-scale-factor=1",
      "--user-data-dir=`"$profileDir`"", "--virtual-time-budget=3000", "--window-size=$($j.size)",
      "--screenshot=`"$target`"", "http://localhost:$port/store/src/visuals.html?$($j.q)")
    Write-Host ("{0}  {1:N0} Ko" -f $j.file, ((Get-Item $target).Length / 1KB))
  }
} finally {
  Stop-Process -Id $server.Id -ErrorAction SilentlyContinue
  Remove-Item Env:\PORT -ErrorAction SilentlyContinue
}
