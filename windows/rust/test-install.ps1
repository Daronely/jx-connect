# CI only. Isolate the ADB fixture from the user's tools, registry and devices.
$ErrorActionPreference='Stop'
if($env:GITHUB_ACTIONS -ne 'true'){throw 'Requires a disposable runner'}
$stage=Join-Path $env:RUNNER_TEMP 'JX test with spaces'
$env:LOCALAPPDATA=$stage
$env:JX_STAGE=$stage
$env:JX_MODE='android'
$tools=Join-Path $stage 'JX Connect\platform-tools'
New-Item -ItemType Directory $tools -Force|Out-Null
Add-Type -OutputAssembly (Join-Path $tools 'adb.exe') -OutputType ConsoleApplication -TypeDefinition @'
using System;
class AdbFixture{
 public static int Main(string[] args){
 string s=String.Join(" ",args);
 string test=Environment.GetEnvironmentVariable("JX_TEST");
 if(s=="devices"){Console.WriteLine("fixture\t"+(test=="14"?"unauthorized":"device"));if(test=="13")Console.WriteLine("second\tdevice");return 0;}
 if(s=="-d get-state"){Console.WriteLine("device");return 0;}
 if(s.StartsWith("-d install -r ") && args.Length==4 && args[3].EndsWith("app.apk")){
  if(test=="4")return 1;Console.WriteLine("Success");return 0;
 }
 if(s=="-d shell dumpsys package org.jxconnect.inbox"){Console.WriteLine(test=="15"?"versionCode=20":"versionCode=21");return 0;}
 return 1;
 }
}
'@
foreach($expected in 0,4,13,14,15){
 $env:JX_TEST="$expected"
 & powershell.exe -NoProfile -NonInteractive -File ./install.ps1
 if($LASTEXITCODE -ne $expected){throw "Expected $expected, got $LASTEXITCODE"}
}
Write-Output 'USB fixture cases passed'
exit 0
