#Requires -Version 5.1
<#
.SYNOPSIS
    Install jdkman with its bundled Java runtime on Windows.

.DESCRIPTION
    Downloads the release archive for this machine (windows-x64 or
    windows-arm64), verifies its SHA-256 checksum and installs jdkman under
    %LOCALAPPDATA%\jdkman, adding its bin directory to the user PATH.
    The distribution carries its own runtime, so no JDK is required.

.PARAMETER Archive
    Install an already built jdkman-<version>-dist.zip or
    jdkman-<version>-<platform>-dist.zip.

.PARAMETER Release
    Download a published release: a tag such as v0.6.0, or "latest".

.PARAMETER Build
    Build the distribution from a jdkman checkout (needs JDK 27).

.PARAMETER InstallDir
    Install location. Defaults to $env:JDKMAN_INSTALL_DIR or
    %LOCALAPPDATA%\jdkman.

.PARAMETER Repo
    GitHub repository. Defaults to $env:JDKMAN_REPO or zhitloff/jdkman.

.EXAMPLE
    .\install.ps1

.EXAMPLE
    .\install.ps1 -Release v0.6.0

.EXAMPLE
    .\install.ps1 -Archive .\target\jdkman-0.6.0-dist.zip
#>
[CmdletBinding()]
param(
    [string]$Archive,
    [string]$Release,
    [switch]$Build,
    [string]$InstallDir = $env:JDKMAN_INSTALL_DIR,
    [string]$Repo = $env:JDKMAN_REPO
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'

# Windows PowerShell 5.1 may still default to TLS 1.0.
[Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12

if (-not $Repo) {
    $Repo = 'zhitloff/jdkman'
}
if (-not $InstallDir) {
    if ($env:LOCALAPPDATA) {
        $InstallDir = Join-Path $env:LOCALAPPDATA 'jdkman'
    } else {
        $InstallDir = Join-Path $HOME 'jdkman'
    }
}

function Get-JdkmanPlatform {
    $architecture = [System.Runtime.InteropServices.RuntimeInformation]::OSArchitecture
    switch ($architecture) {
        'X64' { return 'windows-x64' }
        'Arm64' { return 'windows-arm64' }
        default { throw "jdkman: unsupported Windows architecture: $architecture" }
    }
}

function Get-LatestTag {
    $headers = @{
        'User-Agent' = 'jdkman-install'
        'Accept'     = 'application/vnd.github+json'
    }
    try {
        $latest = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/releases/latest" -Headers $headers
    } catch {
        throw "jdkman: cannot find the latest release of ${Repo}: $($_.Exception.Message)"
    }
    if (-not $latest.tag_name) {
        throw "jdkman: cannot find the latest release of $Repo"
    }
    return $latest.tag_name
}

if ($Build -and ($Archive -or $Release)) {
    throw 'jdkman: -Build cannot be combined with -Archive or -Release'
}

$platform = Get-JdkmanPlatform
$tmp = Join-Path ([System.IO.Path]::GetTempPath()) ('jdkman-install-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $tmp | Out-Null

try {
    if ($Build) {
        $appRoot = Split-Path -Parent $PSScriptRoot
        if (-not (Test-Path (Join-Path $appRoot 'mvnw.cmd'))) {
            throw 'jdkman: -Build needs a jdkman checkout'
        }
        Write-Host 'Building jdkman distribution...'
        Push-Location $appRoot
        try {
            & .\mvnw.cmd -q -Pdist -DskipTests verify
            if ($LASTEXITCODE -ne 0) {
                throw 'jdkman: building the distribution failed'
            }
        } finally {
            Pop-Location
        }
        $built = Get-ChildItem -Path (Join-Path $appRoot 'target') -Filter 'jdkman-*-dist.zip' |
            Sort-Object LastWriteTime -Descending |
            Select-Object -First 1
        if (-not $built) {
            throw 'jdkman: distribution archive not found after the build'
        }
        $Archive = $built.FullName
    }

    if ($Archive) {
        if (-not (Test-Path -LiteralPath $Archive)) {
            throw "jdkman: archive not found: $Archive"
        }
        $Archive = (Resolve-Path -LiteralPath $Archive).Path
    } else {
        if (-not $Release -or $Release -eq 'latest') {
            $Release = Get-LatestTag
        }
        $version = $Release -replace '^v', ''
        $asset = "jdkman-$version-$platform-dist.zip"
        $url = "https://github.com/$Repo/releases/download/$Release/$asset"
        $Archive = Join-Path $tmp $asset
        Write-Host "Downloading jdkman $version for $platform from $Repo..."
        try {
            Invoke-WebRequest -Uri $url -OutFile $Archive -UseBasicParsing
        } catch {
            throw "jdkman: cannot download ${url}: $($_.Exception.Message)"
        }

        $checksumUrl = "$url.sha256"
        $checksumFile = "$Archive.sha256"
        $expected = $null
        try {
            Invoke-WebRequest -Uri $checksumUrl -OutFile $checksumFile -UseBasicParsing
            $expected = ((Get-Content -LiteralPath $checksumFile -Raw) -split '\s+')[0]
        } catch {
            Write-Warning "no checksum published for $Release"
        }
        if ($expected) {
            if ($expected -notmatch '^[0-9a-fA-F]{64}$') {
                throw "jdkman: malformed checksum file: $checksumFile"
            }
            $actual = (Get-FileHash -LiteralPath $Archive -Algorithm SHA256).Hash
            if ($actual -ne $expected.ToUpperInvariant()) {
                throw "jdkman: checksum mismatch for $Archive"
            }
            Write-Host 'Checksum verified.'
        }
    }

    $archiveName = Split-Path -Leaf $Archive
    if ($archiveName -match '^jdkman-(\d+\.\d+\.\d+)') {
        $version = $Matches[1]
    } else {
        throw "jdkman: cannot read the version from $archiveName"
    }

    $extractDir = Join-Path $tmp 'extract'
    New-Item -ItemType Directory -Path $extractDir | Out-Null
    Expand-Archive -LiteralPath $Archive -DestinationPath $extractDir -Force
    $src = Get-ChildItem -LiteralPath $extractDir -Directory | Select-Object -First 1
    if (-not $src -or -not (Test-Path (Join-Path $src.FullName 'bin\jdkman.bat'))) {
        throw 'jdkman: unexpected archive layout'
    }

    # Check the archive before replacing a working installation.
    $env:JDKMAN_HOME = Join-Path $tmp 'home\.jdkman'
    $stagedLauncher = Join-Path $src.FullName 'bin\jdkman.bat'
    $reported = (& $stagedLauncher --version 2>&1 | Out-String).Trim()
    if ($LASTEXITCODE -ne 0 -or $reported -notlike "*$version*") {
        throw "jdkman: $archiveName cannot run on this machine ($platform). The archive bundles a Java runtime for another platform. Install the release for this platform, or build locally with JDK 27."
    }

    $fullInstall = [System.IO.Path]::GetFullPath($InstallDir).TrimEnd('\')
    $rootPath = [System.IO.Path]::GetPathRoot($fullInstall).TrimEnd('\')
    $homePath = [System.IO.Path]::GetFullPath($HOME).TrimEnd('\')
    if ($fullInstall -eq $rootPath -or $fullInstall -eq $homePath) {
        throw "jdkman: refusing to install into $InstallDir"
    }
    $parent = Split-Path -Parent $fullInstall
    if (-not (Test-Path -LiteralPath $parent)) {
        New-Item -ItemType Directory -Path $parent -Force | Out-Null
    }

    $stage = "$fullInstall.stage.$PID"
    if (Test-Path -LiteralPath $stage) {
        Remove-Item -LiteralPath $stage -Recurse -Force
    }
    New-Item -ItemType Directory -Path $stage -Force | Out-Null
    Copy-Item -Path (Join-Path $src.FullName '*') -Destination $stage -Recurse -Force

    # Swap the new tree in, keeping the previous one until the move succeeds.
    $backup = "$fullInstall.old.$PID"
    if (Test-Path -LiteralPath $backup) {
        Remove-Item -LiteralPath $backup -Recurse -Force
    }
    if (Test-Path -LiteralPath $fullInstall) {
        Move-Item -LiteralPath $fullInstall -Destination $backup
    }
    try {
        Move-Item -LiteralPath $stage -Destination $fullInstall
    } catch {
        if (Test-Path -LiteralPath $backup) {
            Move-Item -LiteralPath $backup -Destination $fullInstall
        }
        throw
    }
    if (Test-Path -LiteralPath $backup) {
        Remove-Item -LiteralPath $backup -Recurse -Force
    }

    $binDir = Join-Path $fullInstall 'bin'
    $userPath = [Environment]::GetEnvironmentVariable('Path', 'User')
    if (-not $userPath) {
        $userPath = ''
    }
    $entries = @($userPath -split ';' | Where-Object { $_ })
    if (-not ($entries | Where-Object { $_ -ieq $binDir })) {
        if ($userPath) {
            $newPath = "$binDir;$userPath"
        } else {
            $newPath = $binDir
        }
        [Environment]::SetEnvironmentVariable('Path', $newPath, 'User')
        Write-Host "Added $binDir to the user PATH."
    }
    $env:Path = "$binDir;$env:Path"

    $installed = Join-Path $binDir 'jdkman.bat'
    $reported = (& $installed --version 2>&1 | Out-String).Trim()
    if ($LASTEXITCODE -ne 0 -or $reported -notlike "*$version*") {
        throw "jdkman: installed launcher reports '$reported', expected $version from $archiveName"
    }

    Write-Host "Installed jdkman $version to $fullInstall"
    Write-Host "Launcher: $installed"
    Write-Host $reported
    Write-Host ''
    Write-Host 'Open a new terminal so the updated PATH takes effect.'
} finally {
    Remove-Item -LiteralPath $tmp -Recurse -Force -ErrorAction SilentlyContinue
}
