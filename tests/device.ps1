param([Parameter(Mandatory)][string]$Serial,[switch]$BuildOnly)
$ErrorActionPreference='Stop'
Set-Location (Split-Path $PSScriptRoot)
function CheckResult { if($LASTEXITCODE -ne 0){throw "Command failed ($LASTEXITCODE)"} }
$ff=if(Test-Path .tools/ffmpeg.exe){(Resolve-Path .tools/ffmpeg.exe).Path}else{(Get-Command ffmpeg).Source}
New-Item -ItemType Directory -Force build/testAssets | Out-Null
& $ff -v error -f lavfi -i color=teal:size=160x90:rate=24 -f lavfi -i sine=frequency=440 -t 1 -c:v libx264 -c:a aac -y build/testAssets/fixture.mp4
CheckResult
& $ff -v error -f lavfi -i 'testsrc2=size=640x360:rate=30' -f lavfi -i 'aevalsrc=0.2*sin(2*PI*440*t)|0.2*sin(2*PI*880*t):s=48000' -f lavfi -i 'sine=frequency=660:sample_rate=48000' -t 2.4 -map 0:v -map 1:a -map 2:a -c:v libx264 -preset ultrafast -c:a aac -metadata title=QZ_TEST_ONLY -metadata:s:a:0 handler_name=QZ_TEST_ONLY_AUDIO -metadata:s:v:0 handler_name=QZ_TEST_ONLY_VIDEO -y build/testAssets/motion.mp4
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
 if(!(Wait-Job $job -Timeout 240)){throw 'Test timed out'}
 $result=Receive-Job $job | Out-String
 Write-Output $result
 if($result -notmatch 'tests=PASS 34-exports'){throw 'Device test failed'}
} finally {
 if($job){Remove-Job -Job $job -Force}
 & $adb -s $Serial shell am force-stop --user 0 app.qingzhuan.qa
 & $adb -s $Serial uninstall --user 0 app.qingzhuan.qa
 CheckResult
}
