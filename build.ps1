param([switch]$GameTests, [switch]$UiSmoke)
$ErrorActionPreference = 'Stop'
$gradle = Join-Path $PSScriptRoot 'gradlew.bat'
if (!(Test-Path $gradle)) { throw 'Gradle Wrapper is missing. Clone the complete repository.' }
$tasks = @('build')
if ($GameTests) { $tasks += 'runGameTestServer' }
if ($UiSmoke) { $tasks += 'runClient' }
& $gradle -p $PSScriptRoot @tasks
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
