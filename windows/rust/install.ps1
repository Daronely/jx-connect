$ErrorActionPreference='Stop'
[Net.ServicePointManager]::SecurityProtocol=[Net.SecurityProtocolType]::Tls12
$dir=New-Item -ItemType Directory -Path (Join-Path ([IO.Path]::GetTempPath()) ([guid]::NewGuid().ToString()))
function Get-Asset($pattern){
 $items=@($release.assets|Where-Object {$_.name -cmatch $pattern})
 if($items.Count -ne 1){exit 2}
 $a=$items[0]
 if($a.browser_download_url -cne "https://github.com/Daronely/jx-connect/releases/download/$($release.tag_name)/$($a.name)" -or $a.digest -notmatch '^sha256:[a-f0-9]{64}$'){exit 2}
 $file=Join-Path $dir.FullName $a.name
 Invoke-WebRequest -UseBasicParsing -TimeoutSec 120 -Uri $a.browser_download_url -OutFile $file
 if("sha256:$((Get-FileHash -Algorithm SHA256 -LiteralPath $file).Hash)" -ne $a.digest){exit 2}
 return $file
}
try{
 $release=Invoke-RestMethod -UseBasicParsing -TimeoutSec 30 -Uri 'https://api.github.com/repos/Daronely/jx-connect/releases/latest'
 if($release.tag_name -notmatch '^v[0-9.]+$'){exit 2}
 if($env:JX_MODE -ne 'android'){
  $dest=Join-Path $env:LOCALAPPDATA 'JX Connect'
  $exe=Join-Path $dest 'JX-Connect.exe'
  if(Get-Process -Name JX-Connect -ErrorAction SilentlyContinue){exit 5}
  $client=Get-Asset '^JX-Connect\.exe$'
 }
 if($env:JX_MODE -ne 'desktop'){
  $apk=Get-Asset '^JX-SMS-Inbox-[0-9.]+\.apk$'
  $zip=Join-Path $dir.FullName 'tools.zip'
  Invoke-WebRequest -UseBasicParsing -TimeoutSec 150 -Uri 'https://dl.google.com/android/repository/platform-tools-latest-windows.zip' -OutFile $zip
  Expand-Archive -LiteralPath $zip -DestinationPath $dir.FullName
  $adb=Join-Path $dir.FullName 'platform-tools\adb.exe'
  if((& $adb -d get-state 2>$null) -ne 'device' -or $LASTEXITCODE -ne 0){exit 3}
  $result=& $adb -d install -r $apk
  if($LASTEXITCODE -ne 0 -or $result -notcontains 'Success'){exit 4}
 }
 if($client){
  New-Item -ItemType Directory -Force -Path $dest|Out-Null
  Copy-Item -LiteralPath $client -Destination $exe -Force
  $shortcut=(New-Object -ComObject WScript.Shell).CreateShortcut((Join-Path ([Environment]::GetFolderPath('Desktop')) 'JX Connect.lnk'))
  $shortcut.TargetPath=$exe
  $shortcut.Save()
  Start-Process -FilePath $exe
 }
}finally{Remove-Item -LiteralPath $dir.FullName -Recurse -Force -ErrorAction SilentlyContinue}
exit 0
