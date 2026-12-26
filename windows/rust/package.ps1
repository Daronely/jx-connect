param([Parameter(Mandatory=$true)][string]$Apk)
$ErrorActionPreference='Stop'
$env:RC=(Get-ChildItem 'C:\Program Files (x86)\Windows Kits\10\bin\*\x64\rc.exe'|Sort-Object FullName -Descending|Select-Object -First 1).FullName
if(!$env:RC){throw 'Windows SDK required'}
$env:JX_APK=(Resolve-Path $Apk).Path
if((Get-FileHash $env:JX_APK).Hash -ne '9362ea5fdf822244facf55be9c86e211d34c79f69285a07d595b456aeabf8890'){throw 'Wrong APK'}
cargo build --release --locked --bin JX-Connect
if($LASTEXITCODE){throw 'Client build failed'}
$env:JX_CLIENT=(Resolve-Path target/release/JX-Connect.exe).Path
cargo build --release --locked --bin JX-Setup
if($LASTEXITCODE){throw 'Setup build failed'}
if((Get-Item target/release/JX-Setup.exe).Length -lt ((Get-Item $env:JX_APK).Length+(Get-Item $env:JX_CLIENT).Length)){throw 'Bundle incomplete'}
