param([string]$Jdk = $env:JAVA_HOME)
$ErrorActionPreference = 'Stop'
Push-Location (Split-Path -Parent $PSScriptRoot)
try {
    $classes = (New-Item -ItemType Directory -Path 'build\tests' -Force).FullName
    $source = 'app\src\main\java\io\github\heguanhao\hlocation\MockSession.java'
    & "$Jdk\bin\javac.exe" --release 8 -encoding UTF-8 -d $classes $source tests\MockSessionTest.java
    if ($LASTEXITCODE) { throw 'Core test compilation failed' }
    & "$Jdk\bin\java.exe" -cp $classes io.github.heguanhao.hlocation.MockSessionTest
    if ($LASTEXITCODE) { throw 'Location tests failed' }
    node --test tests\coordinates.test.js
    if ($LASTEXITCODE) { throw 'Coordinate tests failed' }
} finally { Pop-Location }
