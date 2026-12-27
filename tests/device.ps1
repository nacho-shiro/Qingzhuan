param([Parameter(Mandatory)][string]$Serial,[switch]$BuildOnly)
$ErrorActionPreference='Stop'
Set-Location (Split-Path $PSScriptRoot)
function CheckResult { if($LASTEXITCODE -ne 0){throw "Command failed ($LASTEXITCODE)"} }
$ff=if(Test-Path .tools/ffmpeg.exe){(Resolve-Path .tools/ffmpeg.exe).Path}else{(Get-Command ffmpeg).Source}
New-Item -ItemType Directory -Force build/testAssets | Out-Null
& $ff -v error -f lavfi -i color=teal:size=160x90:rate=24 -f lavfi -i sine=frequency=440 -t 1 -c:v libx264 -c:a aac -y build/testAssets/fixture.mp4
CheckResult
./build.ps1 -Smoke
if($BuildOnly){return}
$adb=if(Test-Path .tools/platform-tools/adb.exe){(Resolve-Path .tools/platform-tools/adb.exe).Path}else{(Get-Command adb).Source}
$existing=& $adb -s $Serial shell pm list packages --user 0 app.qingzhuan.qa
CheckResult
if($existing -contains 'package:app.qingzhuan.qa'){throw 'QA package exists. Use a clean test device to avoid changing existing app data.'}
& $adb -s $Serial install --user 0 build/smoke.apk
CheckResult
try {
 $job=Start-Job -ScriptBlock {param($path,$id) & $path -s $id shell am instrument -w app.qingzhuan.qa/app.qingzhuan.Smoke} -ArgumentList $adb,$Serial
 if(!(Wait-Job $job -Timeout 5)){& $adb -s $Serial shell am start -W -n app.qingzhuan.qa/app.qingzhuan.MainActivity}
 if(!(Wait-Job $job -Timeout 120)){throw 'Test timed out'}
 $result=Receive-Job $job | Out-String
 Write-Output $result
 if($result -notmatch 'tests=PASS'){throw 'Device test failed'}
} finally {
 if($job){Remove-Job -Job $job -Force}
 & $adb -s $Serial shell am force-stop --user 0 app.qingzhuan.qa
 & $adb -s $Serial uninstall --user 0 app.qingzhuan.qa
 CheckResult
}
