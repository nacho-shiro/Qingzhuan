param([switch]$Smoke,[switch]$Unsigned)
$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
if(Test-Path .tools/jdk17.0.21_1){$env:JAVA_HOME="$PWD\.tools\jdk17.0.21_1"}
$env:Path=(Join-Path $env:JAVA_HOME bin)+[IO.Path]::PathSeparator+$env:Path
$bt="$PWD\.tools\android-15"
$jar="$PWD\.tools\api36\android.jar"
if(!(Test-Path $jar)){
 $jar=Join-Path $env:ANDROID_HOME 'platforms/android-36/android.jar'
 $bt=Join-Path $env:ANDROID_HOME 'build-tools/35.0.0'
}
$work=Join-Path $PWD ('build/'+[guid]::NewGuid())
$classes="$work/classes"
$code="$work/code.jar"
$base="$work/base.apk"
$aligned="$work/aligned.apk"
$resources="$work/res.zip"
$assets='assets'
$manifest='AndroidManifest.xml'
$sources=@("MainActivity.java","LocalMerge.java","MediaTools.java","Outputs.java","Documents.java","Streams.java")
$apk='Qingzhuan-0.7.0.apk'
New-Item -ItemType Directory -Force .tools,$work|Out-Null
if($Smoke){
 $apk='build/smoke.apk'
 $sources+='tests/Smoke.java'
 $manifest="$work/AndroidManifest.xml"
 (Get-Content AndroidManifest.xml -Raw -Encoding UTF8).Replace('</manifest>','<instrumentation android:name=".Smoke" android:targetPackage="app.qingzhuan.preview"/></manifest>') | Set-Content -Encoding utf8 $manifest
 $assets="$work/assets"
 Copy-Item assets $assets -Recurse
 Copy-Item build/testAssets/fixture.mp4 $assets
}
if($Unsigned){$apk='build/unsigned.apk'}
function CheckBuild {if($LASTEXITCODE -ne 0){throw "Build failed: $LASTEXITCODE"}}
New-Item -ItemType Directory -Force $classes | Out-Null
& "$bt/aapt2.exe" compile --dir res -o $resources
CheckBuild
& "$bt/aapt2.exe" link -o $base -I $jar --manifest $manifest -A $assets $resources
CheckBuild
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$bt/core-lambda-stubs.jar;$jar" -d $classes @sources
CheckBuild
jar cf $code -C $classes .
CheckBuild
java -cp "$bt/lib/d8.jar" com.android.tools.r8.D8 --lib $jar --min-api 26 --output $work $code
CheckBuild
jar uf $base -C $work classes.dex
CheckBuild
& "$bt/zipalign.exe" -f 4 $base $aligned
CheckBuild
if($Unsigned){Copy-Item $aligned $apk -Force;return}
if(!(Test-Path .tools/preview.jks)){keytool -genkeypair -keystore .tools/preview.jks -alias preview -keyalg RSA -keysize 2048 -storepass android -keypass android -validity 3650 -dname "CN=Qingzhuan Preview";CheckBuild}
java -jar "$bt/lib/apksigner.jar" sign --ks .tools/preview.jks --ks-pass pass:android --out $apk $aligned
CheckBuild
& "$bt/zipalign.exe" -c 4 $apk
CheckBuild
java -jar "$bt/lib/apksigner.jar" verify --verbose $apk
CheckBuild
& "$bt/aapt.exe" dump badging $apk | Select-Object -First 10
