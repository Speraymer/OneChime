param([string]$Sdk=$env:ANDROID_HOME,[string]$Jdk=$env:JAVA_HOME,[string]$Gradle='gradle.bat',[string]$LocalJars='')
$ErrorActionPreference='Stop'
if (!$Sdk -or !$Jdk) { throw 'Set ANDROID_HOME and JAVA_HOME, or pass -Sdk and -Jdk.' }
$env:JAVA_HOME=$Jdk
$env:ANDROID_HOME=$Sdk
$root=Split-Path -Parent $PSScriptRoot
$out=Join-Path $env:TEMP ('OneChimeQA-'+[Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $out,"$out\qa" | Out-Null
Copy-Item -LiteralPath "$root\src","$root\res" -Destination $out -Recurse
New-Item -ItemType Directory -Path "$out\res\raw" | Out-Null
if (!(Test-Path -LiteralPath "$root\三声轻铃.wav")) { throw 'Run build.ps1 first to generate the chime.' }
Copy-Item "$root\三声轻铃.wav" "$out\res\raw\chime.wav"
Copy-Item "$PSScriptRoot\*.java" "$out\qa"
Copy-Item "$PSScriptRoot\build.gradle" $out
(Get-Content "$root\AndroidManifest.xml" -Raw).Replace('package="local.onechime.wx"', '') | Set-Content "$out\AndroidManifest.xml"
'rootProject.name="OneChimeQA"' | Set-Content "$out\settings.gradle"
'android.useAndroidX=true' | Set-Content "$out\gradle.properties"
Push-Location $out
try {
    $flags=@()
    if ($LocalJars) {
        $flags=@('--offline')
        (Get-Content 'build.gradle' -Raw).Replace("systemProperty 'robolectric.dependency.repo.url', 'https://repo.maven.apache.org/maven2'", "systemProperty 'robolectric.dependency.dir', '$($LocalJars.Replace('\','/'))'") | Set-Content 'build.gradle'
    }
    Write-Output $out
    & $Gradle --no-daemon --max-workers=3 @flags testDebugUnitTest
    if ($LASTEXITCODE -ne 0) { throw 'Robolectric tests failed' }
} finally { Pop-Location }
