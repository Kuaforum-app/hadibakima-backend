# PostgreSQL'i (yerel gelistirme) arka planda baslatir. Docker GEREKMEZ.
# Bu makinede PostgreSQL 17 "zip" kurulumu: D:\Gelistirme\pgsql17 (program), D:\Veritabani\pgdata-hadibakima (veri).
# Kullanim: tools\veritabani-baslat.bat   (ya da: powershell -ExecutionPolicy Bypass -File tools\veritabani-baslat.ps1)
param(
    [switch]$Durdur
)

$PgBin = 'D:\Gelistirme\pgsql17\bin'
$PgData = 'D:\Veritabani\pgdata-hadibakima'
$Log = Join-Path $PgData 'server.log'

# ONEMLI: Makinenin PATH'inde baska bir (bozuk/yarim) PostgreSQL kurulumu varsa
# postgres alt surecleri yanlis DLL yukleyip 0xC0000142 ile coker. Kendi yolumuza
# guvenmek icin once PATH'i bu girdilerden temizliyoruz.
$env:PATH = (($env:PATH -split ';') | Where-Object { $_ -and ($_ -notmatch 'PostgreSQL') }) -join ';'

function Say($m, $c = 'Gray') { Write-Host $m -ForegroundColor $c }

if (-not (Test-Path (Join-Path $PgBin 'pg_ctl.exe'))) {
    Say "PostgreSQL bulunamadi: $PgBin" 'Red'
    Say 'Docker kullanacaksaniz: docker compose -f docker-compose.dev.yml up -d db' 'Yellow'
    exit 1
}
if (-not (Test-Path (Join-Path $PgData 'PG_VERSION'))) {
    Say "Veri klasoru yok: $PgData" 'Red'
    Say "Olusturmak icin: `"$PgBin\initdb.exe`" -D `"$PgData`" -U postgres --pwfile=<sifre-dosyasi> -E UTF8 --locale=C" 'Yellow'
    exit 1
}

function Port-Open([int]$p) {
    try { return [bool](Get-NetTCPConnection -LocalPort $p -State Listen -ErrorAction Stop) } catch { return $false }
}

if ($Durdur) {
    if (Port-Open 5432) {
        & (Join-Path $PgBin 'pg_ctl.exe') -D $PgData stop -m fast | Out-Null
        Say 'PostgreSQL durduruldu.' 'Green'
    } else {
        Say 'PostgreSQL zaten kapali.' 'Yellow'
    }
    exit 0
}

if (Port-Open 5432) {
    Say 'PostgreSQL 5432 portunda zaten ACIK.' 'Green'
    exit 0
}

Say "PostgreSQL baslatiliyor ($PgData)..."
# ONEMLI: pg_ctl ciktisini BORUYA (| Out-Null) verme. pg_ctl'nin baslattigi postgres
# sunucusu stdout tutamacini miras aliyor, boru hic kapanmiyor ve PowerShell burada
# sonsuza kadar bekliyor ("PostgreSQL baslatiliyor" yazisinda asili kaliyor).
# Start-Process ayri bir surec baslatir, tutamac mirasi olmaz; -w pg_ctl'nin sunucu
# hazir olana kadar beklemesini, -t 30 en fazla 30 saniye beklemesini saglar.
$pgArgs = @('-D', "`"$PgData`"", '-l', "`"$Log`"", '-o', '"-p 5432"', '-w', '-t', '30', 'start')
$proc = Start-Process -FilePath (Join-Path $PgBin 'pg_ctl.exe') -ArgumentList $pgArgs `
        -NoNewWindow -PassThru -Wait -ErrorAction SilentlyContinue
if ($proc -and $proc.ExitCode -ne 0) {
    Say "pg_ctl $($proc.ExitCode) koduyla dondu; port kontrolune geciliyor." 'Yellow'
}

for ($i = 0; $i -lt 30; $i++) {
    Start-Sleep -Milliseconds 700
    if (Port-Open 5432) {
        Say 'PostgreSQL 5432 portunda ACIK.' 'Green'
        exit 0
    }
}

Say 'PostgreSQL baslatilamadi. Son satirlar:' 'Red'
if (Test-Path $Log) { Get-Content $Log -Tail 15 }
exit 1
