# Runs the tests, then builds and signs dist\GS-Control.apk with the installed Android SDK and JDK.
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
$tools = Join-Path $sdk 'build-tools\37.0.0'
$jar = Join-Path $sdk 'platforms\android-37.0\android.jar'
# Only java and javac are on PATH, so jar and keytool are taken from the JDK that java belongs to.
$jdk = (cmd /c 'java -XshowSettings:properties -version 2>&1' | Select-String 'java\.home = (.+)').Matches[0].Groups[1].Value.Trim()
$jartool = Join-Path $jdk 'bin\jar.exe'
$keytool = Join-Path $jdk 'bin\keytool.exe'

function Invoke-Step([string]$name, [scriptblock]$body) {
    & $body
    if ($LASTEXITCODE -ne 0) { throw "$name failed ($LASTEXITCODE)" }
}

if (Test-Path build) { Remove-Item build -Recurse -Force }
New-Item -ItemType Directory -Force build\test, build\gen, build\classes, build\dex, dist, signing | Out-Null

$proto = (Get-ChildItem app\src\com\gscontrol\app\proto\*.java).FullName
$tests = (Get-ChildItem test\*.java).FullName
Invoke-Step 'compile tests' { javac -encoding UTF-8 -nowarn -d build\test $proto $tests }
Invoke-Step 'ProtoTest' { java -cp build\test ProtoTest }
Invoke-Step 'EqTest' { java -cp build\test EqTest test\eq-reference.txt }
Invoke-Step 'StoreTest' { java -cp build\test StoreTest test\headset-memory.txt test\vendor-save.txt }

Invoke-Step 'aapt2 compile' { & "$tools\aapt2.exe" compile --dir app\res -o build\res.zip }
Invoke-Step 'aapt2 link' { & "$tools\aapt2.exe" link -o build\base.apk -I $jar --manifest app\AndroidManifest.xml --java build\gen build\res.zip }

# javac reads the file list from @file; paths contain a space, so each one is quoted with forward slashes.
$list = Get-ChildItem app\src, build\gen -Recurse -Filter *.java | ForEach-Object { '"' + $_.FullName.Replace('\', '/') + '"' }
[IO.File]::WriteAllLines("$PSScriptRoot\build\sources.txt", $list)
Invoke-Step 'javac' { javac -encoding UTF-8 -nowarn -Xlint:-options -source 8 -target 8 -bootclasspath "$jar;$tools\core-lambda-stubs.jar" -d build\classes '@build/sources.txt' }
Invoke-Step 'jar' { & $jartool cf build\classes.jar -C build\classes . }
Invoke-Step 'd8' { & "$tools\d8.bat" --release --min-api 26 --lib $jar --output build\dex build\classes.jar }

Copy-Item build\base.apk build\unsigned.apk
Invoke-Step 'add dex' { & $jartool uf build\unsigned.apk -C build\dex classes.dex }
Invoke-Step 'zipalign' { & "$tools\zipalign.exe" -f 4 build\unsigned.apk build\aligned.apk }

# The same key must sign every version, otherwise the phone refuses to update the app.
$key = 'signing\gs-control.jks'
$pass = 'signing\password.txt'
if (-not (Test-Path $key)) {
    [IO.File]::WriteAllText("$PSScriptRoot\$pass", [guid]::NewGuid().ToString('N'))
    Invoke-Step 'keytool' { & $keytool -genkeypair -keystore $key -storepass:file $pass -alias gs -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=GS Control' }
}
Invoke-Step 'apksigner' { & "$tools\apksigner.bat" sign --ks $key --ks-pass "file:$pass" --out dist\GS-Control.apk build\aligned.apk }
Invoke-Step 'verify' { & "$tools\apksigner.bat" verify dist\GS-Control.apk }
Get-Item dist\GS-Control.apk | Select-Object Name, Length
