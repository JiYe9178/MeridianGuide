param(
    [ValidateSet('integrated', 'server', 'dedicated')]
    [string]$Mode = 'integrated',
    [string]$MinecraftRoot = 'D:/MC/经脉/.minecraft',
    [string]$Version = '26.2-Fabric 0.20.1',
    [string]$ServerJar = '',
    [string]$ServerModsDir = '',
    [switch]$MinimalClient,
    [switch]$EnglishClient,
    [ValidateSet('none', 'missing', 'corrupt', 'abi', 'render')]
    [string]$NativeFailure = 'none',
    [string]$FaultDll = '',
    [string]$GuideJar = '',
    [string]$RunName = $Mode
)

$ErrorActionPreference = 'Stop'
if ($RunName -notmatch '^[a-zA-Z0-9_-]+$') { throw 'Use a simple isolated run name.' }
if (!$env:JAVA_HOME) { throw 'Set JAVA_HOME to Java 25 first.' }
$java = Join-Path $env:JAVA_HOME 'bin/java.exe'
if ($NativeFailure -ne 'none' -and $Mode -ne 'integrated') { throw 'Native fault tests run in a local world.' }
if ($NativeFailure -in @('abi', 'render')) { $FaultDll = (Resolve-Path -LiteralPath $FaultDll).Path }
$root = Split-Path $PSScriptRoot -Parent
$nativeName = 'meridian_guide_core.dll'
$nativeEntry = "natives/windows-x86_64/$nativeName"
$nativeTraceName = 'native-libraries.log'

function Get-GuideNativeHash($Jar, $ExpectedVersion) {
    $zip = [IO.Compression.ZipFile]::OpenRead($Jar)
    try {
        $metadata = $zip.GetEntry('fabric.mod.json')
        if (!$metadata) { throw "Guide JAR has no Fabric metadata: $Jar" }
        $reader = [IO.StreamReader]::new($metadata.Open())
        try { $mod = $reader.ReadToEnd() | ConvertFrom-Json } finally { $reader.Dispose() }
        if ($mod.id -cne 'meridian_guide' -or $mod.version -cne $ExpectedVersion) {
            throw "Expected meridian_guide $ExpectedVersion, found '$($mod.id)' '$($mod.version)' in $Jar"
        }
        $dll = $zip.GetEntry($nativeEntry)
        if (!$dll -or $dll.Length -eq 0) { throw "Expected a packaged Rust DLL at $nativeEntry in $Jar" }
        $stream = $dll.Open()
        try { (Get-FileHash -InputStream $stream -Algorithm SHA256).Hash.ToLowerInvariant() }
        finally { $stream.Dispose() }
    } finally { $zip.Dispose() }
}

