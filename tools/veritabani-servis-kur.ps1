# PostgreSQL'i WINDOWS SERVISI olarak kaydeder.
#
# NEDEN: pg_ctl ile konsoldan baslatilan PostgreSQL, o konsol penceresinin surec
# grubuna baglidir. Pencereyi kapatmak ya da Ctrl+C basmak sunucuyu da oldurur
# (server.log'da 0xC000013A = STATUS_CONTROL_C_EXIT). Servis olarak kaydedilince
# hicbir pencereye bagli olmaz, bilgisayar acilisinda kendi baslar.
#
# YONETICI OLARAK CALISTIRILMALI: tools\veritabani-servis-kur.bat sag tik ->
# "Yonetici olarak calistir".
param(
    [string]$ServisAdi = 'postgresql-hadibakima',
    [switch]$Kaldir
)

$PgBin  = 'D:\Gelistirme\pgsql17\bin'
$PgData = 'D:\Veritabani\pgdata-hadibakima'
$LogDir = 'D:\Gelistirme\pgsql17\log'

function Say($m, $c = 'Gray') { Write-Host $m -ForegroundColor $c }

$yonetici = ([Security.Principal.WindowsPrincipal] [Security.Principal.WindowsIdentity]::GetCurrent()
            ).IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
if (-not $yonetici) {
    Say 'Bu betik YONETICI yetkisi ister.' 'Red'
    Say 'tools\veritabani-servis-kur.bat dosyasina sag tiklayip "Yonetici olarak calistir" secin.' 'Yellow'
    Read-Host 'Kapatmak icin Enter'
    exit 1
}

$pgCtl = Join-Path $PgBin 'pg_ctl.exe'
if (-not (Test-Path $pgCtl)) { Say "pg_ctl bulunamadi: $pgCtl" 'Red'; Read-Host 'Enter'; exit 1 }

if ($Kaldir) {
    & $pgCtl unregister -N $ServisAdi
    Say "Servis kaldirildi: $ServisAdi" 'Green'
    Read-Host 'Kapatmak icin Enter'
    exit 0
}

# Calisan konsol-bagli sunucuyu temiz kapat (varsa), yoksa servis portu alamaz
if (Test-Path (Join-Path $PgData 'postmaster.pid')) {
    Say 'Calisan sunucu temiz kapatiliyor...' 'Yellow'
    & $pgCtl -D $PgData stop -m fast -w -t 30 2>&1 | ForEach-Object { Say "  $_" }
}

# server.log veri klasorunun ICINDE olmasin: PostgreSQL acilista veri klasorunu
# fsync ederken kendi log dosyasini acik bulup "sharing violation" veriyor.
New-Item -ItemType Directory -Force -Path $LogDir | Out-Null

Say "Servis kaydediliyor: $ServisAdi" 'Cyan'
& $pgCtl register -N $ServisAdi -D $PgData -S auto -o '"-p 5432"' 2>&1 | ForEach-Object { Say "  $_" }

Say 'Servis baslatiliyor...' 'Cyan'
Start-Service -Name $ServisAdi -ErrorAction SilentlyContinue
Start-Sleep -Seconds 3

$svc = Get-Service -Name $ServisAdi -ErrorAction SilentlyContinue
if ($svc) { Say ("Servis durumu: {0} (baslangic: {1})" -f $svc.Status, $svc.StartType) 'Green' }

$acik = $false
for ($i = 0; $i -lt 20; $i++) {
    try { $c = New-Object Net.Sockets.TcpClient; $c.Connect('127.0.0.1', 5432); $c.Close(); $acik = $true; break }
    catch { Start-Sleep -Milliseconds 700 }
}
if ($acik) {
    Say '' 
    Say 'PostgreSQL 5432 portunda ACIK ve artik hicbir pencereye bagli degil.' 'Green'
    Say 'Bilgisayar acilisinda kendi baslayacak; bu pencereyi kapatmak sunucuyu etkilemez.' 'Green'
} else {
    Say 'Servis baslatilamadi. Olay Goruntuleyici > Windows Gunlukleri > Uygulama bolumune bakin.' 'Red'
}
Read-Host 'Kapatmak icin Enter'
