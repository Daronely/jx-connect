param([string]$file,[switch]$InstallDesktop)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName UIAutomationClient
Add-Type -AssemblyName UIAutomationTypes
$env:WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS = '--force-renderer-accessibility --disable-gpu'
$process = Start-Process -FilePath (Resolve-Path $file).Path -PassThru
try {
  $found = $false
  for ($i=0; $i -lt 18; $i++) {
    Start-Sleep 1
    $process.Refresh()
    if ($process.HasExited) { throw "Early exit $file" }
    if ($process.MainWindowHandle -eq 0) { continue }
    try {
      $root = [Windows.Automation.AutomationElement]::FromHandle($process.MainWindowHandle)
      $nodes = $root.FindAll([Windows.Automation.TreeScope]::Descendants,[Windows.Automation.Condition]::TrueCondition)
      if ($i -eq 12) {
        Write-Output "Root $($root.Current.ClassName) $($nodes.Count) controls for $file"
        $nodes | Group-Object { $_.Current.ControlType.ProgrammaticName } | Format-Table Name, Count
      }
      foreach ($node in $nodes) {
        $label = $node.Current.Name
        if (($file -eq 'JX-Setup.exe' -and $label -match '\u0641\u0642\u0637 \u0648\u06cc\u0646\u062f\u0648\u0632') -or
            ($file -eq 'JX-Connect.exe' -and $label -match '\u062f\u0631\u062e\u0648\u0627\u0633\u062a \u0627\u062a\u0635\u0627\u0644|Request pairing|Android IP')) {
          $found = $true
          break
        }
      }
    } catch {
      if ($i -eq 12) { Write-Output $_.Exception.GetType().Name }
      continue
    }
    if ($found) { break }
  }
  if (!$found) {
    throw "No expected UI for $file"

  }
  if ($InstallDesktop) {
    if ($env:GITHUB_ACTIONS -ne 'true' -or $file -ne 'JX-Setup.exe') { throw 'Requires a disposable runner' }
    $node.GetCurrentPattern([Windows.Automation.InvokePattern]::Pattern).Invoke()
    $exe=Join-Path $env:LOCALAPPDATA 'JX Connect\JX-Connect.exe'
    for ($i=0;$i -lt 25;$i++) {
      if ((Test-Path $exe) -and (Get-Process -Name JX-Connect -ErrorAction SilentlyContinue)) {break}
      Start-Sleep 1
    }
    if (!(Test-Path $exe) -or (Get-FileHash $exe).Hash -ne (Get-FileHash ./JX-Connect.exe).Hash) {throw 'Desktop installation failed'}
    if (!(Test-Path (Join-Path ([Environment]::GetFolderPath('Programs')) 'JX Connect.lnk'))) {throw 'Start shortcut missing'}
    Get-Process -Name JX-Connect | Stop-Process -Force
    Write-Output 'Installed bundled desktop app and verified shortcut'
  }
  Write-Output "Verified $file startup and expected controls"
} finally {
  if (!$process.HasExited) { Stop-Process -Id $process.Id -Force }
}
