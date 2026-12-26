# Developer packaging. No automatic certificate generation or trust changes.
param([Parameter(Mandatory=$true)][string]$Client,[string]$SigningThumbprint)
$ErrorActionPreference='Stop'
$kit=(Get-ChildItem 'C:\Program Files (x86)\Windows Kits\10\bin\*\x64\makeappx.exe'|Sort-Object FullName -Descending|Select-Object -First 1).Directory
$dir=New-Item -ItemType Directory -Path (Join-Path ([IO.Path]::GetTempPath()) ([guid]::NewGuid().ToString()))
$output=Join-Path (Get-Location) 'JX-Connect-x64.msix'
try {
 Copy-Item -LiteralPath $Client -Destination (Join-Path $dir.FullName 'JX-Connect.exe')
 [xml]$manifest=Get-Content (Join-Path $PSScriptRoot 'AppxManifest.xml') -Raw
 if($SigningThumbprint){
  if($SigningThumbprint -notmatch '^[a-f0-9]{40}$'){throw 'Invalid thumbprint'}
  $cert=Get-Item ('Cert:\CurrentUser\My\'+$SigningThumbprint)
  $manifest.Package.Identity.Publisher=$cert.Subject
 }
 $manifest.Save((Join-Path $dir.FullName 'AppxManifest.xml'))
 Add-Type -AssemblyName System.Drawing
 $icon=[Drawing.Image]::FromFile((Resolve-Path (Join-Path $PSScriptRoot '..\..\web\icon.png')).Path)
 try{
  foreach($item in @{Store=50;App=44;Tile=150}.GetEnumerator()){
   $bitmap=[Drawing.Bitmap]::new($icon,$item.Value,$item.Value)
   try{$bitmap.Save((Join-Path $dir.FullName ($item.Key+'.png')),[Drawing.Imaging.ImageFormat]::Png)}finally{$bitmap.Dispose()}
  }
 }finally{$icon.Dispose()}
 & (Join-Path $kit.FullName 'makeappx.exe') pack /d $dir.FullName /p $output /o
 if($LASTEXITCODE){throw 'Manifest validation or packaging failed'}
 if($SigningThumbprint){
  & (Join-Path $kit.FullName 'signtool.exe') sign /sha1 $SigningThumbprint /fd SHA256 $output
  if($LASTEXITCODE){throw 'Signing failed'}
 }else{Write-Warning 'Unsigned test package. Do not distribute or install.'}
}finally{Remove-Item -LiteralPath $dir.FullName -Recurse -Force}
