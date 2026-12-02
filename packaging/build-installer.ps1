<#
.SYNOPSIS
    Genera el instalador por usuario de Hydra (jlink + jpackage).

.DESCRIPTION
    Compila el proyecto con javafx:jlink y empaqueta el resultado en un
    instalador .exe que se instala en el perfil del usuario, sin UAC.

    Requiere WiX Toolset 3.x (candle.exe y light.exe) o WiX 4/5 (wix.exe).
    WiX solo se usa para fabricar el instalador; quien lo ejecuta no lo necesita.

.PARAMETER Version
    Version del instalador. Debe ser numerica (major.minor[.build]).

.PARAMETER JavaHome
    JDK con jlink y jpackage. Por defecto usa $env:JAVA_HOME.

.PARAMETER WixPath
    Carpeta que contiene candle.exe/light.exe (WiX 3) o wix.exe (WiX 4/5).

.PARAMETER Offline
    Ejecuta Maven en modo offline (-o).

.PARAMETER SkipJlink
    Reutiliza el runtime de target/app sin volver a generarlo.

.EXAMPLE
    .\packaging\build-installer.ps1 -Version 1.0.0 -WixPath C:\tools\wix314 -Offline
#>
[CmdletBinding()]
param(
    [string]$Version = "1.0.0",
    [string]$ProductName = "Hydra",
    [string]$Vendor = "Carlos Poveda",
    [string]$Description = "Hydra DAW",
    [string]$JavaHome = $env:JAVA_HOME,
    [string]$WixPath,
    [switch]$Offline,
    [switch]$SkipJlink
)

$ErrorActionPreference = "Stop"

$repoRoot = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
Set-Location $repoRoot

if (-not $JavaHome) {
    throw "Define JAVA_HOME o pasa -JavaHome con la ruta del JDK 25."
}

$jpackage = Join-Path $JavaHome "bin\jpackage.exe"
if (-not (Test-Path $jpackage)) {
    throw "No se encontro jpackage en '$jpackage'."
}

# --- WiX -------------------------------------------------------------------
if ($WixPath) {
    if (-not (Test-Path $WixPath)) {
        throw "La carpeta -WixPath no existe: $WixPath"
    }
    $WixPath = (Resolve-Path $WixPath).Path
    $env:PATH = "$WixPath;$env:PATH"
}

$wix3 = Get-Command candle.exe -ErrorAction SilentlyContinue
$wix4 = Get-Command wix.exe -ErrorAction SilentlyContinue
if (-not $wix3 -and -not $wix4) {
    throw @"
WiX no encontrado. jpackage lo necesita para crear el .exe.

  WiX 3.14 (recomendado, no necesita instalador):
    https://github.com/wixtoolset/wix3/releases/download/wix3141rtm/wix314-binaries.zip
    Descomprime el zip y pasa su carpeta con -WixPath.

  WiX 4/5 tambien vale con JDK 24 o superior (minimo 4.0.4).
"@
}

$wixInfo = if ($wix3) { "WiX 3 ($($wix3.Source))" } else { "WiX 4/5 ($($wix4.Source))" }
Write-Host "WiX: $wixInfo"

# --- Runtime (jlink) -------------------------------------------------------
$runtimeImage = Join-Path $repoRoot "target\app"
if (-not $SkipJlink) {
    $mavenArgs = @("clean", "javafx:jlink")
    if ($Offline) {
        $mavenArgs = @("-o") + $mavenArgs
    }

    Write-Host "Generando runtime con javafx:jlink..."
    & (Join-Path $repoRoot "mvnw.cmd") @mavenArgs
    # El wrapper de Maven puede devolver un codigo distinto de 0 aunque el build
    # termine bien, asi que se comprueba el resultado real.
    if (-not (Test-Path (Join-Path $runtimeImage "release"))) {
        throw "javafx:jlink no genero '$runtimeImage'."
    }
} elseif (-not (Test-Path (Join-Path $runtimeImage "release"))) {
    throw "No existe '$runtimeImage'. Ejecuta sin -SkipJlink al menos una vez."
}

