param(
    [switch]$SkipPrepare,
    [switch]$Install
)

$ErrorActionPreference = "Stop"

$ModDir     = Split-Path -Parent $MyInvocation.MyCommand.Path
$RepoRoot   = Split-Path -Parent $ModDir
$ModId      = "wigtable"

# JDK 25: JAVA_HOME, else the newest JDK 25 under ~/.jdks (where IntelliJ and VS Code install them).
$JdkDir     = if ($env:JAVA_HOME) { $env:JAVA_HOME } else {
    $found = Get-ChildItem -Directory (Join-Path $env:USERPROFILE ".jdks") -Filter "jdk-25*" -ErrorAction SilentlyContinue |
        Sort-Object Name -Descending | Select-Object -First 1
    if (-not $found) { throw "No JDK 25 found: set JAVA_HOME to a JDK 25." }
    $found.FullName
}
$Javac      = Join-Path $JdkDir "bin\javac.exe"
$JarTool    = Join-Path $JdkDir "bin\jar.exe"
$Java       = Join-Path $JdkDir "bin\java.exe"

$BmlDir     = if ($env:PATCHBAY) { $env:PATCHBAY } else { "$env:LOCALAPPDATA\PatchbayLauncher\installs\BML-0.36.0-dev.17-windows" }
$BitwigBin  = if ($env:BITWIG_BIN) { $env:BITWIG_BIN } else { "C:\Program Files\Bitwig Studio\bin" }
$CompileJar = Join-Path $RepoRoot "build-cache\bitwig-compile.jar"
$ModkitJar  = Join-Path $BmlDir "modkit\bml-modkit.jar"
$ApiJar     = Join-Path $BmlDir "modkit\bml-api.jar"
$LibsJar    = Join-Path $BitwigBin "libs.jar"

$BuildDir   = Join-Path $ModDir "build"
$ClassesDir = Join-Path $BuildDir "classes"
$OutModDir  = Join-Path $ModDir "out\$ModId"

if (-not (Test-Path $CompileJar)) {
    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $CompileJar) | Out-Null
    Write-Host "==> Generating bitwig-compile.jar..."
    & $Java -jar $ModkitJar compile-jar (Join-Path $BitwigBin "bitwig.jar") $CompileJar
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
}

if (Test-Path $BuildDir) { Remove-Item $BuildDir -Recurse -Force }
if (Test-Path $OutModDir) { Remove-Item $OutModDir -Recurse -Force }
New-Item -ItemType Directory -Force -Path $ClassesDir | Out-Null
New-Item -ItemType Directory -Force -Path $OutModDir | Out-Null

$SrcFiles = Get-ChildItem (Join-Path $ModDir "src") -Recurse -Filter "*.java" | Select-Object -ExpandProperty FullName
$HooksJson = Join-Path $BuildDir "hooks.json"

Write-Host "==> Compiling $($SrcFiles.Count) Java sources (--release 21)..."
# Frameworks this mod compiles against (their helper jars; BML provides them at runtime, never shipped).
$FrameworkJars = @("action-menu-composition-framework", "notifications-framework", "panel-management-framework",
    "preferences-composition-framework") |
    ForEach-Object { Join-Path $BmlDir "mods\$_\helper.jar" }
$cp = (@($CompileJar, $ApiJar, $LibsJar) + $FrameworkJars) -join ";"
& $Javac --release 21 -proc:none -encoding UTF-8 -implicit:none `
    -cp $cp `
    -d $ClassesDir `
    @SrcFiles
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

Write-Host "==> Running bml-modkit finish..."
& $Java -jar $ModkitJar finish $ClassesDir $HooksJson (Join-Path $BitwigBin "bitwig.jar") $LibsJar
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

Write-Host "==> Packaging helper.jar..."
$HelperJar = Join-Path $OutModDir "helper.jar"
& $JarTool cf $HelperJar -C $ClassesDir .
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

Write-Host "==> Copying README, MANUAL and package files..."
Copy-Item (Join-Path $ModDir "README.md") (Join-Path $OutModDir "README.md") -Force
Copy-Item (Join-Path $ModDir "MANUAL.md") (Join-Path $OutModDir "MANUAL.md") -Force
Copy-Item (Join-Path $ModDir "build.json") (Join-Path $OutModDir "build.json") -Force
$PkgDir = Join-Path $ModDir "package"
if (Test-Path $PkgDir) {
    Copy-Item "$PkgDir\*" $OutModDir -Recurse -Force
}

Write-Host "==> Merging hooks.json into out/$ModId/mod.json..."
python (Join-Path $ModDir "finish_manifest.py") `
    (Join-Path $ModDir "mod.json") `
    $HooksJson `
    (Join-Path $OutModDir "mod.json")
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

