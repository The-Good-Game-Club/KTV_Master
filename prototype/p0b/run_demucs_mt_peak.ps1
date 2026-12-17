$ErrorActionPreference = "Stop"
$exe = "C:\Users\user\Desktop\KTV_Master_v2\prototype\p0\demucs_cpp\build\demucs_mt.cpp.main.exe"
$model = "C:\Users\user\Desktop\KTV_Master_v2\prototype\p0\models\ggml-model-htdemucs-4s-f16.bin"
$wav = $args[0]
$out = $args[1]
$threads = $args[2]
$env:PATH = "C:\msys64\mingw64\bin;" + $env:PATH

New-Item -ItemType Directory -Force -Path $out | Out-Null
$sw = [System.Diagnostics.Stopwatch]::StartNew()
$p = Start-Process -FilePath $exe -ArgumentList @($model, $wav, $out, $threads) -PassThru -NoNewWindow -RedirectStandardOutput "$out\stdout.txt" -RedirectStandardError "$out\stderr.txt"
$peak = 0
while (-not $p.HasExited) {
  try { $p.Refresh(); if ($p.WorkingSet64 -gt $peak) { $peak = $p.WorkingSet64 } } catch {}
  Start-Sleep -Milliseconds 500
}
$sw.Stop()
$peakMB = [math]::Round($peak / 1MB, 0)
Write-Output ("THREADS={0}  WALL_SEC={1:N1}  PEAK_RSS_MB={2}" -f $threads, $sw.Elapsed.TotalSeconds, $peakMB)
