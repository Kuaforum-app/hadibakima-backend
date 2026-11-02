# Telefondan erisim icin Windows Guvenlik Duvari'na 5173 portu izni ekler (sadece "Ozel" aglar icin).
$name = 'Berberim dev 5173'
if (-not (Get-NetFirewallRule -DisplayName $name -ErrorAction SilentlyContinue)) {
    New-NetFirewallRule -DisplayName $name -Direction Inbound -Protocol TCP -LocalPort 5173 -Action Allow -Profile Private | Out-Null
    Write-Host 'Izin eklendi: 5173 portu (Ozel aglar).' -ForegroundColor Green
} else {
    Write-Host 'Izin zaten var.' -ForegroundColor Green
}
Write-Host ''
Write-Host 'Telefondan yine acilmiyorsa Wi-Fi agin "Genel" olarak isaretli olabilir:'
Write-Host 'Ayarlar > Ag ve Internet > Wi-Fi > (agin) Ozellikler > Ag profili: Ozel'
Start-Sleep -Seconds 12
