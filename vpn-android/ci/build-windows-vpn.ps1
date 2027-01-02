# Builds the playback VPN helper and its OpenVPN 3 engine for Windows x64.
# Usage: build-windows-vpn.ps1 -OutputDirectory DIR
# Needs Go, git, CMake and Visual Studio's C++ tools. Same pinned sources as build-desktop-vpn.sh.
param(
    [Parameter(Mandatory = $true)]
    [string]$OutputDirectory
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$sources = Join-Path $root 'build/openvpn-sources'
$work = Join-Path $root 'build/windows/openvpn3'
$out = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($OutputDirectory)
New-Item -ItemType Directory -Path $sources, $work -Force | Out-Null

foreach ($tool in 'go', 'git', 'cmake') {
    if (!(Get-Command $tool -CommandType Application -ErrorAction SilentlyContinue)) { throw "$tool is needed to build the playback VPN." }
}

# Windows PowerShell stops on anything a program writes to its error output, so only the exit code counts.
function Invoke-Tool([string]$Name, [string[]]$Arguments) {
    $ErrorActionPreference = 'Continue'
    & $Name @Arguments 2>&1 | ForEach-Object { "$_" } | Out-Host
    if ($LASTEXITCODE -ne 0) { throw "$Name failed: $($Arguments -join ' ')" }
}

function Get-Source([string]$Name, [string]$Repository, [string]$Revision) {
    $folder = Join-Path $sources "$Name-$Revision"
    if (!(Test-Path -LiteralPath (Join-Path $folder '.git'))) {
        $partial = "$folder.partial"
        if (Test-Path -LiteralPath $partial) { Remove-Item -LiteralPath $partial -Recurse -Force }
        Invoke-Tool git @('init', '-q', $partial)
        # CMake checks that the sources are unchanged, which converted line ends would not be.
        Invoke-Tool git @('-C', $partial, 'config', 'core.autocrlf', 'false')
        Invoke-Tool git @('-C', $partial, 'config', 'core.longpaths', 'true')
        Invoke-Tool git @('-C', $partial, 'fetch', '-q', '--depth', '1', "https://github.com/$Repository.git", $Revision)
        Invoke-Tool git @('-C', $partial, 'checkout', '-q', '--detach', $Revision)
        if ($Name -eq 'mbedtls') {
            Invoke-Tool git @('-C', $partial, '-c', 'core.autocrlf=false', 'submodule', 'update', '-q', '--init', '--depth', '1', '--', 'framework')
        }
        Move-Item -LiteralPath $partial -Destination $folder
    }
}

Get-Source ovpn OpenVPN/openvpn3 4f3bdef73245d4ee9e8216c5d65baccc9568f6ef
Get-Source asio chriskohlhoff/asio 231cb29bab30f82712fcd54faaea42424cc6e710
Get-Source mbedtls Mbed-TLS/mbedtls 068ff080b369adfac81509f9b57b2afabaf82dc5
Get-Source lz4 lz4/lz4 ebb370ca83af193212df4dcbadcc5d87bc0de2f0

# CMake picks the newest Visual Studio it finds, which needs no developer prompt.
$dependencies = $sources.Replace('\', '/')
Invoke-Tool cmake @('-S', (Join-Path $root 'openvpn/windows'), '-B', $work, '-A', 'x64', "-DNUVIO_OPENVPN_DEPS=$dependencies")
Invoke-Tool cmake @('--build', $work, '--config', 'Release', '--target', 'nuvio-openvpn3-win', '--parallel', '3')
$library = Join-Path $work 'Release/nuvio-openvpn3-win.dll'

# The bundle script wants a fresh folder. Gradle owns this one, which only ever holds its output.
if (Test-Path -LiteralPath $out) { Get-ChildItem -LiteralPath $out -Force | Remove-Item -Recurse -Force }
& (Join-Path $root 'native/prepare-windows-wireguard.ps1') -BundleDirectory $out -OpenVpnDll $library `
    -OpenVpnDllSha256 (Get-FileHash -LiteralPath $library -Algorithm SHA256).Hash
