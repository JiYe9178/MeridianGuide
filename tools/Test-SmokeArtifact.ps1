$ErrorActionPreference = 'Stop'
if (!$env:JAVA_HOME) { throw 'Set JAVA_HOME to Java 25 first.' }
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem

$root = Split-Path $PSScriptRoot -Parent
$version = (Get-Content -LiteralPath (Join-Path $root 'gradle.properties') -Raw | ConvertFrom-StringData).mod_version
$runner = Join-Path $PSScriptRoot 'Run-Smoke.ps1'

function Assert-ArtifactRejected($ArtifactVersion, $ExpectedError) {
    $id = [guid]::NewGuid().ToString('N')
    $jar = Join-Path ([IO.Path]::GetTempPath()) "guide-smoke-control-$id.jar"
    try {
        $zip = [IO.Compression.ZipFile]::Open($jar, [IO.Compression.ZipArchiveMode]::Create)
        try {
            $writer = [IO.StreamWriter]::new($zip.CreateEntry('fabric.mod.json').Open())
            try {
                $writer.Write((@{ id = 'meridian_guide'; version = $ArtifactVersion } | ConvertTo-Json -Compress))
            } finally { $writer.Dispose() }
        } finally { $zip.Dispose() }

        $reason = $null
        try {
            # No Minecraft install is needed: artifact rejection must precede any game I/O.
            & $runner -GuideJar $jar -RunName "artifact-$id" -MinecraftRoot (Join-Path $root "do-not-launch-$id")
        } catch { $reason = $_.Exception.Message }
        if ($reason -notlike "*$ExpectedError*") { throw "Expected '$ExpectedError', got '$reason'" }
        if (Test-Path -LiteralPath (Join-Path $root "build/smoke/artifact-$id")) { throw 'Invalid artifact created a smoke instance.' }
    } finally {
        if (Test-Path -LiteralPath $jar -PathType Leaf) { Remove-Item -LiteralPath $jar }
    }
}

Assert-ArtifactRejected '0.1.3' "Expected meridian_guide $version, found 'meridian_guide' '0.1.3'"
Assert-ArtifactRejected $version 'Expected a packaged Rust DLL'
Write-Output 'Smoke artifact checks passed (Java-only version and missing packaged DLL).'
