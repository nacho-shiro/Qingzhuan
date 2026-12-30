[CmdletBinding(DefaultParameterSetName='Dev')]
param(
 [Parameter(ParameterSetName='Smoke')][switch]$Smoke,
 [Parameter(ParameterSetName='Unsigned')][switch]$Unsigned
)
$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
if(Test-Path .tools/jdk17.0.21_1){$env:JAVA_HOME="$PWD\.tools\jdk17.0.21_1"}
if(!$env:JAVA_HOME){throw "Set JAVA_HOME to JDK 17."}
$env:Path=(Join-Path $env:JAVA_HOME bin)+[IO.Path]::PathSeparator+$env:Path
$bt="$PWD\.tools\android-15"
$jar="$PWD\.tools\api36\android.jar"
if(!(Test-Path $jar) -or !(Test-Path "$bt/aapt2.exe")){
 $jar=Join-Path $env:ANDROID_HOME 'platforms/android-36/android.jar'
 $bt=Join-Path $env:ANDROID_HOME 'build-tools/35.0.0'
}
function CheckBuild {if($LASTEXITCODE -ne 0){throw "Build failed ($LASTEXITCODE)"}}
$work=Join-Path $PWD ('build/'+[guid]::NewGuid())
$classes="$work/classes"
$code="$work/code.jar"
$base="$work/base.apk"
$aligned="$work/aligned.apk"
$resources="$work/res.zip"
$assets='assets'
$manifest="$work/AndroidManifest.xml"
$sources=@('MainActivity.java','LocalMerge.java','MediaTools.java','Outputs.java','Documents.java','Streams.java','MediaOptions.java','MediaExport.java','MediaPreview.java','HevcEncoder.java')
$apk='build/dev.apk'
New-Item -ItemType Directory -Force .tools,$classes | Out-Null
# Keep self-built and instrumented APKs separate from the official installation.
$xml=Get-Content AndroidManifest.xml -Raw -Encoding UTF8
if($Smoke){
 $apk='build/smoke.apk'
 $sources+=@('tests/Smoke.java','tests/MediaSmoke.java')
 $xml=$xml.Replace('package="app.qingzhuan"','package="app.qingzhuan.qa"').Replace('android:label="轻转"','android:label="轻转 QA"')
 $xml=$xml.Replace('</application>','<provider android:authorities="app.qingzhuan.qa.fixture" android:name="app.qingzhuan.Smoke$Fixture" android:exported="false"/></application>')
 $xml=$xml.Replace('</manifest>','<instrumentation android:name="app.qingzhuan.Smoke" android:targetPackage="app.qingzhuan.qa"/></manifest>')
 $assets="$work/assets"
 Copy-Item assets $assets -Recurse
 Copy-Item build/testAssets/fixture.mp4 $assets
 Copy-Item build/testAssets/motion.mp4 $assets
} elseif($Unsigned){
 $apk='build/unsigned.apk'
} else {
 $xml=$xml.Replace('package="app.qingzhuan"','package="app.qingzhuan.dev"').Replace('android:label="轻转"','android:label="轻转 Dev"')
}
$xml | Set-Content -Encoding utf8 $manifest
& "$bt/aapt2.exe" compile --dir res -o $resources
CheckBuild
& "$bt/aapt2.exe" link -o $base -I $jar --manifest $manifest -A $assets $resources
CheckBuild
python scripts/media_deps.py --work $work
CheckBuild
$mediaJars=@("$work/ffmpeg-kit.jar","$work/smart-exception.jar","$work/smart-exception-common.jar")
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$bt/core-lambda-stubs.jar;$jar" -classpath ($mediaJars -join [IO.Path]::PathSeparator) -d $classes @sources
CheckBuild
jar cf $code -C $classes .
CheckBuild
java -cp "$bt/lib/d8.jar" com.android.tools.r8.D8 --lib $jar --min-api 26 --output $work $code @mediaJars
CheckBuild
jar uf $base -C $work classes.dex
CheckBuild
& "$bt/zipalign.exe" -P 16 -f 4 $base $aligned
CheckBuild
if($Unsigned){ Copy-Item $aligned $apk -Force }
else {
 if(!(Test-Path .tools/dev.jks)){
  keytool -genkeypair -keystore .tools/dev.jks -alias dev -keyalg RSA -keysize 2048 -storepass android -keypass android -validity 3650 -dname "CN=Qingzhuan Local Test"
  CheckBuild
 }
 java -jar "$bt/lib/apksigner.jar" sign --ks .tools/dev.jks --ks-pass pass:android --out $apk $aligned
 CheckBuild
 java -jar "$bt/lib/apksigner.jar" verify --verbose $apk
 CheckBuild
}
& "$bt/zipalign.exe" -c -P 16 4 $apk
CheckBuild
$details=& "$bt/aapt.exe" dump badging $apk
CheckBuild
# Check the actual binary manifest in every variant before it leaves the builder.
$expected=([xml]$xml).DocumentElement
$ns='http://schemas.android.com/apk/res/android'
$identity="package: name='$($expected.GetAttribute('package'))' versionCode='$($expected.GetAttribute('versionCode',$ns))' versionName='$($expected.GetAttribute('versionName',$ns))'"
if(!$details[0].StartsWith($identity,[StringComparison]::Ordinal)){throw 'APK package name or version differs from the build manifest.'}
$details | Select-Object -First 8
Write-Output "Built $apk"
