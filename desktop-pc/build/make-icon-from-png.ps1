Add-Type -AssemblyName System.Drawing

# 用安卓工程里的原版品牌图标（1024x1024）生成 Windows 多尺寸 ICO
$src = "D:\codex\projects\lunaxy-pc-build\app\src\main\res\drawable-nodpi\icon_xm.png"
$outDir = Split-Path -Parent $MyInvocation.MyCommand.Path

$original = [System.Drawing.Image]::FromFile($src)
$big = [int]$original.Width
if ($big -le 0) { throw "无法读取源图尺寸" }

# 圆角遮罩：原图四角纯黑，抠成透明更适合 Windows 桌面
$masked = New-Object System.Drawing.Bitmap($big, $big)
$g = [System.Drawing.Graphics]::FromImage($masked)
$g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
$g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
$g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
$g.Clear([System.Drawing.Color]::Transparent)

$pad = [int]($big * 0.004)
$edge = [int]($big - $pad * 2)
$radius = [int]($big * 0.222)
$rect = [System.Drawing.Rectangle]::new($pad, $pad, $edge, $edge)
$path = [System.Drawing.Drawing2D.GraphicsPath]::new()
$d2 = $radius * 2
$path.AddArc($rect.X, $rect.Y, $d2, $d2, 180, 90)
$path.AddArc(($rect.X + $edge - $d2), $rect.Y, $d2, $d2, 270, 90)
$path.AddArc(($rect.X + $edge - $d2), ($rect.Y + $edge - $d2), $d2, $d2, 0, 90)
$path.AddArc($rect.X, ($rect.Y + $edge - $d2), $d2, $d2, 90, 90)
$path.CloseFigure()

$g.SetClip($path)
$g.DrawImage($original, $rect)
$g.ResetClip()
$g.Dispose()
$original.Dispose()

$masterPng = Join-Path $outDir "icon-1024.png"
$masked.Save($masterPng, [System.Drawing.Imaging.ImageFormat]::Png)

# 多尺寸 PNG 载荷
$icoSizes = @(256, 128, 64, 48, 32, 16)
$pngs = @()
foreach ($s in $icoSizes) {
  $px = [int]$s
  $bmp = New-Object System.Drawing.Bitmap($px, $px)
  $gg = [System.Drawing.Graphics]::FromImage($bmp)
  $gg.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
  $gg.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
  $gg.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
  $gg.Clear([System.Drawing.Color]::Transparent)
  $gg.DrawImage($masked, 0, 0, $px, $px)
  $gg.Dispose()
  $ms = [System.IO.MemoryStream]::new()
  $bmp.Save($ms, [System.Drawing.Imaging.ImageFormat]::Png)
  $pngs += , ($ms.ToArray())
  $bmp.Dispose()
  $ms.Dispose()
}

# 额外导出 256 PNG 供界面/商店展示使用
$b256 = New-Object System.Drawing.Bitmap(256, 256)
$g256 = [System.Drawing.Graphics]::FromImage($b256)
$g256.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
$g256.Clear([System.Drawing.Color]::Transparent)
$g256.DrawImage($masked, 0, 0, 256, 256)
$g256.Dispose()
$b256.Save((Join-Path $outDir "icon-256.png"), [System.Drawing.Imaging.ImageFormat]::Png)
$b256.Dispose()
$masked.Dispose()

$icoPath = Join-Path $outDir "icon.ico"
$fs = [System.IO.File]::Create($icoPath)
$bw = [System.IO.BinaryWriter]::new($fs)
$bw.Write([UInt16]0)
$bw.Write([UInt16]1)
$bw.Write([UInt16]$icoSizes.Count)
$offset = 6 + 16 * $icoSizes.Count
for ($i = 0; $i -lt $icoSizes.Count; $i++) {
  $s = [int]$icoSizes[$i]
  $bytes = $pngs[$i]
  $dim = 0
  if ($s -lt 256) { $dim = $s }
  $bw.Write([Byte]$dim)
  $bw.Write([Byte]$dim)
  $bw.Write([Byte]0)
  $bw.Write([Byte]0)
  $bw.Write([UInt16]1)
  $bw.Write([UInt16]32)
  $bw.Write([UInt32]$bytes.Length)
  $bw.Write([UInt32]$offset)
  $offset += $bytes.Length
}
foreach ($b in $pngs) { $bw.Write($b) }
$bw.Flush(); $bw.Close(); $fs.Close()

Write-Output ("ICO: " + $icoPath + "  " + (Get-Item -LiteralPath $icoPath).Length + " bytes")