function Assert-GuideNativeTrace($RunDir, $ExpectedHash, $Fault) {
    $trace = Join-Path $RunDir $nativeTraceName
    if (!(Test-Path -LiteralPath $trace -PathType Leaf)) { throw "Missing JVM native library trace: $trace" }
    $loads = @(Select-String -LiteralPath $trace -Pattern "\] Loaded library (.+[\\/]$([regex]::Escape($nativeName))), handle (0x[0-9A-Fa-f]+)$")
    if ($Fault -in @('missing', 'corrupt')) {
        if ($loads.Count -ne 0) { throw "Unexpected successful Rust DLL load during the $Fault fixture; see $trace" }
        return
    }
    $path = Join-Path $RunDir ".fabric/meridian-guide/$ExpectedHash/$nativeName"
    if (!(Test-Path -LiteralPath $path -PathType Leaf) -or (Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash -ne $ExpectedHash) {
        throw "Extracted Rust DLL does not match the test artifact (SHA-256 $ExpectedHash); see $trace"
    }
    $absolutePath = (Resolve-Path -LiteralPath $path).Path
    $loaded = @($loads | Where-Object { $_.Matches[0].Groups[1].Value -eq $absolutePath })
    if ($loaded.Count -ne 1 -or $loads.Count -ne 1) { throw "JVM did not load exactly the expected Rust DLL ($absolutePath); see $trace" }
    $handle = $loaded[0].Matches[0].Groups[2].Value
    $entryPoints = @('nativeAbiVersion')
    if ($Fault -ne 'abi') { $entryPoints += 'nativeRender' }
    foreach ($entryPoint in $entryPoints) {
        $binding = "Found Java_io_github_jiye9178_meridianguide_NativeGuide_$entryPoint in library with handle $handle"
        if (!(Select-String -LiteralPath $trace -Pattern "\] $([regex]::Escape($binding))$" -Quiet)) {
            throw "JVM did not bind $entryPoint from the expected Rust DLL; see $trace"
        }
    }
    Write-Output "Verified Rust DLL loaded by the test JVM (SHA-256 $ExpectedHash)."
}

if ($Mode -ne 'server') {
    Add-Type -AssemblyName System.IO.Compression
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $guideVersion = (Get-Content -LiteralPath (Join-Path $root 'gradle.properties') -Raw | ConvertFrom-StringData).mod_version
    if (!$GuideJar) { $GuideJar = Join-Path $root "build/libs/meridian-guide-$guideVersion.jar" }
    $GuideJar = (Resolve-Path -LiteralPath $GuideJar).Path
    # Validate the original artifact before copying it, or deliberately patching a fault fixture.
    $nativeHash = Get-GuideNativeHash $GuideJar $guideVersion
    if ($NativeFailure -in @('abi', 'render')) {
        $nativeHash = (Get-FileHash -LiteralPath $FaultDll -Algorithm SHA256).Hash.ToLowerInvariant()
    }
}
$versionRoot = Join-Path $MinecraftRoot "versions/$Version"
$meta = Get-Content -LiteralPath (Join-Path $versionRoot "$Version.json") -Raw | ConvertFrom-Json
$run = Join-Path $root "build/smoke/$RunName"
if (Test-Path -LiteralPath $run) { throw "Use a new RunName; refusing to reuse $run" }
$mods = (New-Item -ItemType Directory -Path (Join-Path $run 'mods') -Force).FullName

$sourceMods = if ($Mode -eq 'server' -and $ServerModsDir) { $ServerModsDir } else { Join-Path $versionRoot 'mods' }
$runtimeMods = Get-ChildItem -LiteralPath $sourceMods -Filter '*.jar' |
    Where-Object Name -Match '^(kizuna|backpack|bs3d|fabric-api|owo)'
if ($Mode -eq 'integrated' -and $MinimalClient) {
    # The current upstream bundle requires Brewing through Human's runtime control provider.
    $runtimeMods = $runtimeMods | Where-Object Name -NotMatch '^kizuna-meridian-story-addon-'
}
foreach ($mod in $runtimeMods) { Copy-Item -LiteralPath $mod.FullName -Destination $mods }
$libraries = foreach ($lib in $meta.libraries) {
    if ($lib.name -match ':(natives-(?!windows$).+|linux.*|osx.*)$|java-objc-bridge') { continue }
    if ($Mode -eq 'server' -and $lib.name -notmatch '^(net.fabricmc|org.ow2.asm):') { continue }
    $relative = $lib.downloads.artifact.path
    if (!$relative) {
        $group, $artifact, $artifactVersion, $classifier = $lib.name.Split(':')
        $base = "$artifact-$artifactVersion"
        if ($classifier) { $base += "-$classifier" }
        $relative = "$($group.Replace('.', '/'))/$artifact/$artifactVersion/$base.jar"
    }
    $libPath = Join-Path $MinecraftRoot "libraries/$relative"
    if (!(Test-Path -LiteralPath $libPath -PathType Leaf)) { throw "Missing library $relative" }
    $libPath
}
Push-Location -LiteralPath $run
try {
    if ($Mode -eq 'server') {
        if (!$ServerJar) { throw 'Pass the full path to the vanilla Minecraft 26.2 server JAR.' }
        $serverJarPath = (Resolve-Path -LiteralPath $ServerJar).Path
        Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'fixture/server.properties'),(Join-Path $PSScriptRoot 'fixture/ops.json') -Destination $run
        # Acceptance of Mojang's EULA is deliberately not automated.
        if ($env:MERIDIAN_GUIDE_EULA_FILE) { Copy-Item -LiteralPath $env:MERIDIAN_GUIDE_EULA_FILE -Destination 'eula.txt' }
        & $java '-Xmx2G' '--enable-native-access=ALL-UNNAMED' "--class-path" ($libraries -join ';') "-Dfabric.gameJarPath=$serverJarPath" net.fabricmc.loader.impl.launch.knot.KnotServer nogui
    } else {
        # No standalone SilkScrollUI: the distributed guide must supply it.
        $testJar = Join-Path $mods "meridian-guide-$guideVersion.jar"
        Copy-Item -LiteralPath $GuideJar -Destination $testJar
        Copy-Item -LiteralPath (Join-Path $root "build/libs/meridian-guide-$guideVersion-smoke.jar") -Destination $mods
        if ($NativeFailure -ne 'none') {
            $zip = [IO.Compression.ZipFile]::Open($testJar, [IO.Compression.ZipArchiveMode]::Update)
            try {
                $entry = $zip.GetEntry($nativeEntry)
                if ($entry) { $entry.Delete() }
                if ($NativeFailure -in @('abi', 'render')) {
                    [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $FaultDll, $nativeEntry) | Out-Null
                } elseif ($NativeFailure -eq 'corrupt') {
                    $content = $zip.CreateEntry($nativeEntry).Open()
                    try { $content.WriteByte(0) } finally { $content.Dispose() }
                }
            } finally { $zip.Dispose() }
        }
        $options = if ($EnglishClient) { 'fixture/options-en.txt' } else { 'fixture/options.txt' }
        Copy-Item -LiteralPath (Join-Path $PSScriptRoot $options) -Destination (Join-Path $run 'options.txt')
        $libs = ($libraries + @(Join-Path $versionRoot "$Version.jar")) -join ';'
        $quick = @()
        if ($Mode -eq 'dedicated') { $quick = @('--quickPlayMultiplayer', '127.0.0.1:25577') }
        & $java '-Xmx4G' "-Xlog:library=info:file=$nativeTraceName" '--sun-misc-unsafe-memory-access=allow' '-Dminecraft.launcher.brand=MeridianGuideSmoke' "-Dmeridian.guide.smoke.multiplayer=$($Mode -eq 'dedicated')" "-Dmeridian.guide.smoke.nativeFailure=$NativeFailure" "-Dmeridian.guide.smoke.english=$([bool]$EnglishClient)" '--class-path' $libs $meta.mainClass --username GuideSmoke --version $Version --gameDir $run --assetsDir (Join-Path $MinecraftRoot 'assets') --assetIndex $meta.assetIndex.id --accessToken 0 --versionType release @quick
    }
    if ($LASTEXITCODE -ne 0) { throw "Minecraft exited with $LASTEXITCODE; see $run/logs" }
    if ($Mode -ne 'server') {
        $marker = if ($NativeFailure -eq 'none') { 'MERIDIAN GUIDE SMOKE PASSED:' }
            else { "MERIDIAN GUIDE NATIVE FAILURE SMOKE PASSED: $NativeFailure" }
        $log = Join-Path $run 'logs/latest.log'
        if (!(Test-Path -LiteralPath $log) -or !(Select-String -LiteralPath $log -SimpleMatch $marker -Quiet)) {
            throw "Minecraft closed before the acceptance checks completed; see $run/logs"
        }
        if (!(Select-String -LiteralPath $log -Pattern "^\s*- meridian_guide $([regex]::Escape($guideVersion))\s*$" -Quiet)) {
            throw "Fabric did not report loading meridian_guide $guideVersion; see $log"
        }
        Assert-GuideNativeTrace $run $nativeHash $NativeFailure
    }
} finally {
    Pop-Location
}
