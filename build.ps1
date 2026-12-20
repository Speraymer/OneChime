param([string]$Sdk=$env:ANDROID_HOME,[string]$Jdk=$env:JAVA_HOME,[string]$Python='python.exe')
$ErrorActionPreference = 'Stop'
if (!$Sdk -or !$Jdk) { throw 'Set ANDROID_HOME and JAVA_HOME, or pass -Sdk and -Jdk.' }
$env:JAVA_HOME=$Jdk
$bt=Join-Path $Sdk 'build-tools\35.0.0'
$android=Join-Path $Sdk 'platforms\android-35\android.jar'
$out=Join-Path $env:TEMP ("OneChime-" + [Guid]::NewGuid().ToString("N"))
Write-Output "Build directory $out"
function Invoke-BuildStep([string]$exe) {
    & $exe @args
    if ($LASTEXITCODE -ne 0) {throw "$exe failed with status $LASTEXITCODE"}
}
foreach($d in @('classes','testbin','gen','dex','res\raw')){
    New-Item -ItemType Directory -Path (Join-Path $out $d) -Force | Out-Null
}
Copy-Item -LiteralPath "$PSScriptRoot\src","$PSScriptRoot\test","$PSScriptRoot\AndroidManifest.xml" -Destination $out -Recurse
Copy-Item -LiteralPath "$PSScriptRoot\res\drawable","$PSScriptRoot\res\drawable-nodpi" -Destination "$out\res" -Recurse
Push-Location $out
try {
    Invoke-BuildStep $Python "$PSScriptRoot\chime.py" res\raw\chime.wav
    Invoke-BuildStep "$Jdk\bin\javac.exe" -encoding UTF-8 -d testbin src\Rule.java test\RuleTest.java
    Invoke-BuildStep "$Jdk\bin\java.exe" -cp testbin local.onechime.wx.RuleTest
    Invoke-BuildStep "$bt\aapt2.exe" compile --dir res -o resources.zip
    Invoke-BuildStep "$bt\aapt2.exe" link -o unsigned.apk -I $android --manifest AndroidManifest.xml --java gen -0 wav resources.zip
    $sources = (Get-ChildItem src,gen -Recurse -Filter *.java).FullName
    Invoke-BuildStep "$Jdk\bin\javac.exe" '-J-Duser.language=en' -encoding UTF-8 -source 8 -target 8 -bootclasspath "$bt\core-lambda-stubs.jar;$android" -d classes @sources
    Invoke-BuildStep "$Jdk\bin\jar.exe" cf code.jar -C classes .
    Invoke-BuildStep "$Jdk\bin\java.exe" -cp "$bt\lib\d8.jar" com.android.tools.r8.D8 --min-api 28 --lib $android --output dex code.jar
    Invoke-BuildStep $Python -c 'import zipfile;z=zipfile.ZipFile("unsigned.apk","a");z.write("dex/classes.dex","classes.dex",8);z.close()'
    Invoke-BuildStep "$bt\zipalign.exe" -f 4 unsigned.apk aligned.apk
    $keys=Join-Path $env:LOCALAPPDATA 'OneChime\signing'
    New-Item -ItemType Directory -Path $keys -Force | Out-Null
    $vault=Join-Path $keys 'password.dpapi'
    $ks=Join-Path $keys 'onechime.p12'
    if (!(Test-Path $vault) -and !(Test-Path $ks)) {
        $pass=[Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
        ConvertTo-SecureString $pass -AsPlainText -Force | ConvertFrom-SecureString | Set-Content -LiteralPath $vault
    }
    $protected=Get-Content -LiteralPath $vault | ConvertTo-SecureString
    $env:ONECHIME_KEY=[System.Net.NetworkCredential]::new('', $protected).Password
    if (!(Test-Path $ks)) {
        Invoke-BuildStep "$Jdk\bin\keytool.exe" '-J-Duser.language=en' -genkeypair -keystore $ks '-storepass:env' ONECHIME_KEY '-keypass:env' ONECHIME_KEY -alias app -dname 'CN=OneChime' -keyalg RSA -keysize 3072 -validity 10000 -storetype PKCS12
    }
    Invoke-BuildStep "$Jdk\bin\java.exe" -jar "$bt\lib\apksigner.jar" sign --ks $ks --ks-pass env:ONECHIME_KEY --out OneChime.apk aligned.apk
    Invoke-BuildStep "$Jdk\bin\java.exe" -jar "$bt\lib\apksigner.jar" verify --verbose OneChime.apk
    Invoke-BuildStep "$bt\zipalign.exe" -c 4 OneChime.apk
    Invoke-BuildStep "$bt\aapt2.exe" dump permissions OneChime.apk
    $target=Join-Path $PSScriptRoot '一声.apk'
    if (Test-Path $target) {Copy-Item -LiteralPath $target -Destination "$out\previous.apk"}
    Copy-Item -LiteralPath "$out\OneChime.apk" -Destination $target -Force
    Copy-Item -LiteralPath "$out\res\raw\chime.wav" -Destination "$PSScriptRoot\三声轻铃.wav" -Force
} finally {
    $env:ONECHIME_KEY=$null
    Pop-Location
}