# --- Natives de LWJGL ------------------------------------------------------
$pom = Get-Content (Join-Path $repoRoot "pom.xml") -Raw
$versionMatch = [regex]::Match($pom, "<lwjgl\.version>([^<]+)</lwjgl\.version>")
if (-not $versionMatch.Success) {
    throw "No se pudo leer <lwjgl.version> de pom.xml."
}
$lwjglVersion = $versionMatch.Groups[1].Value.Trim()
$m2Repo = Join-Path $env:USERPROFILE ".m2\repository"

$nativeJars = [ordered]@{
    "lwjgl-natives-windows.jar" = @(
        (Join-Path $repoRoot "libs\lwjgl-natives-windows.jar"),
        (Join-Path $m2Repo "org\lwjgl\lwjgl\$lwjglVersion\lwjgl-$lwjglVersion-natives-windows.jar")
    )
    "lwjgl-openal-natives-windows.jar" = @(
        (Join-Path $repoRoot "libs\lwjgl-openal-natives-windows.jar"),
        (Join-Path $m2Repo "org\lwjgl\lwjgl-openal\$lwjglVersion\lwjgl-openal-$lwjglVersion-natives-windows.jar")
    )
}

$stage = Join-Path $repoRoot "target\packaging\natives"
if (Test-Path $stage) {
    Remove-Item -Recurse -Force $stage
}
New-Item -ItemType Directory -Force -Path $stage | Out-Null

foreach ($name in $nativeJars.Keys) {
    $source = $nativeJars[$name] | Where-Object { Test-Path $_ } | Select-Object -First 1
    if (-not $source) {
        throw "No se encontro '$name'. Ejecuta 'mvnw dependency:go-offline' o copialo en libs\."
    }
    Copy-Item $source (Join-Path $stage $name)
    Write-Host "Natives: $source"
}

$nativePaths = @($nativeJars.Keys | ForEach-Object { Join-Path $stage $_ })
$appContent = $nativePaths -join ","
$classPath = ($nativeJars.Keys | ForEach-Object { '$ROOTDIR/' + $_ }) -join ";"

# --- Icono -----------------------------------------------------------------
$icon = Join-Path $repoRoot "src\main\resources\images\icon.ico"
if (-not (Test-Path $icon)) {
    Write-Host "Generando icon.ico..."
    & (Join-Path $repoRoot "packaging\make-icon.ps1")
}

# --- Instalador (jpackage) -------------------------------------------------
$dest = Join-Path $repoRoot "target\installer"
if (Test-Path $dest) {
    Remove-Item -Recurse -Force $dest
}

$jpackageArgs = @(
    "--type", "exe",
    "--name", $ProductName,
    "--app-version", $Version,
    "--vendor", $Vendor,
    "--description", $Description,
    "--runtime-image", $runtimeImage,
    "--module", "org.example.tunesfx/org.example.tunesfx.Principal",
    "--dest", $dest,
    "--app-content", $appContent,
    "--java-options", "-cp",
    "--java-options", $classPath,
    "--win-per-user-install",
    "--win-menu",
    "--win-menu-group", $ProductName,
    "--win-shortcut",
    "--temp", (Join-Path ([System.IO.Path]::GetTempPath()) ("hydra-jpackage-" + [Guid]::NewGuid().ToString("N")))
)

if (Test-Path $icon) {
    $jpackageArgs += @("--icon", $icon)
}

Write-Host "Creando instalador con jpackage..."
& $jpackage @jpackageArgs

$installer = Join-Path $dest "$ProductName-$Version.exe"
if (-not (Test-Path $installer)) {
    throw "jpackage termino sin generar '$installer'."
}

$size = (Get-Item $installer).Length / 1MB
Write-Host ""
Write-Host ("Instalador listo: {0} ({1:N1} MB)" -f $installer, $size)
