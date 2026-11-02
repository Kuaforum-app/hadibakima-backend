# GELISTIRME: backend'i ve PWA'yi YENIDEN BASLATIR. Veritabanina dokunmaz, test calistirmaz.
# Kod degisikliginden sonra sunucuyu guncellemek icin kullanin.
#
# Kullanim: tools\baslat.bat dosyasina cift tiklayin. Kapatmak icin pencerede Enter'a basin.

param(
    [string]$WebDir = 'D:\berberim-web'
)

[Console]::OutputEncoding = [Text.Encoding]::UTF8
$ErrorActionPreference = 'Continue'

$Tools = $PSScriptRoot
$Root = Split-Path $Tools -Parent
$Api = 'http://localhost:8080'
$BackendLog = Join-Path $Tools 'backend-log.txt'
$WebLog = Join-Path $Tools 'web-log.txt'

function Port-Open([int]$port) {
    try {
        $c = New-Object System.Net.Sockets.TcpClient
        $iar = $c.BeginConnect('127.0.0.1', $port, $null, $null)
        $ok = $iar.AsyncWaitHandle.WaitOne(1500)
        if ($ok) { $c.EndConnect($iar) }
        $c.Close()
        return $ok
    } catch { return $false }
}

function Stop-Port([int]$port) {
    Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue | ForEach-Object {
        Stop-Process -Id $_.OwningProcess -Force -ErrorAction SilentlyContinue
        Write-Host "  Port $port kapatildi" -ForegroundColor DarkGray
    }
}

Write-Host ''
Write-Host '[1/3] Acik sunucular kapatiliyor' -ForegroundColor Cyan
Stop-Port 8080
Stop-Port 5173
Start-Sleep -Seconds 2

Write-Host '[2/3] Backend aciliyor (yaklasik 30-60 sn, veriler korunur)' -ForegroundColor Cyan
if (Test-Path $BackendLog) { Remove-Item $BackendLog -Force -ErrorAction SilentlyContinue }
$bp = Start-Process -FilePath 'cmd.exe' -ArgumentList @('/c', "set SPRING_PROFILES_ACTIVE=dev&& set DEV_RESET_KEEP_OWNER=&& mvnw.cmd spring-boot:run > `"$BackendLog`" 2>&1") -WorkingDirectory $Root -WindowStyle Hidden -PassThru
$ok = $false
for ($i = 0; $i -lt 90; $i++) {
    Start-Sleep -Seconds 2
    if ($bp.HasExited) { break }
    try {
        $r = Invoke-WebRequest -Uri "$Api/api/public/businesses/__yok__" -UseBasicParsing -TimeoutSec 3
        $ok = $true; break
    } catch {
        if ($_.Exception.Response) { $ok = $true; break }
    }
}
if (-not $ok) {
    Write-Host 'Backend acilamadi. Son satirlar:' -ForegroundColor Red
    if (Test-Path $BackendLog) { Get-Content $BackendLog -Tail 30 -Encoding UTF8 }
    Read-Host 'Kapatmak icin Enter'
    exit 1
}
Write-Host '  Backend hazir: http://localhost:8080' -ForegroundColor Green
$log = ''
if (Test-Path $BackendLog) { $log = [string](Get-Content $BackendLog -Raw -Encoding UTF8) }
($log -split "`n") | Where-Object { $_ -match 'E-posta dogrulamasi kapali|E-posta doğrulaması kapalı' } | ForEach-Object {
    Write-Host ('  ' + ($_ -replace '^.*:\s+E-posta', 'E-posta')) -ForegroundColor DarkGray
}

Write-Host '[3/3] PWA aciliyor' -ForegroundColor Cyan
$wp = $null
if (Test-Path $WebDir) {
    $wp = Start-Process -FilePath 'cmd.exe' -ArgumentList @('/c', "npm run dev -- --port 5173 --strictPort > `"$WebLog`" 2>&1") -WorkingDirectory $WebDir -WindowStyle Hidden -PassThru
    for ($i = 0; $i -lt 30; $i++) { Start-Sleep -Seconds 1; if (Port-Open 5173) { break } }
    if (Port-Open 5173) { Write-Host '  PWA: http://localhost:5173' -ForegroundColor Green }
    else { Write-Host '  PWA acilamadi (tools\web-log.txt)' -ForegroundColor Red }
} else {
    Write-Host "  PWA klasoru yok: $WebDir" -ForegroundColor Yellow
}

Write-Host ''
Write-Host 'HAZIR (veriler korundu)' -ForegroundColor Green
Write-Host ''
Read-Host 'Sunuculari kapatmak icin Enter'
if ($bp -and -not $bp.HasExited) { & taskkill /PID $bp.Id /T /F 2>&1 | Out-Null }
if ($wp -and -not $wp.HasExited) { & taskkill /PID $wp.Id /T /F 2>&1 | Out-Null }
Stop-Port 8080
Stop-Port 5173
