$ler = Get-CimInstance Win32_Process -Filter "Name='node.exe'" | Where-Object { $_.CommandLine -like "*orkestra*" }
$n = 0
foreach ($p in $ler) { Stop-Process -Id $p.ProcessId -Force -ErrorAction SilentlyContinue; $n++ }
"durduruldu: $n surec" | Set-Content -Path (Join-Path $PSScriptRoot "orkestra-durdur-durum.txt") -Encoding UTF8
