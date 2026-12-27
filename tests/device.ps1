param([Parameter(Mandatory)][string]$Serial)
$ErrorActionPreference='Stop'
Set-Location (Split-Path $PSScriptRoot)
$adb=if(Test-Path .tools/platform-tools/adb.exe){(Resolve-Path .tools/platform-tools/adb.exe).Path}else{(Get-Command adb).Source}
function CheckResult { if($LASTEXITCODE -ne 0){throw "Command failed ($LASTEXITCODE)"} }
New-Item -ItemType Directory -Force build/testAssets | Out-Null
ffmpeg -v error -f lavfi -i color=teal:size=160x90:rate=24 -f lavfi -i sine=frequency=440 -t 1 -c:v libx264 -c:a aac -y build/testAssets/fixture.mp4
CheckResult
./build.ps1
./build.ps1 -Smoke
& $adb -s $Serial install -r build/smoke.apk
CheckResult
try {
 $job=Start-Job -ScriptBlock {param($path,$id) & $path -s $id shell am instrument -w app.qingzhuan.preview/.Smoke} -ArgumentList $adb,$Serial
 if(!(Wait-Job $job -Timeout 3)){& $adb -s $Serial shell am start -W -n app.qingzhuan.preview/.MainActivity}
 if(!(Wait-Job $job -Timeout 90)){throw 'Test timed out'}
 $result=Receive-Job $job | Out-String
 Write-Output $result
 if($result -notmatch 'tests=PASS'){throw 'Device test failed'}
} finally {
 & $adb -s $Serial install -r Qingzhuan-0.6.1.apk
 CheckResult
}
