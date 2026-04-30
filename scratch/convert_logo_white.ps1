Add-Type -AssemblyName System.Drawing
$sourcePath = "d:\FYP\AI-Legal-Assistant\src\assets\logo.png"
$destPath = "d:\FYP\AI-Legal-Assistant\public\favicon-white.png"

$img = [System.Drawing.Bitmap]::FromFile($sourcePath)
$newImg = New-Object System.Drawing.Bitmap($img.Width, $img.Height)

for ($y = 0; $y -lt $img.Height; $y++) {
    for ($x = 0; $x -lt $img.Width; $x++) {
        $pixel = $img.GetPixel($x, $y)
        if ($pixel.A -gt 0) {
            $whitePixel = [System.Drawing.Color]::FromArgb($pixel.A, 255, 255, 255)
            $newImg.SetPixel($x, $y, $whitePixel)
        } else {
            $newImg.SetPixel($x, $y, [System.Drawing.Color]::FromArgb(0, 0, 0, 0))
        }
    }
}

$newImg.Save($destPath, [System.Drawing.Imaging.ImageFormat]::Png)
$img.Dispose()
$newImg.Dispose()
Write-Host "Success: White logo saved to $destPath"
