# Her seyi ayaga kaldirir: PostgreSQL servisi + backend + PWA + Metro (LAN).
# Emulator ve fiziksel telefon AYNI ANDA calisabilsin diye Metro LAN IP'siyle acilir.
# Kullanim: tools\calistir-hepsi.bat   (guvenlik duvari kurali icin: yonetici olarak)
param([switch]$Durdur)

$Tools = $PSScriptRoot
$Root  = Split-Path $Tools -Parent
$WebDir = 'D:\Projeler\hadibakima\web'
$AppDir = 'D:\Projeler\hadibakima\app'

function Say($m, $c = 'Gray') { Write-Host $m -ForegroundColor $c }
function PortAcik($p) {
    try { $c = New-Object Net.Sockets.TcpClient; $c.Connect('127.0.0.1', $p); $c.Close(); $true } catch { $false }
}
function PortKapat($p) {
    Get-NetTCPConnection -LocalPort $p -State Listen -ErrorAction SilentlyContinue |
        ForEach-Object { Stop-Process -Id $_.OwningProcess -Force -ErrorAction SilentlyContinue }
}

# Wi-Fi / Ethernet uzerindeki gercek LAN IP'si (WSL ve sanal baglantilar elenir)
function LanIp {
    $aday = Get-NetIPAddress -AddressFamily IPv4 -ErrorAction SilentlyContinue |
        Where-Object { $_.IPAddress -notmatch '^(127\.|169\.254\.)' -and
                       $_.InterfaceAlias -notmatch 'WSL|vEthernet|Loopback|VirtualBox|VMware|Hyper-V' } |
        Sort-Object -Property SkipAsSource, InterfaceMetric
    if ($aday) { return $aday[0].IPAddress }
    return '127.0.0.1'
}

if ($Durdur) {
    # Portu tutan sureci ALT SURECLERIYLE kapatir (mvnw -> java, npm -> node) ve gercekten bosalana kadar bekler.
    # Yonetici olarak acilmis surec normal pencereden kapatilamaz: o durumda ne yapilacagi yazilir.
    $kalan = @()
    foreach ($p in 8080, 5173, 8081) {
        $bagli = @(Get-NetTCPConnection -LocalPort $p -State Listen -ErrorAction SilentlyContinue)
        if ($bagli.Count -eq 0) { Say "  $p bos" 'DarkGray'; continue }
        foreach ($b in $bagli) {
            $ad = (Get-Process -Id $b.OwningProcess -ErrorAction SilentlyContinue).ProcessName
            Say "  $p -> $ad (PID $($b.OwningProcess)) kapatiliyor" 'Gray'
            cmd /c "taskkill /PID $($b.OwningProcess) /T /F >nul 2>&1"
        }
        $bos = $false
        for ($i = 0; $i -lt 20; $i++) {
            Start-Sleep -Milliseconds 500
            if (-not (Get-NetTCPConnection -LocalPort $p -State Listen -ErrorAction SilentlyContinue)) { $bos = $true; break }
        }
        if ($bos) { Say "  $p kapandi" 'Green' } else { $kalan += $p }
    }
    if ($kalan.Count -gt 0) {
        Say ''
        Say ("  KAPANMADI: " + ($kalan -join ', ')) 'Red'
        Say '  Bu surecler buyuk ihtimalle YONETICI olarak acildi.' 'Yellow'
        Say '  Cozum: durdur-hepsi.bat -> sag tik -> "Yonetici olarak calistir".' 'Yellow'
        Say '  Olmazsa: Gorev Yoneticisi -> Ayrintilar -> java.exe ve node.exe -> Gorevi sonlandir.' 'Yellow'
        Read-Host 'Kapatmak icin Enter'; exit 1
    }
    Say 'Backend, PWA ve Metro durduruldu. (PostgreSQL servisi calismaya devam ediyor.)' 'Green'
    Read-Host 'Kapatmak icin Enter'; exit 0
}

$ip = LanIp
Say ''
Say "Bu makinenin LAN adresi: $ip" 'Cyan'
Say ''

# 1) PostgreSQL
$svc = Get-Service -Name 'postgresql-hadibakima' -ErrorAction SilentlyContinue
if ($svc) {
    if ($svc.Status -ne 'Running') { Start-Service postgresql-hadibakima; Start-Sleep -Seconds 3 }
    Say "[1/4] PostgreSQL servisi: $((Get-Service postgresql-hadibakima).Status)" 'Green'
} elseif (PortAcik 5432) {
    Say '[1/4] PostgreSQL acik (servis degil - tools\veritabani-servis-kur.bat onerilir)' 'Yellow'
} else {
    Say '[1/4] PostgreSQL KAPALI. tools\veritabani-servis-kur.bat calistirin (yonetici).' 'Red'
}

