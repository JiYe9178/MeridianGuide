param(
    [Parameter(Mandatory)] [string]$Jar,
    [ValidateSet('x86_64-pc-windows-msvc', 'x86_64-pc-windows-gnu')]
    [string]$Target = 'x86_64-pc-windows-msvc',
    [string]$Java = 'java'
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$archive = [IO.Compression.ZipFile]::OpenRead((Resolve-Path -LiteralPath $Jar).Path)
$copy = [IO.Path]::GetTempFileName()
try {
    $base = 'META-INF/licenses/meridian-guide-rust/'
    $targetCrate = if ($Target.EndsWith('-msvc')) { 'windows_x86_64_msvc' } else { 'windows_x86_64_gnu' }
    # Fixed expectations for the known dependency lock; start with JNI, serde, Unicode and
    # notices not actually included in their original crates, then the platform import crate.
    $expected = @(
        'NOTICE.txt', 'jni-0.21.1/LICENSE-MIT', 'jni-0.21.1/LICENSE-APACHE',
        'jni-sys-macros-0.4.1/LICENSE-MIT', 'cesu8-1.1.0/COPYRIGHT-RUST.txt',
        'cesu8-1.1.0/LICENSE-APACHE', 'serde_json-1.0.154/LICENSE-MIT',
        'unicode-ident-1.0.27/LICENSE-UNICODE', "$targetCrate-0.42.2/license-mit"
    )
    $missing = foreach ($notice in $expected) {
        $entry = $archive.GetEntry($base + $notice)
        if ($null -eq $entry -or $entry.Length -eq 0) { $notice }
    }
    if ($missing) { throw ('Native JAR is missing notices: ' + ($missing -join ', ')) }

    $index = $archive.GetEntry($base + 'CRATES.txt')
    if (!$index) { throw 'Native JAR is missing CRATES.txt' }
    $reader = [IO.StreamReader]::new($index.Open())
    try {
        if ($reader.ReadLine() -cne "Locked Cargo dependency notices for $Target") {
            throw "Native JAR notice index has the wrong target: expected $Target"
        }
        $listed = @{}
        while (($line = $reader.ReadLine()) -ne $null) {
            if (!$line) { continue }
            if ($line -cnotmatch '^([a-zA-Z0-9_.+-]+): .+$' -or $listed.ContainsKey($Matches[1])) {
                throw "Invalid native JAR notice index line: $line"
            }
            $listed[$Matches[1]] = $true
        }
    } finally { $reader.Dispose() }
    if ($listed.Count -eq 0) { throw 'Native JAR notice index is empty' }
    $licenseDirs = @{}
    $licensePath = '^' + [regex]::Escape($base) + '([^/]+)/(LICENSE|UNLICENSE|COPYING)([-._].*)?$'
    foreach ($entry in $archive.Entries) {
        if ($entry.Length -gt 0 -and $entry.FullName -match $licensePath) { $licenseDirs[$Matches[1]] = $true }
    }
    $missing = @($listed.Keys | Where-Object { !$licenseDirs.ContainsKey($_) } | Sort-Object)
    if ($missing) { throw ('Native JAR is missing indexed crate licenses: ' + ($missing -join ', ')) }

    $dll = $archive.GetEntry('natives/windows-x86_64/meridian_guide_core.dll')
    if ($null -eq $dll) { throw 'Native JAR is missing the DLL' }
    [IO.Compression.ZipFileExtensions]::ExtractToFile($dll, $copy, $true)
    & $Java (Join-Path $PSScriptRoot 'VerifyNativeDll.java') $copy $Target
    if ($LASTEXITCODE -ne 0) { throw 'Packaged native DLL did not pass PE validation' }
    if ($Target.EndsWith('-gnu')) {
        # This fixture genuinely imports the inbox msvcrt.dll. It is allowed in the GNU
        # preview but must not be accepted as a static-CRT MSVC release.
        # Windows PowerShell 5.1 wraps redirected native stderr as error records.
        $savedErrorPreference = $ErrorActionPreference
        try {
            $ErrorActionPreference = 'Continue'
            $wrongPolicy = & $Java (Join-Path $PSScriptRoot 'VerifyNativeDll.java') $copy 'x86_64-pc-windows-msvc' 2>&1
            $wrongPolicyExit = $LASTEXITCODE
        } finally { $ErrorActionPreference = $savedErrorPreference }
        if ($wrongPolicyExit -eq 0 -or "$wrongPolicy" -notmatch 'unexpected dependency: msvcrt\.dll') {
            throw "The GNU DLL should be rejected under MSVC policy for msvcrt.dll: $wrongPolicy"
        }
    }
    Write-Output "Native JAR notice and PE checks passed ($Target)"
} finally {
    $archive.Dispose()
    Remove-Item -LiteralPath $copy
}
