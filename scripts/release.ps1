# Run locally. Private signing files and passwords are never part of the source or CI.
[CmdletBinding()]
param(
 [Parameter(Mandatory)][string]$KeyStore,
 [Parameter(Mandatory)][string]$Alias,
 [string]$WindowsPasswordFile,
 [string]$MediaSourceCache='.tools/media-sources'
)
$ErrorActionPreference='Stop'
Set-Location (Split-Path $PSScriptRoot)
function Confirm-Command { if ($LASTEXITCODE -ne 0) { throw "Release command failed ($LASTEXITCODE)" } }
function Get-ExternalFile([string]$Path) {
 $item=Get-Item -LiteralPath $Path -ErrorAction Stop
 if ($item.PSIsContainer -or $item.FullName.StartsWith("$PWD\",[StringComparison]::OrdinalIgnoreCase)) {
  throw 'Use signing files kept outside the repository.'
 }
 return $item.FullName
}
$key=Get-ExternalFile $KeyStore
if ($WindowsPasswordFile) { $passwordPath=Get-ExternalFile $WindowsPasswordFile }
$dirty=git status --porcelain
Confirm-Command
if ($dirty) { throw 'Commit the exact release sources before packaging.' }
[xml]$manifest=Get-Content AndroidManifest.xml -Raw -Encoding utf8
$android='http://schemas.android.com/apk/res/android'
$v=$manifest.manifest.GetAttribute('versionName',$android)
if ($manifest.manifest.package -ne 'app.qingzhuan' -or $v -notmatch '^\d+\.\d+\.\d+$') {throw 'Unexpected production identity.'}
$bt=if(Test-Path .tools/android-15/aapt2.exe){(Resolve-Path .tools/android-15).Path}else{Join-Path $env:ANDROID_HOME 'build-tools/35.0.0'}
$dest="dist/$v"
$apk="$dest/Qingzhuan-$v.apk"
$src="$dest/Qingzhuan-$v-source.zip"
$media="$dest/Qingzhuan-$v-media-sources.zip"
New-Item -ItemType Directory -Force $dest | Out-Null
./build.ps1 -Unsigned
python scripts/media_sources.py --cache $MediaSourceCache --output $media
Confirm-Command
$opts=@()
if ($WindowsPasswordFile) {
 $pw=ConvertTo-SecureString (Get-Content -Raw -LiteralPath $passwordPath).Trim()
 $opts=@('--ks-pass','env:QINGZHUAN_LOCAL_PASS')
}
try {
 if ($pw) { $env:QINGZHUAN_LOCAL_PASS=ConvertFrom-SecureString $pw -AsPlainText }
 java -jar "$bt/lib/apksigner.jar" sign --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true --v4-signing-enabled false --ks $key --ks-key-alias $Alias @opts --out $apk build/unsigned.apk
 Confirm-Command
} finally {
 if ($pw){Remove-Item Env:QINGZHUAN_LOCAL_PASS -ErrorAction SilentlyContinue; $pw.Dispose()}
}
& "$bt/zipalign.exe" -c -P 16 4 $apk
Confirm-Command
$report=java -jar "$bt/lib/apksigner.jar" verify --verbose --print-certs $apk
Confirm-Command
$cert='01c099a67eb22ce534ce74b68d59404594c9ff2ea1244f1f982d5dbeabc54bb2'
if (!($report -match "certificate SHA-256 digest: $cert$") -or
    !($report -match '^Verified using v2 .*: true$') -or !($report -match '^Verified using v3 .*: true$') -or
    !($report -match '^Number of signers: 1$')){throw 'Unexpected release signature'}
$report | Where-Object { $_ -match 'Verified using v[23] |certificate SHA-256' }
$badging=& "$bt/aapt2.exe" dump badging $apk
Confirm-Command
if(!($badging -match "^package: name='app\.qingzhuan' .* versionName='$v' ") -or ($badging -match '^uses-permission')){throw 'Unexpected package or permissions'}
git archive --format=zip --prefix="Qingzhuan-$v/" --output="$src" HEAD
Confirm-Command
python tests/package.py --apk $apk --source $src
Confirm-Command
$lines=foreach($item in $apk,$src,$media){
 $hash=Get-FileHash -LiteralPath $item -Algorithm SHA256
 "$($hash.Hash.ToLowerInvariant())  $(Split-Path $item -Leaf)"
}
$lines | Set-Content -Encoding ascii -LiteralPath "$dest/SHA256SUMS.txt"
$lines
