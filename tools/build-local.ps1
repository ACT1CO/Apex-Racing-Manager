param([switch]$TestsOnly, [switch]$ApkOnly)
$ErrorActionPreference='Stop'
Set-Location -LiteralPath (Split-Path -Parent $PSScriptRoot)
$env:JAVA_TOOL_OPTIONS='-Dfile.encoding=UTF-8'
$kotlin=Join-Path (Split-Path -Parent $env:JAVA_HOME) 'plugins\Kotlin\kotlinc'
$gradle=(Get-Item "$env:GRADLE_USER_HOME\wrapper\dists\gradle-9.4.1-bin\*\*\lib" | Select-Object -First 1).FullName
$cache=Join-Path $env:GRADLE_USER_HOME 'caches\modules-2\files-2.1'
$libs=@("$kotlin\lib\kotlin-stdlib.jar","$gradle\kotlinx-serialization-json-jvm-1.9.0.jar","$gradle\kotlinx-serialization-core-jvm-1.9.0.jar","$gradle\kotlinx-coroutines-core-jvm-1.10.2.jar","$gradle\annotations-24.0.1.jar")
$tests=@((Get-Item "$cache\junit\junit\4.13.2\*\junit-4.13.2.jar").FullName,(Get-Item "$cache\org.hamcrest\hamcrest-core\1.3\*\hamcrest-core-1.3.jar").FullName)
$out=Join-Path $PWD '.work\local'
New-Item -ItemType Directory -Force $out | Out-Null
function Confirm-Step([string]$step) {
    if ($LASTEXITCODE -ne 0) {throw "$step failed ($LASTEXITCODE)"}
}
function Invoke-KotlinBuild([string[]]$sources,[string[]]$deps,[string]$output) {
    & java -cp "$kotlin\lib\*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-reflect -no-stdlib -jvm-target 17 -classpath ($deps -join ';') @sources -d $output
    Confirm-Step "Kotlin"
}
$game=@('simulation/src/main/kotlin')
if(Test-Path 'rendering/src/main/kotlin') { $game+='rendering/src/main/kotlin' }
if (!$ApkOnly) {
    $cases=@('dev.apex.sim.RaceTest','dev.apex.sim.CupTest')
    $sources=$game+@('simulation/src/test/kotlin')
    if(Test-Path 'rendering/src/test/kotlin') { $sources+='rendering/src/test/kotlin'; $cases+='dev.apex.scene.SceneTest' }
    Invoke-KotlinBuild $sources ($libs+$tests) "$out\tests.jar"
    & java -cp (($libs+$tests+@("$out\tests.jar")) -join ';') org.junit.runner.JUnitCore @cases
    Confirm-Step "JUnit"
}
if($TestsOnly) {return}
$bt=Join-Path $env:ANDROID_HOME 'build-tools\36.0.0'
$android=Join-Path $env:ANDROID_HOME 'platforms\android-36\android.jar'
$gen=Join-Path $out 'gen'
$classes=Join-Path $out 'classes'
New-Item -ItemType Directory -Force $gen,$classes | Out-Null
$manifest=(Get-Content -Raw -Encoding utf8 -LiteralPath 'app/src/main/AndroidManifest.xml').Replace('<manifest xmlns:android="http://schemas.android.com/apk/res/android">','<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="dev.apex.racing.preview" android:versionCode="3" android:versionName="0.2.0-preview"><uses-sdk android:minSdkVersion="26" android:targetSdkVersion="36"/>')
[IO.File]::WriteAllText("$out\AndroidManifest.xml",$manifest)
& "$bt\aapt2.exe" compile --dir app/src/main/res -o "$out\res.zip"
Confirm-Step "Resources"
& "$bt\aapt2.exe" link -I $android --manifest "$out\AndroidManifest.xml" --custom-package dev.apex.racing --java $gen -o "$out\base.apk" "$out\res.zip"
Confirm-Step "Link"
& javac --release 17 -d $classes "$gen\dev\apex\racing\R.java"
Confirm-Step "Resource classes"
& jar cf "$out\resources.jar" -C $classes .
Confirm-Step "Resource jar"
$appSources=$game+@('app/src/shared/kotlin','tools/offline/kotlin')
Invoke-KotlinBuild $appSources ($libs+@($android,"$out\resources.jar")) "$out\game.jar"
$d8=Join-Path (Split-Path -Parent $env:JAVA_HOME) 'plugins\android\lib\r8.jar'
& java -cp $d8 com.android.tools.r8.D8 --release --min-api 26 --lib $android --output "$out\dex.zip" "$out\resources.jar" "$out\game.jar" @libs
Confirm-Step "DEX"
Push-Location -LiteralPath $out
try {
    & jar xf dex.zip classes.dex
    Confirm-Step "Extract"
    # Package with jar so nested asset paths use Android separators on Windows.
    $root=Split-Path -Parent $PSScriptRoot
    & jar uf base.apk classes.dex -C $root assets
    Confirm-Step "Package"
    $entries = & jar tf base.apk
    Confirm-Step "Read APK entries"
    foreach ($asset in (Get-ChildItem -LiteralPath "$root\assets" -File -Recurse)) {
        $entry=$asset.FullName.Substring($root.Length+1).Replace('\','/')
        if ($entries -cnotcontains $entry) {throw "Missing APK entry: $entry"}
    }
    & "$bt\zipalign.exe" -f -p 4 base.apk aligned.apk
    Confirm-Step "Alignment"
    $signingKey=if ($env:APEX_DEBUG_KEYSTORE) {$env:APEX_DEBUG_KEYSTORE} else {'local-debug.jks'}
    if (!$env:APEX_DEBUG_KEYSTORE -and !(Test-Path 'local-debug.jks')) {
        & keytool -genkeypair -keystore local-debug.jks -storepass android -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 3650 -dname 'CN=Android Debug,O=Android,C=US'
        Confirm-Step "Debug signature"
    }
    $downloads=Join-Path $root 'downloads'
    New-Item -ItemType Directory -Force $downloads | Out-Null
    $apk=Join-Path $downloads 'Apex-Spa-Preview.apk'
    & java -jar "$bt\lib\apksigner.jar" sign --ks $signingKey --ks-pass pass:android --out $apk aligned.apk
    Confirm-Step "Sign"
    & java -jar "$bt\lib\apksigner.jar" verify --verbose $apk
    Confirm-Step "Verify"
    & "$bt\aapt2.exe" dump badging $apk | Select-String -Pattern "package:|sdkVersion|launchable-activity|targetSdkVersion"
    Confirm-Step "Manifest"
    $hash=(Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash.ToLowerInvariant()
    [IO.File]::WriteAllText("$apk.sha256","$hash  Apex-Spa-Preview.apk`n",[Text.UTF8Encoding]::new($false))
} finally {Pop-Location}
