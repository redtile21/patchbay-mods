# Offline tests for wavetable-editor's core (no Bitwig, no Patchbay needed):
#   1. compiles src/.../core + test/ with plain javac
#   2. CoreTests: byte-identical round trip of every factory .wt (read in place, never copied), synthetic tables,
#      bad-file rejection, frame ops
#   3. tools/py/crosscheck.py: an independent NumPy reader checks the generated table's signal
$ErrorActionPreference = "Stop"

$ModDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$JdkDir = if ($env:JAVA_HOME) { $env:JAVA_HOME } else {
    $found = Get-ChildItem -Directory (Join-Path $env:USERPROFILE ".jdks") -Filter "jdk-25*" -ErrorAction SilentlyContinue |
        Sort-Object Name -Descending | Select-Object -First 1
    if ($found) { $found.FullName } else { Split-Path -Parent (Split-Path -Parent (Get-Command javac).Source) }
}
$Javac = Join-Path $JdkDir "bin\javac.exe"
$Java  = Join-Path $JdkDir "bin\java.exe"

$TestBuild = Join-Path $ModDir "build\test-classes"
$TestOut   = Join-Path $ModDir "build\test-out"
if (Test-Path $TestBuild) { Remove-Item $TestBuild -Recurse -Force }
New-Item -ItemType Directory -Force -Path $TestBuild, $TestOut | Out-Null

$Sources = @(Get-ChildItem (Join-Path $ModDir "src\dev\redtile21\wavetableeditor\core") -Recurse -Filter "*.java") +
           @(Get-ChildItem (Join-Path $ModDir "test") -Recurse -Filter "*.java") | ForEach-Object { $_.FullName }
& $Javac --release 21 -encoding UTF-8 -d $TestBuild @Sources
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

# Bitwig's own wavetable packages (Windows / macOS locations); read only.
$Roots = @(
    (Join-Path $env:LOCALAPPDATA "Bitwig Studio\installed-packages"),
    (Join-Path $HOME "Library/Application Support/Bitwig/Bitwig Studio/installed-packages")
) | Where-Object { $_ -and (Test-Path $_) }

$JavaArgs = @("-cp", $TestBuild, "dev.redtile21.wavetableeditor.core.CoreTests", $TestOut) + @($Roots)
& $Java $JavaArgs
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

python (Join-Path $ModDir "tools\py\crosscheck.py") $TestOut
exit $LASTEXITCODE
