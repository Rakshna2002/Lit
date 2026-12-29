$ErrorActionPreference = 'Stop'
$project = Split-Path -Parent $MyInvocation.MyCommand.Path
$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } elseif ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT } else { throw 'Set ANDROID_HOME to your Android SDK directory.' }
$tools = Join-Path $sdk 'build-tools\34.0.0'
$platform = Join-Path $sdk 'platforms\android-34\android.jar'
$jdk = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin' } else { throw 'Set JAVA_HOME to JDK 17.' }
$env:PATH = $jdk + [IO.Path]::PathSeparator + $env:PATH
$python = (Get-Command python -ErrorAction Stop).Source
$build = Join-Path $project '.local'
$classes = Join-Path $build 'classes'
$generated = Join-Path $build 'generated'
$dex = Join-Path $build 'dex'
$result = Join-Path $project 'app\build\outputs\apk\debug'
New-Item -ItemType Directory -Force $build,$classes,$generated,$dex,$result | Out-Null
$resources = Join-Path $project 'app\src\main\res'
$manifest = Join-Path $project 'app\src\main\AndroidManifest.xml'
$compiled = Join-Path $build 'resources.zip'
$unsigned = Join-Path $build 'unsigned.apk'
$aligned = Join-Path $build 'aligned.apk'
$apk = Join-Path $result 'app-debug.apk'
foreach ($file in ($compiled,$unsigned,$aligned,$apk)) {
    if (Test-Path -LiteralPath $file) { Remove-Item -LiteralPath $file -Force }
}
& (Join-Path $tools 'aapt2.exe') compile --dir $resources -o $compiled
if ($LASTEXITCODE -ne 0) { throw 'Resource compile failed' }
& (Join-Path $tools 'aapt2.exe') link -o $unsigned -I $platform --manifest $manifest --java $generated $compiled
if ($LASTEXITCODE -ne 0) { throw 'Resource link failed' }
$sources = @(Get-ChildItem (Join-Path $project 'app\src\main\java') -Filter '*.java' -Recurse | ForEach-Object FullName)
$sources += @(Get-ChildItem $generated -Filter 'R.java' -Recurse | ForEach-Object FullName)
& (Join-Path $jdk 'javac.exe') -encoding UTF-8 -source 8 -target 8 -cp $platform -d $classes $sources
if ($LASTEXITCODE -ne 0) { throw 'Java compile failed' }
$classJar = Join-Path $build 'classes.jar'
& (Join-Path $jdk 'jar.exe') cf $classJar -C $classes .
if ($LASTEXITCODE -ne 0) { throw 'Class archive failed' }
& (Join-Path $tools 'd8.bat') --min-api 29 --lib $platform --output $dex $classJar
if ($LASTEXITCODE -ne 0) { throw 'DEX conversion failed' }
& $python -c 'import sys,zipfile; z=zipfile.ZipFile(sys.argv[1],"a"); z.write(sys.argv[2],"classes.dex"); z.close()' $unsigned (Join-Path $dex 'classes.dex')
if ($LASTEXITCODE -ne 0) { throw 'APK assembly failed' }
& (Join-Path $tools 'zipalign.exe') -f 4 $unsigned $aligned
if ($LASTEXITCODE -ne 0) { throw 'Zip alignment failed' }
$key = Join-Path $build 'debug.keystore'
if (-not (Test-Path -LiteralPath $key)) {
    & (Join-Path $jdk 'keytool.exe') -genkeypair -keystore $key -alias androiddebugkey -storepass android -keypass android -dname 'CN=Lit Debug,O=Local Development,C=US' -keyalg RSA -keysize 2048 -validity 10000
    if ($LASTEXITCODE -ne 0) { throw 'Debug key creation failed' }
}
& (Join-Path $tools 'apksigner.bat') sign --ks $key --ks-key-alias androiddebugkey --ks-pass pass:android --key-pass pass:android --out $apk $aligned
if ($LASTEXITCODE -ne 0) { throw 'Debug signing failed' }
& (Join-Path $tools 'apksigner.bat') verify --verbose $apk
if ($LASTEXITCODE -ne 0) { throw 'APK verification failed' }
Write-Output $apk
