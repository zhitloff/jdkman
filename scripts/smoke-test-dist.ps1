#Requires -Version 5.1
<#
.SYNOPSIS
    Run the Windows bundled-runtime distribution without an external java.
#>
param(
    [Parameter(Mandatory = $true)]
    [string]$Archive
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'

if (-not (Test-Path -LiteralPath $Archive)) {
    throw "jdkman: archive not found: $Archive"
}

$tmp = Join-Path ([System.IO.Path]::GetTempPath()) ('jdkman-smoke-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $tmp | Out-Null

try {
    Expand-Archive -LiteralPath $Archive -DestinationPath $tmp -Force
    $dist = Get-ChildItem -LiteralPath $tmp -Directory | Select-Object -First 1
    if (-not $dist -or -not (Test-Path (Join-Path $dist.FullName 'bin\jdkman.bat'))) {
        throw 'jdkman: unexpected archive layout'
    }

    $launcher = Join-Path $dist.FullName 'bin\jdkman.bat'
    $homeDir = Join-Path $tmp 'home'
    New-Item -ItemType Directory -Path $homeDir | Out-Null

    # Empty environment: no JAVA_HOME, no java on PATH.
    $env:JAVA_HOME = ''
    $env:JDKMAN_HOME = Join-Path $homeDir '.jdkman'
    $env:PATH = "$env:SystemRoot\System32;$env:SystemRoot"

    & $launcher --version
    if ($LASTEXITCODE -ne 0) {
        throw 'jdkman: --version failed'
    }

    & $launcher "--jdkman.home=$homeDir\.jdkman" jdk list
    if ($LASTEXITCODE -ne 0) {
        throw 'jdkman: jdk list failed'
    }

    & $launcher "--jdkman.home=$homeDir\.jdkman" doctor | Out-Null
    if ($LASTEXITCODE -ne 0) {
        throw 'jdkman: doctor failed'
    }

    Write-Host 'Smoke test passed: bundled runtime works without external java.'
} finally {
    Remove-Item -LiteralPath $tmp -Recurse -Force -ErrorAction SilentlyContinue
}
