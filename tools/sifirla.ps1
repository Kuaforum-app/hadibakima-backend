# GELISTIRME: veritabanini (hadibakima_dev) sifirlar. Sadece isletme sahibi Ahmet (owner@demo.com)
# ve "Usta Berber" isletmesi kalir; isletme profili, hizmetler, calisanlar, randevular, davetler silinir.
# Sonra backend (PostgreSQL ile) ve PWA acilir; uygulamayi sifirdan sahip gozuyle deneyebilirsiniz.
#
# Kullanim: tools\sifirla.bat dosyasina cift tiklayin. Kapatmak icin pencerede Enter'a basin.
# NOT: Bu islem GERI ALINAMAZ. Canli sunucuda calismaz (sadece dev profili).

param(
    [string]$Owner = 'owner@demo.com',
    [string]$WebDir = 'D:\Projeler\hadibakima\web'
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
Write-Host 'VERITABANI SIFIRLAMA (hadibakima_dev)' -ForegroundColor Yellow
Write-Host "Kalacak: $Owner ve isletmesi (ad, link, abonelik, giris sifresi)." -ForegroundColor Yellow
Write-Host 'Silinecek: diger isletmeler, calisanlar, hizmetler, randevular, davetler, fotograf listeleri, isletme bilgileri.' -ForegroundColor Yellow
$ans = Read-Host 'Devam edilsin mi? (E/H)'
if ($ans -notmatch '^[eE]') { Write-Host 'Vazgecildi, hicbir sey silinmedi.'; exit 0 }

Write-Host ''
Write-Host '[1/3] Acik sunucular kapatiliyor' -ForegroundColor Cyan
Stop-Port 8080
Stop-Port 5173
Start-Sleep -Seconds 2

Write-Host '[2/3] Backend sifirlayarak aciliyor (yaklasik 30-60 sn)' -ForegroundColor Cyan
if (Test-Path $BackendLog) { Remove-Item $BackendLog -Force -ErrorAction SilentlyContinue }
$bp = Start-Process -FilePath 'cmd.exe' -ArgumentList @('/c', "set SPRING_PROFILES_ACTIVE=dev&& set DEV_RESET_KEEP_OWNER=$Owner&& mvnw.cmd spring-boot:run > `"$BackendLog`" 2>&1") -WorkingDirectory $Root -WindowStyle Hidden -PassThru
$ok = $false
for ($i = 0; $i -lt 90; $i++) {
    Start-Sleep -Seconds 2
    if ($bp.HasExited) { break }
    try {
        $r = Invoke-WebRequest -Uri "$Api/api/public/businesses/usta-berber" -UseBasicParsing -TimeoutSec 3
        if ($r.StatusCode -eq 200) { $ok = $true; break }
    } catch {
        if ($_.Exception.Response) { $ok = $true; break }
    }
}
$log = ''
if (Test-Path $BackendLog) { $log = [string](Get-Content $BackendLog -Raw -Encoding UTF8) }
if (-not $ok) {
    Write-Host 'Backend acilamadi. Son satirlar:' -ForegroundColor Red
    if (Test-Path $BackendLog) { Get-Content $BackendLog -Tail 30 -Encoding UTF8 }
    Read-Host 'Kapatmak icin Enter'
    exit 1
}
if ($log -match '\[SIFIRLA\] Tamam') {
    Write-Host '  Sifirlandi: sadece sahip ve isletmesi kaldi.' -ForegroundColor Green
    ($log -split "`n") | Where-Object { $_ -match '\[SIFIRLA\]' } | ForEach-Object { Write-Host ('  ' + ($_ -replace '^.*\[SIFIRLA\]\s*', '')) -ForegroundColor DarkGray }
} elseif ($log -match '\[SIFIRLA\]') {
    Write-Host '  UYARI: sifirlama yapilamadi (sahip bulunamadi?). Ayrinti: tools\backend-log.txt' -ForegroundColor Red
} else {
    Write-Host '  UYARI: sifirlama satiri gorulmedi. Ayrinti: tools\backend-log.txt' -ForegroundColor Red
}

Write-Host '[3/3] PWA aciliyor' -ForegroundColor Cyan
$wp = $null
if (Test-Path $WebDir) {
    $wp = Start-Process -FilePath 'cmd.exe' -ArgumentList @('/c', "npm run dev -- --port 5173 --strictPort > `"$WebLog`" 2>&1") -WorkingDirectory $WebDir -WindowStyle Hidden -PassThru
    for ($i = 0; $i -lt 30; $i++) { Start-Sleep -Seconds 1; if (Port-Open 5173) { break } }
    if (Port-Open 5173) { Write-Host '  PWA: http://localhost:5173/b/usta-berber' -ForegroundColor Green }
    else { Write-Host '  PWA acilamadi (tools\web-log.txt)' -ForegroundColor Red }
} else {
    Write-Host "  PWA klasoru yok: $WebDir" -ForegroundColor Yellow
}

Write-Host ''
Write-Host 'HAZIR' -ForegroundColor Green
Write-Host "  Giris: $Owner / 123456" -ForegroundColor White
Write-Host '  Telefonda (emulatorde) hos geldin ekranini tekrar gormek icin:' -ForegroundColor White
Write-Host '    Ayarlar > Uygulamalar > Expo Go > Depolama > Verileri temizle, sonra uygulamayi tekrar acin.' -ForegroundColor White
Write-Host '  Not: dogrula.bat duman testi yeniden ornek kayit ekler; temiz kalsin istiyorsaniz calistirmayin.' -ForegroundColor DarkGray
Write-Host ''
Read-Host 'Sunuculari kapatmak icin Enter'
if ($bp -and -not $bp.HasExited) { & taskkill /PID $bp.Id /T /F 2>&1 | Out-Null }
if ($wp -and -not $wp.HasExited) { & taskkill /PID $wp.Id /T /F 2>&1 | Out-Null }
Stop-Port 8080
Stop-Port 5173
