# Bilgisayarin uyumasini / ekranin kararmasini engeller.
# Yalnizca bu pencere acik kaldigi surece gecerlidir; pencereyi kapatinca
# Windows kendi guc ayarlarina geri doner. Kalici ayar DEGISTIRMEZ, yonetici GEREKMEZ.
# Kullanim: tools\uyanik-kal.bat   (durdurmak icin pencereyi kapat)
# Durum dosyasi: tools\uyanik-kal-durum.txt (her 60 sn tazelenir)

$Durum = Join-Path $PSScriptRoot 'uyanik-kal-durum.txt'

Add-Type -Name Power -Namespace Win32 -MemberDefinition @'
[DllImport("kernel32.dll", SetLastError = true)]
public static extern uint SetThreadExecutionState(uint esFlags);
'@

$ES_CONTINUOUS       = [uint32]'0x80000000'
$ES_SYSTEM_REQUIRED  = [uint32]'0x00000001'
$ES_DISPLAY_REQUIRED = [uint32]'0x00000002'
$Bayraklar = $ES_CONTINUOUS -bor $ES_SYSTEM_REQUIRED -bor $ES_DISPLAY_REQUIRED

if ([Win32.Power]::SetThreadExecutionState($Bayraklar) -eq 0) {
    'HATA: uyku engellenemedi' | Set-Content -Path $Durum -Encoding UTF8
    Write-Host 'Uyku engellenemedi.' -ForegroundColor Red
    Start-Sleep -Seconds 10
    exit 1
}

Write-Host ''
Write-Host '  Bilgisayar uyanik tutuluyor.' -ForegroundColor Green
Write-Host '  Uzun islem bitene kadar BU PENCEREYI KAPATMA.' -ForegroundColor Yellow
Write-Host ''

try {
    while ($true) {
        [void][Win32.Power]::SetThreadExecutionState($Bayraklar)
        "CALISIYOR pid=$PID son={0}" -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss') | Set-Content -Path $Durum -Encoding UTF8
        Write-Host ("  {0}  uyanik" -f (Get-Date -Format 'HH:mm:ss')) -ForegroundColor DarkGray
        Start-Sleep -Seconds 60
    }
} finally {
    [void][Win32.Power]::SetThreadExecutionState($ES_CONTINUOUS)
    'DURDU' | Set-Content -Path $Durum -Encoding UTF8
}
