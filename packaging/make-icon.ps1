# Genera src/main/resources/images/icon.ico a partir del logo de la app.
# El logo original es un glifo negro sobre fondo transparente, así que se
# recolorea a blanco y se centra sobre una baldosa redondeada oscura.
Add-Type -AssemblyName System.Drawing

$root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$sourcePath = Join-Path $root "src\main\resources\images\logo.png"
$outputPath = Join-Path $root "src\main\resources\images\icon.ico"

$sizes = @(16, 24, 32, 48, 64, 128, 256)
$source = [System.Drawing.Bitmap]::FromFile($sourcePath)

$frames = @()
foreach ($size in $sizes) {
    $tile = New-Object System.Drawing.Bitmap $size, $size, ([System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $graphics = [System.Drawing.Graphics]::FromImage($tile)
    $graphics.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::HighQuality
    $graphics.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
    $graphics.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
    $graphics.Clear([System.Drawing.Color]::Transparent)

    $inset = [Math]::Max(1.0, $size * 0.03)
    $radius = [Math]::Max(2.0, $size * 0.2)
    $rect = New-Object System.Drawing.RectangleF $inset, $inset, ($size - 2 * $inset), ($size - 2 * $inset)

    $path = New-Object System.Drawing.Drawing2D.GraphicsPath
    $diameter = 2 * $radius
    $path.AddArc($rect.X, $rect.Y, $diameter, $diameter, 180, 90)
    $path.AddArc($rect.Right - $diameter, $rect.Y, $diameter, $diameter, 270, 90)
    $path.AddArc($rect.Right - $diameter, $rect.Bottom - $diameter, $diameter, $diameter, 0, 90)
    $path.AddArc($rect.X, $rect.Bottom - $diameter, $diameter, $diameter, 90, 90)
    $path.CloseFigure()

    $background = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(255, 9, 16, 16))
    $graphics.FillPath($background, $path)
    $borderPen = New-Object System.Drawing.Pen ([System.Drawing.Color]::FromArgb(120, 255, 255, 255)), ([Math]::Max(1.0, $size / 48.0))
    $graphics.DrawPath($borderPen, $path)

    # Glifo recoloreado a blanco, ajustado al 62% de la baldosa
    $scale = [Math]::Min(($size * 0.62) / $source.Width, ($size * 0.62) / $source.Height)
    $glyphWidth = [int][Math]::Round($source.Width * $scale)
    $glyphHeight = [int][Math]::Round($source.Height * $scale)
    $glyphX = [int][Math]::Round(($size - $glyphWidth) / 2.0)
    $glyphY = [int][Math]::Round(($size - $glyphHeight) / 2.0)

    $glyph = New-Object System.Drawing.Bitmap $glyphWidth, $glyphHeight, ([System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $glyphGraphics = [System.Drawing.Graphics]::FromImage($glyph)
    $glyphGraphics.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
    $glyphGraphics.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
    $glyphGraphics.DrawImage($source, 0, 0, $glyphWidth, $glyphHeight)
    $glyphGraphics.Dispose()

    for ($x = 0; $x -lt $glyphWidth; $x++) {
        for ($y = 0; $y -lt $glyphHeight; $y++) {
            $pixel = $glyph.GetPixel($x, $y)
            if ($pixel.A -gt 0) {
                $glyph.SetPixel($x, $y, [System.Drawing.Color]::FromArgb($pixel.A, 245, 245, 245))
            }
        }
    }

    $graphics.DrawImage($glyph, $glyphX, $glyphY, $glyphWidth, $glyphHeight)
    $glyph.Dispose()

    $graphics.Dispose()
    $background.Dispose()
    $borderPen.Dispose()
    $path.Dispose()

    $stream = New-Object System.IO.MemoryStream
    $tile.Save($stream, [System.Drawing.Imaging.ImageFormat]::Png)
    $tile.Dispose()
    $frames += ,$stream.ToArray()
    $stream.Dispose()
}

$source.Dispose()

$file = [System.IO.File]::Create($outputPath)
$writer = New-Object System.IO.BinaryWriter $file
$writer.Write([UInt16]0)              # reservado
$writer.Write([UInt16]1)              # tipo: icono
$writer.Write([UInt16]$sizes.Count)   # numero de imagenes

$offset = 6 + 16 * $sizes.Count
for ($i = 0; $i -lt $sizes.Count; $i++) {
    $size = $sizes[$i]
    $dimension = if ($size -ge 256) { 0 } else { $size }
    $writer.Write([Byte]$dimension)
    $writer.Write([Byte]$dimension)
    $writer.Write([Byte]0)            # colores de paleta
    $writer.Write([Byte]0)            # reservado
    $writer.Write([UInt16]1)          # planos
    $writer.Write([UInt16]32)         # bits por pixel
    $writer.Write([UInt32]$frames[$i].Length)
    $writer.Write([UInt32]$offset)
    $offset += $frames[$i].Length
}

foreach ($frame in $frames) {
    $writer.Write($frame)
}

$writer.Close()
$file.Close()

Write-Host ("Icono generado: {0}" -f $outputPath)