# Every descriptor shipped in package/ must be registered, and every file resource must exist: a missing
# registration still prepares cleanly, and the framework then silently skips the mod (seen: "views: 0").
Write-Host "==> Checking registrations and resources..."
$Manifest = Get-Content (Join-Path $OutModDir "mod.json") -Raw | ConvertFrom-Json
$Registered = @($Manifest.registrations | ForEach-Object { $_.descriptor })
foreach ($d in (Get-ChildItem $OutModDir -Filter *.properties | ForEach-Object Name)) {
    if ($Registered -notcontains $d) { Write-Host "  $d has no registration in mod.json" -ForegroundColor Red; exit 1 }
    Write-Host "  registered: $d"
}
foreach ($r in $Manifest.resources.PSObject.Properties) {
    if ($r.Value.kind -eq "file" -and -not (Test-Path (Join-Path $OutModDir $r.Value.path))) {
        Write-Host "  resource $($r.Name): $($r.Value.path) is missing" -ForegroundColor Red; exit 1
    }
}

Write-Host "==> Retargeting windows-6.1.7 -> windows-6.1.4..."
$env:JAVA_HOME = $JdkDir
$env:PATCHBAY = $BmlDir
$env:BITWIG_BIN = $BitwigBin
python (Join-Path $ModDir "retarget.py") $OutModDir
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

if (-not $SkipPrepare) {
    Write-Host "==> Running offline Patchbay prepare-mod.cmd in temp copy..."
    $TempBml = Join-Path $env:TEMP ("bml-preflight-" + [Guid]::NewGuid().ToString("N").Substring(0, 8))
    try {
        New-Item -ItemType Directory -Force -Path $TempBml | Out-Null
        # Copy only what prepare-mod.cmd needs (loader, maps, state, mods)
        foreach ($sub in @("loader", "maps", "state", "mods")) {
            $srcSub = Join-Path $BmlDir $sub
            if (Test-Path $srcSub) {
                Copy-Item $srcSub (Join-Path $TempBml $sub) -Recurse -Force
            }
        }
        # Install our built mod into TempBml\mods\wigtable
        $TempMod = Join-Path $TempBml "mods\$ModId"
        if (Test-Path $TempMod) { Remove-Item $TempMod -Recurse -Force }
        Copy-Item $OutModDir $TempMod -Recurse -Force

        # Ensure wigtable is in launch-enabled-mods.txt if selection is active
        $EnabledFile = Join-Path $TempBml "state\launch-enabled-mods.txt"
        if (Test-Path $EnabledFile) {
            $lines = Get-Content $EnabledFile
            if ($lines -notcontains $ModId) {
                Add-Content -Path $EnabledFile -Value $ModId -Encoding UTF8
            }
            $env:BML_MOD_SELECTION_ACTIVE = "1"
            $env:BML_ENABLED_MODS_FILE = $EnabledFile
        }

        Push-Location $TempBml
        try {
            & (Join-Path $TempBml "loader\prepare-mod.cmd") $BitwigBin (Join-Path $TempBml "mods")
            $prepExit = $LASTEXITCODE
        } finally {
            Pop-Location
        }
        if ($prepExit -ne 0) {
            Write-Error "prepare-mod.cmd failed with exit code $prepExit"
            exit $prepExit
        }

        Write-Host "==> Checking target-resolution.tsv and helper-remap-$ModId.txt..."
        $RuntimeDir = Join-Path $TempBml "loader\mod-runtime"
        $TargetTsv = Join-Path $RuntimeDir "target-resolution.tsv"
        if (Test-Path $TargetTsv) {
            $ours = Select-String -Path $TargetTsv -Pattern "^$ModId`t"
            $ours | ForEach-Object { Write-Host "  $($_.Line)" }
            $unmapped = $ours | Where-Object { $_.Line -match "`tUNMAPPED" }
            if ($unmapped) {
                Write-Error "Found UNMAPPED targets!"
                exit 1
            }
        }
        $RemapReport = Join-Path $RuntimeDir "helper-remap-$ModId.txt"
        if (Test-Path $RemapReport) {
            $warns = Select-String -Path $RemapReport -CaseSensitive -Pattern "^WARNING|^REFLECTION_GAP"
            if ($warns) {
                $warns | ForEach-Object { Write-Host "  $($_.Line)" }
                Write-Error "Found warnings in helper-remap report!"
                exit 1
            }
            Write-Host "  helper-remap-$ModId.txt: 0 warnings"
        }
    } finally {
        Remove-Item $TempBml -Recurse -Force -ErrorAction SilentlyContinue
    }
}

if ($Install) {
    $DestMod = Join-Path $BmlDir "mods\$ModId"
    if (Test-Path $DestMod) { Remove-Item $DestMod -Recurse -Force }
    Copy-Item $OutModDir $DestMod -Recurse -Force
    Write-Host "==> Installed to $DestMod"
}

Write-Host "==> BUILD & PREFLIGHT COMPLETE!"