# 2) Backend
# Calisan backend DOGRU adresle mi acilmis? PUBLIC_BASE_URL QR kodun icine gomuluyor ve
# backend acilirken okunuyor; IP degisirse ya da betik guncellenirse eski deger kalir ve
# QR telefonda acilmaz. Her acilista kullanilan adresi isarete yaziyoruz; uyusmuyorsa yeniden baslat.
$isaret = Join-Path $Tools 'backend-adres.txt'
$istenen = "http://${ip}:5173"
$mevcut = if (Test-Path $isaret) { (Get-Content $isaret -Raw).Trim() } else { '' }
if ((PortAcik 8080) -and ($mevcut -ne $istenen)) {
    Say "[2/4] Backend acik ama eski adresle ($(if ($mevcut) { $mevcut } else { 'bilinmiyor' }))." 'Yellow'
    Say "      QR kodun dogru calismasi icin yeniden baslatiliyor -> $istenen" 'Yellow'
    PortKapat 8080
    # Stop-Process esazamansiz: port gercekten kapanana kadar bekle, sabit uyku yetmiyor
    # (2 sn sonra port hala acik gorunup "zaten acik" dalina dusuyordu).
    $kapandi = $false
    for ($i = 0; $i -lt 30; $i++) {
        Start-Sleep -Milliseconds 500
        if (-not (PortAcik 8080)) { $kapandi = $true; break }
        if ($i % 6 -eq 5) { PortKapat 8080 }   # inatci surec icin tekrar dene
    }
    if (-not $kapandi) {
        Say '      Eski backend kapatilamadi. Gorev Yoneticisi''nden java.exe''yi kapatip tekrar deneyin.' 'Red'
    }
}
if (PortAcik 8080) {
    Say '[2/4] Backend zaten acik ve adresi dogru (8080)' 'Green'
} else {
    Say '[2/4] Backend aciliyor...' 'Cyan'
    $log = Join-Path $Tools 'backend-log.txt'
    # PUBLIC_BASE_URL: QR kodun ve paylasim linkinin gosterdigi adres. Varsayilani
    # http://localhost:5173 ve telefonda "localhost" telefonun KENDISI demek -> QR calismaz.
    # CORS_ORIGINS: PWA telefonda http://<ip>:5173 adresinden aciliyor; bu origin listede
    # yoksa tarayici backend isteklerini engeller ve isletme sayfasi bos gelir.
    $env:PUBLIC_BASE_URL = "http://${ip}:5173"
    $komut = "set SPRING_PROFILES_ACTIVE=dev&& set PUBLIC_BASE_URL=http://${ip}:5173&& " +
             "set CORS_ORIGINS=http://localhost:5173,http://${ip}:5173&& " +
             ".\mvnw.cmd spring-boot:run > `"$log`" 2>&1"
    Start-Process -FilePath 'cmd.exe' -ArgumentList @('/c', $komut) `
        -WorkingDirectory $Root -WindowStyle Hidden | Out-Null
    for ($i = 0; $i -lt 60; $i++) { Start-Sleep -Seconds 2; if (PortAcik 8080) { break } }
    if (PortAcik 8080) { $istenen | Set-Content -Path $isaret -Encoding UTF8 }
    Say $(if (PortAcik 8080) { '      acildi' } else { '      ACILAMADI - backend-log.txt bakin' }) `
        $(if (PortAcik 8080) { 'Green' } else { 'Red' })
}

# 3) Musteri PWA
# VITE_API_BASE_URL: PWA'nin backend adresi. Vite bu degeri SUNUCU ACILIRKEN koda gomuyor.
# Verilmezse api.ts "http://localhost:8080"e dusuyor; telefonda localhost telefonun KENDISI
# demek, sayfa aciliyor ama "Sunucuya ulasilamadi" veriyor. Backend gibi burada da isaret tut.
# package.json degistiyse (yeni kutuphane eklendiyse) once kur, PWA'yi da yeniden baslat
$paket = Join-Path $WebDir 'package.json'
$kurulu = Join-Path $WebDir 'node_modules\.package-lock.json'
if ((Test-Path $paket) -and (-not (Test-Path $kurulu) -or (Get-Item $paket).LastWriteTime -gt (Get-Item $kurulu).LastWriteTime)) {
    Say '[3/4] PWA icin yeni kutuphaneler kuruluyor (npm install)...' 'Cyan'
    $kur = Start-Process -FilePath 'cmd.exe' -ArgumentList @('/c', 'npm install --no-audit --no-fund') -WorkingDirectory $WebDir -WindowStyle Hidden -PassThru -Wait
    if ($kur.ExitCode -eq 0) {
        # npm, degisiklik yoksa kilit dosyasina dokunmayabilir; ayni kurulumu tekrar tetiklemesin
        if (Test-Path $kurulu) { (Get-Item $kurulu).LastWriteTime = Get-Date }
        Say '      kuruldu' 'Gray'
        if (PortAcik 5173) { PortKapat 5173; Start-Sleep -Seconds 2 }
    } else {
        Say '      npm install basarisiz; hadibakima-web klasorunde elle "npm install" calistir' 'Red'
    }
}
$webIsaret = Join-Path $Tools 'web-adres.txt'
$webIstenen = "http://${ip}:8080"
$webMevcut = if (Test-Path $webIsaret) { (Get-Content $webIsaret -Raw).Trim() } else { '' }
if ((PortAcik 5173) -and ($webMevcut -ne $webIstenen)) {
    Say "[3/4] PWA acik ama eski API adresiyle ($(if ($webMevcut) { $webMevcut } else { 'bilinmiyor' }))." 'Yellow'
    Say "      Telefonda calismasi icin yeniden baslatiliyor -> $webIstenen" 'Yellow'
    PortKapat 5173
    for ($i = 0; $i -lt 30; $i++) {
        Start-Sleep -Milliseconds 500
        if (-not (PortAcik 5173)) { break }
        if ($i % 6 -eq 5) { PortKapat 5173 }
    }
}
# Adresi .env.local'e de yaz: hem bu betik hem elle "npm run dev" ayni adresi kullansin.
# .env.local .gitignore'da, repoya gitmiyor.
if (Test-Path $WebDir) {
    "VITE_API_BASE_URL=http://${ip}:8080" | Set-Content -Path (Join-Path $WebDir '.env.local') -Encoding UTF8
}
if (PortAcik 5173) {
    Say '[3/4] PWA zaten acik ve adresi dogru (5173)' 'Green'
} elseif (Test-Path $WebDir) {
    Say '[3/4] PWA aciliyor...' 'Cyan'
    $wlog = Join-Path $Tools 'web-log.txt'
    $webKomut = "set VITE_API_BASE_URL=http://${ip}:8080&& npm run dev -- --host > `"$wlog`" 2>&1"
    Start-Process -FilePath 'cmd.exe' -ArgumentList @('/c', $webKomut) `
        -WorkingDirectory $WebDir -WindowStyle Hidden | Out-Null
    for ($i = 0; $i -lt 30; $i++) { Start-Sleep -Seconds 1; if (PortAcik 5173) { break } }
    if (PortAcik 5173) { $webIstenen | Set-Content -Path $webIsaret -Encoding UTF8 }
    Say $(if (PortAcik 5173) { '      acildi' } else { '      acilamadi' }) 'Gray'
}

# 4) Metro - LAN: emulator ve telefon ayni anda
#    EXPO_OFFLINE=1: Expo acilista internete sorgu atip ilk cevabi ~90 sn geciktiriyordu; uygulama beklemeden bos ekranda kaliyordu.
if (PortAcik 8081) {
    Say '[4/4] Metro zaten acik (8081). Adres degistiyse once: tools\calistir-hepsi.bat -Durdur' 'Yellow'
} else {
    Say '[4/4] Metro aciliyor (LAN)...' 'Cyan'
    $env:EXPO_PUBLIC_API_URL = "http://${ip}:8080"
    $env:EXPO_PUBLIC_WEB_URL = "http://${ip}:5173"
    Start-Process -FilePath 'cmd.exe' `
        -ArgumentList @('/c', "set EXPO_OFFLINE=1&& set EXPO_PUBLIC_API_URL=http://${ip}:8080&& set EXPO_PUBLIC_WEB_URL=http://${ip}:5173&& npx expo start --dev-client --host lan --port 8081") `
        -WorkingDirectory $AppDir | Out-Null
    Say '      Metro kendi penceresinde acildi (QR kodu orada).' 'Green'
}

# Guvenlik duvari: telefon LAN uzerinden baglanacak
$yonetici = ([Security.Principal.WindowsPrincipal] [Security.Principal.WindowsIdentity]::GetCurrent()
            ).IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
Say ''
if ($yonetici) {
    foreach ($p in 8080, 8081, 5173) {
        $ad = "HadiBakima gelistirme $p"
        if (-not (Get-NetFirewallRule -DisplayName $ad -ErrorAction SilentlyContinue)) {
            New-NetFirewallRule -DisplayName $ad -Direction Inbound -Action Allow `
                -Protocol TCP -LocalPort $p -Profile Private | Out-Null
            Say "Guvenlik duvari kurali eklendi: $p (yalniz ozel ag)" 'Green'
        }
    }
} else {
    Say 'NOT: Telefon baglanamazsa bu betigi BIR KEZ yonetici olarak calistir;' 'Yellow'
    Say '     8080/8081/5173 icin guvenlik duvari kurali ekler (yalniz ozel ag).' 'Yellow'
}

Say ''
Say '--- Adresler ---' 'Cyan'
Say "  Backend     http://${ip}:8080"
Say "  Musteri PWA http://${ip}:5173"
Say "  Metro       http://${ip}:8081"
Say ''
Say "  QR kod ve paylasim linki artik http://${ip}:5173/b/<slug> gosteriyor." 'Green'
Say '  Telefon ayni Wi-Fi''da oldugu surece QR okutuldugunda sayfa acilir.' 'Green'
Say ''
Say '  Emulator ve telefon ayni adresi kullanir; ikisi birden calisabilir.' 'Green'
Say '  Giris: owner@demo.com / 123456'
Say ''
Read-Host 'Kapatmak icin Enter (sunucular calismaya devam eder)'
