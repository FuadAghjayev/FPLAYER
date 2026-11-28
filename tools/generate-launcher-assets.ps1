Add-Type -AssemblyName System.Drawing

function New-Canvas([int]$Width, [int]$Height) {
    $bitmap = [System.Drawing.Bitmap]::new($Width, $Height)
    $graphics = [System.Drawing.Graphics]::FromImage($bitmap)
    $graphics.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
    $graphics.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
    $graphics.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
    return [PSCustomObject]@{ Bitmap = $bitmap; Graphics = $graphics }
}

function Fill-Polygon($Graphics, [string]$Color, [float[]]$Coordinates, [float]$Scale, [float]$X, [float]$Y) {
    $points = [System.Collections.Generic.List[System.Drawing.PointF]]::new()
    for ($i = 0; $i -lt $Coordinates.Length; $i += 2) {
        $points.Add([System.Drawing.PointF]::new($X + $Coordinates[$i] * $Scale, $Y + $Coordinates[$i + 1] * $Scale))
    }
    $brush = [System.Drawing.SolidBrush]::new([System.Drawing.ColorTranslator]::FromHtml($Color))
    $Graphics.FillPolygon($brush, $points.ToArray())
    $brush.Dispose()
}

# Matches the native vector mark in ic_fplayer_logo.xml.
function Draw-BrandMark($Graphics, [float]$Scale, [float]$X, [float]$Y) {
    Fill-Polygon $Graphics '#FFE2A0' @(24,29, 39,29, 58,71, 49,83) $Scale $X $Y
    Fill-Polygon $Graphics '#FFC247' @(69,29, 84,29, 60,83, 49,83) $Scale $X $Y
    Fill-Polygon $Graphics '#F5F7FA' @(47,28, 65,39, 47,50) $Scale $X $Y
}

function Save-Canvas($Canvas, [string]$Path) {
    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $Path) | Out-Null
    $Canvas.Bitmap.Save($Path, [System.Drawing.Imaging.ImageFormat]::Png)
    $Canvas.Graphics.Dispose()
    $Canvas.Bitmap.Dispose()
}

function Save-LauncherIcon([string]$Path, [int]$Size) {
    $canvas = New-Canvas $Size $Size
    $canvas.Graphics.Clear([System.Drawing.ColorTranslator]::FromHtml('#101722'))
    Draw-BrandMark $canvas.Graphics ($Size / 108.0) 0 0
    Save-Canvas $canvas $Path
}

function Save-Banner([string]$Path) {
    $canvas = New-Canvas 320 180
    $graphics = $canvas.Graphics
    $rect = [System.Drawing.Rectangle]::new(0, 0, 320, 180)
    $background = [System.Drawing.Drawing2D.LinearGradientBrush]::new(
        $rect, [System.Drawing.ColorTranslator]::FromHtml('#252A35'),
        [System.Drawing.ColorTranslator]::FromHtml('#101722'), 20.0
    )
    $graphics.FillRectangle($background, $rect)
    $line = [System.Drawing.Pen]::new([System.Drawing.Color]::FromArgb(18, 255, 194, 71), 1)
    foreach ($diameter in @(100, 160, 220, 280)) {
        $graphics.DrawEllipse($line, [float](260 - $diameter / 2), [float](90 - $diameter / 2), [float]$diameter, [float]$diameter)
    }
    Draw-BrandMark $graphics 0.9 17 38
    $white = [System.Drawing.SolidBrush]::new([System.Drawing.ColorTranslator]::FromHtml('#F5F7FA'))
    $amber = [System.Drawing.SolidBrush]::new([System.Drawing.ColorTranslator]::FromHtml('#FFC247'))
    $title = [System.Drawing.Font]::new('Segoe UI', 28, [System.Drawing.FontStyle]::Bold, [System.Drawing.GraphicsUnit]::Pixel)
    $subtitle = [System.Drawing.Font]::new('Segoe UI', 11, [System.Drawing.FontStyle]::Regular, [System.Drawing.GraphicsUnit]::Pixel)
    $graphics.DrawString('premiumtv', $title, $white, 108, 64)
    $graphics.DrawString('TV & CINEMA', $subtitle, $amber, 115, 108)
    $background.Dispose()
    $line.Dispose()
    $white.Dispose()
    $amber.Dispose()
    $title.Dispose()
    $subtitle.Dispose()
    Save-Canvas $canvas $Path
}

$icons = @{
    'mipmap-mdpi' = 48
    'mipmap-hdpi' = 72
    'mipmap-xhdpi' = 96
    'mipmap-xxhdpi' = 144
    'mipmap-xxxhdpi' = 192
}
foreach ($entry in $icons.GetEnumerator()) {
    Save-LauncherIcon "app/src/main/res/$($entry.Key)/ic_fplayer_launcher.png" $entry.Value
}
Save-Banner 'app/src/main/res/drawable-nodpi/ic_fplayer_tv_banner.png'
Save-LauncherIcon 'output/branding/premiumtv-icon.png' 512
Save-Banner 'output/branding/premiumtv-tv-banner.png'
