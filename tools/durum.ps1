# Sistemin anlik durumunu tools\durum.txt dosyasina yazar (Claude bu dosyayi okuyabiliyor).
# Kullanim: tools\durum.bat
$Out = Join-Path $PSScriptRoot 'durum.txt'
function PortAcik($p) {
    try { $c = New-Object Net.Sockets.TcpClient; $c.Connect('127.0.0.1', $p); $c.Close(); $true } catch { $false }
}
$satirlar = @()
$satirlar += "zaman: $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')"
foreach ($x in @(@(5432,'PostgreSQL'), @(8080,'Backend'), @(5173,'Web PWA'), @(8081,'Metro'))) {
    $satirlar += ("{0,-12} port {1,-5} {2}" -f $x[1], $x[0], $(if (PortAcik $x[0]) { 'ACIK' } else { 'kapali' }))
}
$satirlar += ''
$satirlar += 'surecler:'
foreach ($ad in @('postgres','java','node')) {
    $n = @(Get-Process -Name $ad -ErrorAction SilentlyContinue).Count
    $satirlar += ("  {0,-10} {1}" -f $ad, $n)
}
$satirlar += ''
$satirlar += 'docker: ' + $(if (Get-Command docker -ErrorAction SilentlyContinue) { 'kurulu' } else { 'YOK' })
$pgctl = 'D:\Gelistirme\pgsql17\bin\pg_ctl.exe'
$satirlar += 'yerel pgsql17: ' + $(if (Test-Path $pgctl) { 'var' } else { 'YOK' })

# --- PostgreSQL teshisi: sunucu baglanti kabul ediyor mu, etmiyorsa neden? ---
$satirlar += ''
$satirlar += 'postgresql teshisi:'
$psql = 'D:\Gelistirme\pgsql17\bin\psql.exe'
$PgData = 'D:\Veritabani\pgdata-hadibakima'
if (Test-Path $psql) {
    $env:PGCONNECT_TIMEOUT = '5'
    $cikti = & $psql -h 127.0.0.1 -p 5432 -U postgres -d postgres -tAc 'select 1' 2>&1
    $satirlar += '  psql cikis kodu: ' + $LASTEXITCODE
    foreach ($satir in @($cikti)) { $satirlar += '  psql: ' + ($satir -replace '\s+$','') }
} else {
    $satirlar += '  psql.exe bulunamadi'
}
$svc = Get-Service -Name 'postgresql-hadibakima' -ErrorAction SilentlyContinue
if ($svc) {
    $satirlar += ('  servis: postgresql-hadibakima {0} (baslangic: {1}) -- pencereden bagimsiz' -f $svc.Status, $svc.StartType)
} else {
    $satirlar += '  servis: KAYITLI DEGIL -- sunucu bir konsola bagli, Ctrl+C onu oldurur'
}
$pidFile = Join-Path $PgData 'postmaster.pid'
$satirlar += '  postmaster.pid: ' + $(if (Test-Path $pidFile) { 'var (sunucu kendini calisiyor sayiyor)' } else { 'yok' })
$pgLog = Join-Path $PgData 'server.log'
if (Test-Path $pgLog) {
    $satirlar += ''
    $satirlar += 'server.log son 25 satir:'
    foreach ($satir in (Get-Content $pgLog -Tail 25 -ErrorAction SilentlyContinue)) { $satirlar += '  ' + $satir }
} else {
    $satirlar += '  server.log bulunamadi: ' + $pgLog
}

$satirlar | Set-Content -Path $Out -Encoding UTF8
$satirlar | ForEach-Object { Write-Host $_ }
Start-Sleep -Seconds 2
