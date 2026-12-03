param(
    [ValidateSet('integrated', 'server', 'dedicated')]
    [string]$Mode = 'integrated',
    [string]$MinecraftRoot = 'D:/MC/经脉/.minecraft',
    [string]$Version = '26.2-Fabric 0.20.1',
    [string]$ServerJar = '',
    [string]$ServerModsDir = '',
    [switch]$MinimalClient,
    [string]$RunName = $Mode
)

$ErrorActionPreference = 'Stop'
if ($RunName -notmatch '^[a-zA-Z0-9_-]+$') { throw 'Use a simple isolated run name.' }
if (!$env:JAVA_HOME) { throw 'Set JAVA_HOME to Java 25 first.' }
$java = Join-Path $env:JAVA_HOME 'bin/java.exe'
$root = Split-Path $PSScriptRoot -Parent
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
        $guideVersion = (Get-Content -LiteralPath (Join-Path $root 'gradle.properties') -Raw | ConvertFrom-StringData).mod_version
        Copy-Item -LiteralPath (Join-Path $root "build/libs/meridian-guide-$guideVersion.jar"),(Join-Path $root "build/libs/meridian-guide-$guideVersion-smoke.jar") -Destination $mods
        Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'fixture/options.txt') -Destination $run
        $libs = ($libraries + @(Join-Path $versionRoot "$Version.jar")) -join ';'
        $quick = @()
        if ($Mode -eq 'dedicated') { $quick = @('--quickPlayMultiplayer', '127.0.0.1:25577') }
        & $java '-Xmx4G' '--sun-misc-unsafe-memory-access=allow' '--enable-native-access=ALL-UNNAMED' '-Dminecraft.launcher.brand=MeridianGuideSmoke' "-Dmeridian.guide.smoke.multiplayer=$($Mode -eq 'dedicated')" '--class-path' $libs $meta.mainClass --username GuideSmoke --version $Version --gameDir $run --assetsDir (Join-Path $MinecraftRoot 'assets') --assetIndex $meta.assetIndex.id --accessToken 0 --versionType release @quick
    }
    if ($LASTEXITCODE -ne 0) { throw "Minecraft exited with $LASTEXITCODE; see $run/logs" }
} finally {
    Pop-Location
}
