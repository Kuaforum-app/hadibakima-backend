@echo off
rem 8080 (backend) ve 5173 (PWA) portlarini tutan java/node islemlerini kapatir.
powershell -NoProfile -ExecutionPolicy Bypass -Command "foreach($p in 8080,5173){ Get-NetTCPConnection -LocalPort $p -State Listen -ErrorAction SilentlyContinue | ForEach-Object { Stop-Process -Id $_.OwningProcess -Force -ErrorAction SilentlyContinue; Write-Host ('Port ' + $p + ' kapatildi') } }"
pause
