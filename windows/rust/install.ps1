$ErrorActionPreference='Stop'
$ProgressPreference='SilentlyContinue'
$phase=10
try {
 $mode=$env:JX_MODE
 $dir=$env:JX_STAGE
 $dest=Join-Path $env:LOCALAPPDATA 'JX Connect'
 $exe=Join-Path $dest 'JX-Connect.exe'
 $menu=Join-Path ([Environment]::GetFolderPath('Programs')) 'JX Connect.lnk'
 $desktop=Join-Path ([Environment]::GetFolderPath('Desktop')) 'JX Connect.lnk'
 $entry='HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\JXConnect'
 if($mode -ne 'android' -and (Get-Process -Name JX-Connect -ErrorAction SilentlyContinue)){exit 5}
 if($mode -eq 'remove'){
  $phase=21
  foreach($path in $menu,$desktop,$exe,(Join-Path $dest 'usb-ip.txt'),$entry){
   if(Test-Path -LiteralPath $path){Remove-Item -LiteralPath $path -Force}
  }
  exit 0
 }
 if($mode -ne 'desktop'){
  $phase=11
  $zip=Join-Path $dir 'tools.zip'
  $tools=Join-Path $dest 'platform-tools'
  $adb=Join-Path $tools 'adb.exe'
  if(!(Test-Path -LiteralPath $adb)){
   [Net.ServicePointManager]::SecurityProtocol=[Net.SecurityProtocolType]::Tls12
   Invoke-WebRequest -UseBasicParsing -TimeoutSec 120 -Uri 'https://dl.google.com/android/repository/platform-tools-latest-windows.zip' -OutFile $zip
   $phase=12
   Expand-Archive -LiteralPath $zip -DestinationPath $dir
   New-Item -ItemType Directory -Force -Path $dest|Out-Null
   Move-Item -LiteralPath (Join-Path $dir 'platform-tools') -Destination $tools
  }
  $phase=3
  $devices=@(& $adb devices | Where-Object {$_ -match '^\S+\s+(device|unauthorized|offline)\b' -and $_ -notmatch '^emulator-'})
  if($devices.Count -gt 1){exit 13}
  if($devices.Count -eq 0){exit 3}
  if($devices[0] -match 'unauthorized'){exit 14}
  if((& $adb -d get-state) -ne 'device' -or $LASTEXITCODE -ne 0){exit 3}
  if($mode -ne 'usb'){
   $phase=4
   $result=& $adb -d install -r (Join-Path $dir 'app.apk')
   if($LASTEXITCODE -ne 0 -or $result -notcontains 'Success'){exit 4}
   $phase=15
   $info=& $adb -d shell dumpsys package org.jxconnect.inbox
   if(!($info -match 'versionCode=21\b')){exit 15}
  }
 }
 if($mode -eq 'both' -or $mode -eq 'desktop'){
  $phase=16
  New-Item -ItemType Directory -Force -Path $dest|Out-Null
  Copy-Item -LiteralPath (Join-Path $dir 'client.exe') -Destination $exe -Force
  $uninstaller=Join-Path $dest 'JX-Setup.exe'
  if($env:JX_INSTALLER -ne $uninstaller){Copy-Item -LiteralPath $env:JX_INSTALLER -Destination $uninstaller -Force}
  $phase=17
  foreach($path in $menu,$desktop){
   $shortcut=(New-Object -ComObject WScript.Shell).CreateShortcut($path)
   $shortcut.TargetPath=$exe
   $shortcut.IconLocation=$exe+',0'
   $shortcut.Save()
  }
  New-Item -Path $entry -Force|Out-Null
  Set-ItemProperty $entry DisplayName 'JX Connect'
  Set-ItemProperty $entry DisplayVersion '0.21.0'
  Set-ItemProperty $entry DisplayIcon $exe
  Set-ItemProperty $entry UninstallString ([char]34+$uninstaller+[char]34+' --remove')
 }
 if($mode -eq 'usb' -or $mode -eq 'both'){
  $phase=18
  if(!(Test-Path -LiteralPath $exe)){exit 22}
  & $adb -d shell am start -n org.jxconnect.inbox/org.jxconnect.SmsInboxActivity | Out-Null
  $deadline=[DateTime]::UtcNow.AddSeconds(95)
  do{
   $row=& $adb -d shell content query --uri content://org.jxconnect.inbox.usb/info
   if($LASTEXITCODE -ne 0){exit 18}
   if(($row -join '') -match 'address=([0-9.]+), ca=([a-zA-Z0-9+/=]+)$'){break}
   Start-Sleep -Seconds 2
  }while([DateTime]::UtcNow -lt $deadline)
  if(($row -join '') -notmatch 'address=([0-9.]+), ca=([a-zA-Z0-9+/=]+)$'){exit 18}
  $addr=[ipaddress]$Matches[1]
  $phase=19
  $cert=[Security.Cryptography.X509Certificates.X509Certificate2]::new([Convert]::FromBase64String($Matches[2]))
  if($cert.Subject -ne 'CN=JX Connect local inbox' -or $cert.Issuer -ne $cert.Subject -or $cert.NotAfter -le (Get-Date) -or $cert.HasPrivateKey){exit 19}
  if(!(Test-Path ('Cert:\CurrentUser\Root\'+$cert.Thumbprint))){
   Add-Type -AssemblyName PresentationFramework
   $sha=[BitConverter]::ToString([Security.Cryptography.SHA256]::Create().ComputeHash($cert.RawData)).Replace('-',':')
   $message='Compare SHA-256 with Android. Trust this JX root for your Windows account only if it matches.'+[Environment]::NewLine+$sha
   if([Windows.MessageBox]::Show($message,'JX Connect','YesNo','Warning') -ne 'Yes'){exit 19}
   $store=[Security.Cryptography.X509Certificates.X509Store]::new('Root','CurrentUser')
   $store.Open('ReadWrite')
   try{$store.Add($cert)}finally{$store.Close()}
  }
  if(!(Test-Path ('Cert:\CurrentUser\Root\'+$cert.Thumbprint))){exit 19}
  $phase=20
  [IO.File]::WriteAllText((Join-Path $dest 'usb-ip.txt'),$addr.ToString())
 }
 if($mode -ne 'android'){
  $phase=20
  Start-Process -FilePath $exe
 }
 exit 0
}catch{exit $phase}
