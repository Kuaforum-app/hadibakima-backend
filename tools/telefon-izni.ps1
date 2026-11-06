# Telefondan erisim icin Windows Guvenlik Duvari'na izin ekler (sadece "Ozel" aglar icin):
#   5173 = musteri sitesi (PWA), 8080 = backend (APK / uygulama dogrudan buna baglanir)
# Kullanim: telefon-izni.bat dosyasina SAG TIK > Yonetici olarak calistir.
$ports = @(5173, 8080)
foreach ($p in $ports) {
    $name = "Berberim dev $p"
    if (-not (Get-NetFirewallRule -DisplayName $name -ErrorAction SilentlyContinue)) {
        try {
            New-NetFirewallRule -DisplayName $name -Direction Inbound -Protocol TCP -LocalPort $p -Action Allow -Profile Private -ErrorAction Stop | Out-Null
            Write-Host "Izin eklendi: $p portu (Ozel aglar)." -ForegroundColor Green
        } catch {
            Write-Host "Izin eklenemedi ($p): Yonetici olarak calistirdiginizdan emin olun." -ForegroundColor Red
        }
    } else {
        Write-Host "Izin zaten var: $p" -ForegroundColor Green
    }
}
Write-Host ''
Write-Host 'Telefondan yine baglanamiyorsa Wi-Fi agin "Genel" olarak isaretli olabilir:'
Write-Host 'Ayarlar > Ag ve Internet > Wi-Fi > (agin) Ozellikler > Ag profili: Ozel'
Read-Host 'Kapatmak icin Enter'
