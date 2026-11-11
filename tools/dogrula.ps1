# Tek tikla dogrulama: testler -> PostgreSQL ile backend -> duman testi -> PWA -> tarayici.
#
# Kullanim: tools\dogrula.bat dosyasina cift tiklayin.
# (ya da: powershell -ExecutionPolicy Bypass -File tools\dogrula.ps1)
#
# Sonuc raporu: tools\dogrula-rapor.txt  (tum ozet + hata ayrintilari tek dosyada)
# Betik bitince sunucular ACIK kalir, tarayicida PWA'yi deneyebilirsiniz.
# Kapatmak icin pencerede Enter'a basin.

param(
    [string]$WebDir = 'D:\berberim-web'
)

[Console]::OutputEncoding = [Text.Encoding]::UTF8
$ErrorActionPreference = 'Continue'

# Testler bellek ici H2 ile calisir; dev profili SADECE backend acilirken verilir (Start-Backend).
Remove-Item Env:SPRING_PROFILES_ACTIVE -ErrorAction SilentlyContinue

$Tools = $PSScriptRoot
$Root = Split-Path $Tools -Parent
$Api = 'http://localhost:8080'
$Web = 'http://localhost:5173'
$ReportPath = Join-Path $Tools 'dogrula-rapor.txt'
$Rep = New-Object System.Collections.Generic.List[string]
$Summary = [ordered]@{}
$Started = New-Object System.Collections.Generic.List[int]
$CHECK = [string][char]0x2713
$CROSS = [string][char]0x2717

function Say([string]$msg, [string]$color = 'Gray') {
    Write-Host $msg -ForegroundColor $color
    $Rep.Add($msg)
}

function Head([string]$msg) {
    Say ''
    Say $msg 'Cyan'
}

function Add-Block([string]$title, $lines) {
    $Rep.Add('')
    $Rep.Add("----- $title -----")
    foreach ($l in $lines) { $Rep.Add([string]$l) }
}

function Tail-File([string]$path, [int]$n = 40) {
    if (Test-Path $path) { return @(Get-Content $path -Tail $n -Encoding UTF8) }
    return @('(log dosyasi yok)')
}

function Port-Open([int]$port) {
    try {
        $c = New-Object System.Net.Sockets.TcpClient
        $iar = $c.BeginConnect('127.0.0.1', $port, $null, $null)
        $ok = $iar.AsyncWaitHandle.WaitOne(1500)
        if ($ok) { $c.EndConnect($iar) }
        $c.Close()
        return $ok
    } catch {
        return $false
    }
}

# Portu tutan eski bir java/node islemi varsa (kullanici onayiyla) kapatir.
function Free-Port([int]$port, [string[]]$allowed) {
    $conn = Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $conn) { return $true }
    $proc = Get-Process -Id $conn.OwningProcess -ErrorAction SilentlyContinue
    $name = '?'
    if ($proc) { $name = $proc.ProcessName }
    Say "Port $port su an '$name' (PID $($conn.OwningProcess)) tarafindan kullaniliyor." 'Yellow'
    if ($allowed -contains $name) {
        $ans = Read-Host '  Eski islemi kapatayim mi? (E/H)'
        if ($ans -match '^[eE]') {
            # Alt surecleriyle kapat (mvnw -> java, npm -> node) ve port gercekten bosalana kadar bekle (en cok 15 sn)
            & taskkill /PID $conn.OwningProcess /T /F 2>&1 | Out-Null
            for ($i = 0; $i -lt 30; $i++) {
                Start-Sleep -Milliseconds 500
                if (-not (Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue)) { return $true }
                if ($i -eq 10) {
                    $c2 = Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1
                    if ($c2) { & taskkill /PID $c2.OwningProcess /T /F 2>&1 | Out-Null }
                }
            }
            Say "  Port $port kapatilamadi. Islem buyuk ihtimalle YONETICI olarak acildi." 'Red'
            Say '  Cozum: dogrula.bat -> sag tik -> "Yonetici olarak calistir" (ya da Gorev Yoneticisi -> java.exe/node.exe sonlandir).' 'Yellow'
            return $false
        }
    }
    return $false
}

function Stop-Tree([int]$procId) {
    & taskkill /PID $procId /T /F 2>&1 | Out-Null
}

function Start-Backend {
    $log = Join-Path $Tools 'backend-log.txt'
    if (Test-Path $log) { Remove-Item $log -Force -ErrorAction SilentlyContinue }
    # Gelistirme profili: ornek veri, bilinen sifreler, Docker'daki yerel PostgreSQL (berberim_dev). Canlida KULLANILMAZ.
    $p = Start-Process -FilePath 'cmd.exe' -ArgumentList @('/c', "set SPRING_PROFILES_ACTIVE=dev&& mvnw.cmd spring-boot:run > `"$log`" 2>&1") -WorkingDirectory $Root -WindowStyle Hidden -PassThru
    $ok = $false
    for ($i = 0; $i -lt 90; $i++) {
        Start-Sleep -Seconds 2
        if ($p.HasExited) { break }
        try {
            $r = Invoke-WebRequest -Uri "$Api/api/public/businesses/usta-berber" -UseBasicParsing -TimeoutSec 3
            if ($r.StatusCode -eq 200) { $ok = $true; break }
        } catch {
            # 404 gibi bir HTTP cevabi geldiyse sunucu ayaktadir (ornek veri eksik olabilir)
            if ($_.Exception.Response) { $ok = $true; break }
        }
    }
    return @{ Proc = $p; Ok = $ok; Log = $log }
}

function Backend-Hint([string]$log) {
    $t = ''
    if (Test-Path $log) { $t = [string](Get-Content $log -Raw -Encoding UTF8) }
    if ($t -match 'Access denied for user|password authentication failed') { return 'ACCESS' }
    if ($t -match 'Communications link failure|Connection refused|Unable to obtain connection|CommunicationsException|Connection to .* refused') { return 'DB_DOWN' }
    if ($t -match 'Port 8080 was already in use|Address already in use') { return 'PORT' }
    return ''
}

$backendOk = $false
$webOk = $false

try {
    Say "Dogrulama basladi: $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')" 'White'
    Say "Backend klasoru: $Root"

    # ------------------------------------------------------------ [0] ortam
    Head '[0/5] Ortam'
    $javaV = (cmd /c 'java -version 2>&1' | Select-Object -First 1)
    Say "Java   : $javaV"
    $nodeV = (cmd /c 'node --version 2>&1' | Select-Object -First 1)
    Say "Node   : $nodeV"

    $dbUp = Port-Open 5432
    if (-not $dbUp) {
        $yerelPg = Join-Path $Tools 'veritabani-baslat.ps1'
        $pgBin = 'D:\pgsql17\bin\pg_ctl.exe'
        if ((Test-Path $yerelPg) -and (Test-Path $pgBin)) {
            Say 'PostgreSQL kapali; yerel kurulum baslatiliyor (Docker gerekmez)...' 'Yellow'
            & powershell -NoProfile -ExecutionPolicy Bypass -File $yerelPg | ForEach-Object { Say "  $_" }
            $dbUp = Port-Open 5432
        } elseif (Get-Command docker -ErrorAction SilentlyContinue) {
            Say 'PostgreSQL kapali; Docker ile baslatiliyor (docker-compose.dev.yml)...' 'Yellow'
            Push-Location $Root
            cmd /c "docker compose -f docker-compose.dev.yml up -d db 2>&1" | ForEach-Object { Say "  $_" }
            Pop-Location
            for ($i = 0; $i -lt 30; $i++) {
                Start-Sleep -Seconds 2
                if (Port-Open 5432) { $dbUp = $true; break }
            }
        } else {
            Say 'PostgreSQL baslatilamadi: ne yerel kurulum (D:\pgsql17) ne Docker bulundu.' 'Red'
        }
    }
    if ($dbUp) {
        Say 'PostgreSQL 5432 portunda: ACIK' 'Green'
        $Summary['0 PostgreSQL'] = 'acik (5432)'
    } else {
        Say 'PostgreSQL 5432 portunda KAPALI. Backend acilisi basarisiz olabilir.' 'Yellow'
        $Summary['0 PostgreSQL'] = 'KAPALI (5432)'
    }

    # ------------------------------------------------------------ [1] testler
    Head '[1/5] Testler: mvnw clean test (yaklasik 1 dakika)'
    if (-not (Free-Port 8080 @('java', 'javaw'))) {
        Say 'Port 8080 dolu oldugu icin atlandi (eski backend "clean" islemini kilitler). Once onu kapatin.' 'Red'
        $Summary['1 Testler'] = 'ATLANDI (8080 dolu)'
    } else {
        Set-Location $Root
        $testLog = Join-Path $Tools 'test-log.txt'
        cmd /c "mvnw.cmd clean test > `"$testLog`" 2>&1"
        $testExit = $LASTEXITCODE
        $sum = Select-String -Path $testLog -Pattern 'Tests run: (\d+), Failures: (\d+), Errors: (\d+)' -ErrorAction SilentlyContinue | Select-Object -Last 1
        $run = 0
        $bad = -1
        if ($sum) {
            $m = $sum.Matches[0]
            $run = [int]$m.Groups[1].Value
            $bad = [int]$m.Groups[2].Value + [int]$m.Groups[3].Value
        }
        if ($testExit -eq 0 -and $bad -eq 0) {
            Say "Testler GECTI: $run test, 0 hata" 'Green'
            $Summary['1 Testler'] = "GECTI ($run test)"
            # Test kapsami (JaCoCo): satir yuzdesi + en cok denenmeyen 15 sinif -> tools\kapsam.txt
            $csv = Join-Path $Root 'target\site\jacoco\jacoco.csv'
            if (Test-Path $csv) {
                $rows = @(Import-Csv $csv)
                $lm = ($rows | Measure-Object -Property LINE_MISSED -Sum).Sum
                $lc = ($rows | Measure-Object -Property LINE_COVERED -Sum).Sum
                $bm = ($rows | Measure-Object -Property BRANCH_MISSED -Sum).Sum
                $bc = ($rows | Measure-Object -Property BRANCH_COVERED -Sum).Sum
                $lp = if (($lm + $lc) -gt 0) { [math]::Round(100 * $lc / ($lm + $lc), 1) } else { 0 }
                $bp = if (($bm + $bc) -gt 0) { [math]::Round(100 * $bc / ($bm + $bc), 1) } else { 0 }
                Say "Kapsam: satir %$lp, dal %$bp (ayrinti: tools\kapsam.txt, target\site\jacoco\index.html)" 'Green'
                $Summary['1 Testler'] = "GECTI ($run test, satir kapsami %$lp)"
                $out = @("Kapsam: satir %$lp ($lc/$($lm + $lc)), dal %$bp ($bc/$($bm + $bc))", '', 'En cok denenmeyen siniflar (denenmeyen satir / toplam):')
                $rows | Sort-Object { [int]$_.LINE_MISSED } -Descending | Select-Object -First 15 | ForEach-Object {
                    $out += ('  {0,4} / {1,-4} {2}.{3}' -f $_.LINE_MISSED, ([int]$_.LINE_MISSED + [int]$_.LINE_COVERED), $_.PACKAGE.Split('.')[-1], $_.CLASS)
                }
                $out | Set-Content -Path (Join-Path $Tools 'kapsam.txt') -Encoding UTF8
            } else {
                Say 'Kapsam raporu bulunamadi (target\site\jacoco\jacoco.csv)' 'Yellow'
            }
        } else {
            Say "Testler BASARISIZ (cikis kodu $testExit, hatali: $bad)" 'Red'
            $Summary['1 Testler'] = 'BASARISIZ'
            $errs = @(Select-String -Path $testLog -Pattern '\[ERROR\]' -ErrorAction SilentlyContinue | Select-Object -First 50 | ForEach-Object { $_.Line })
            Add-Block 'test hatalari ([ERROR] satirlari)' $errs
            Add-Block 'test-log son 40 satir' (Tail-File $testLog 40)
        }
    }

    # ------------------------------------------------------------ [2] backend
    Head '[2/5] Backend: PostgreSQL ile aciliyor (yaklasik 30 sn)'
    if (-not (Free-Port 8080 @('java', 'javaw'))) {
        Say 'Port 8080 dolu, backend baslatilamadi.' 'Red'
        $Summary['2 Backend'] = 'BASLATILAMADI (8080 dolu)'
    } else {
        Set-Location $Root
        $be = Start-Backend
        if (-not $be.Ok) {
            $hint = Backend-Hint $be.Log
            Stop-Tree $be.Proc.Id
            if ($hint -eq 'ACCESS') {
                Say 'PostgreSQL sifresi yanlis gorunuyor (db kullanicisi / DB_PASSWORD).' 'Yellow'
                $pw = Read-Host 'PostgreSQL sifresi (yazarken gorunur, sadece bu pencere icin kullanilir)'
                $env:DB_PASSWORD = $pw
                $be = Start-Backend
            }
        }
        if ($be.Ok) {
            $Started.Add($be.Proc.Id)
            $backendOk = $true
            Say "Backend ACILDI: $Api" 'Green'
            $Summary['2 Backend'] = 'acildi (PostgreSQL ile)'
        } else {
            $hint = Backend-Hint $be.Log
            Stop-Tree $be.Proc.Id
            Say 'Backend ACILAMADI.' 'Red'
            if ($hint -eq 'ACCESS') { Say '  Neden: PostgreSQL kullanici adi/sifresi hatali (DB_USERNAME/DB_PASSWORD).' 'Yellow' }
            if ($hint -eq 'DB_DOWN') { Say '  Neden: PostgreSQL''e baglanilamiyor; 5432 portu acik mi? (docker compose -f docker-compose.dev.yml up -d db)' 'Yellow' }
            if ($hint -eq 'PORT') { Say '  Neden: 8080 portu dolu.' 'Yellow' }
            Add-Block 'backend-log son 70 satir' (Tail-File $be.Log 70)
            $Summary['2 Backend'] = "ACILAMADI $hint"
        }
    }

    # ------------------------------------------------------------ [3] duman testi
    Head '[3/5] Duman testi: 31 adim, gercek PostgreSQL uzerinde'
    if (-not $backendOk) {
        Say 'Backend acik olmadigi icin atlandi.' 'Yellow'
        $Summary['3 Duman testi'] = 'ATLANDI'
    } elseif (-not (Get-Command node -ErrorAction SilentlyContinue)) {
        Say 'Node.js bulunamadi, duman testi atlandi.' 'Yellow'
        $Summary['3 Duman testi'] = 'ATLANDI (node yok)'
    } else {
        Set-Location $Root
        $smokeLog = Join-Path $Tools 'smoke-log.txt'
        cmd /c "node tools\smoke.mjs > `"$smokeLog`" 2>&1"
        $smokeExit = $LASTEXITCODE
        $lines = @(Get-Content $smokeLog -Encoding UTF8)
        foreach ($l in $lines) { Write-Host $l }
        Add-Block 'duman testi ciktisi' $lines
        $okN = @($lines | Where-Object { $_.Contains($CHECK) }).Count
        $badN = @($lines | Where-Object { $_.Contains($CROSS) }).Count
        if ($smokeExit -eq 0) {
            Say "Duman testi GECTI: $okN adim" 'Green'
            $Summary['3 Duman testi'] = "GECTI ($okN adim)"
        } else {
            Say "Duman testi BASARISIZ: $okN gecti, $badN basarisiz" 'Red'
            $Summary['3 Duman testi'] = "BASARISIZ ($okN gecti, $badN basarisiz)"
        }
    }

    # ------------------------------------------------------------ [4] PWA
    Head '[4/5] PWA (React) gelistirme sunucusu + CORS'
    if (-not (Test-Path $WebDir)) {
        Say "PWA klasoru bulunamadi: $WebDir" 'Yellow'
        $Summary['4 PWA'] = 'ATLANDI (klasor yok)'
    } elseif (-not (Free-Port 5173 @('node'))) {
        Say 'Port 5173 dolu, PWA baslatilamadi.' 'Red'
        $Summary['4 PWA'] = 'BASLATILAMADI (5173 dolu)'
    } else {
        $webLog = Join-Path $Tools 'web-log.txt'
        if (-not (Test-Path (Join-Path $WebDir 'node_modules'))) {
            Say 'npm install calisiyor (ilk kez)...'
            cmd /c "cd /d `"$WebDir`" && npm install > `"$webLog`" 2>&1"
        }
        $wp = Start-Process -FilePath 'cmd.exe' -ArgumentList @('/c', "npm run dev -- --port 5173 --strictPort > `"$webLog`" 2>&1") -WorkingDirectory $WebDir -WindowStyle Hidden -PassThru
        $Started.Add($wp.Id)
        for ($i = 0; $i -lt 30; $i++) {
            Start-Sleep -Seconds 2
            if ($wp.HasExited) { break }
            try {
                $r = Invoke-WebRequest -Uri "$Web/b/usta-berber" -UseBasicParsing -TimeoutSec 3
                if ($r.StatusCode -eq 200) { $webOk = $true; break }
            } catch { }
        }
        if ($webOk) {
            Say "PWA ACILDI: $Web" 'Green'
        } else {
            Say 'PWA acilamadi.' 'Red'
            Add-Block 'web-log son 40 satir' (Tail-File $webLog 40)
        }

        # Tarayicinin yapacagi CORS on-kontrolu (PWA 5173 -> backend 8080)
        if ($backendOk) {
            try {
                $h = @{ 'Origin' = $Web; 'Access-Control-Request-Method' = 'POST'; 'Access-Control-Request-Headers' = 'content-type' }
                $pre = Invoke-WebRequest -Uri "$Api/api/public/businesses/usta-berber/appointments" -Method Options -Headers $h -UseBasicParsing -TimeoutSec 5
                $allow = [string]$pre.Headers['Access-Control-Allow-Origin']
                if ($allow -eq $Web) {
                    Say "CORS tamam: backend $Web kaynagina izin veriyor" 'Green'
                    $corsOk = $true
                } else {
                    Say "CORS SORUNLU: Access-Control-Allow-Origin = '$allow'" 'Red'
                    $corsOk = $false
                }
            } catch {
                Say "CORS kontrolu hata verdi: $($_.Exception.Message)" 'Red'
                $corsOk = $false
            }
        } else {
            $corsOk = $false
        }
        if ($webOk -and $corsOk) { $Summary['4 PWA'] = 'acildi + CORS tamam' }
        elseif ($webOk) { $Summary['4 PWA'] = 'acildi, CORS SORUNLU/KONTROL EDILEMEDI' }
        else { $Summary['4 PWA'] = 'ACILAMADI' }
    }

    # ------------------------------------------------------------ [5] ozet
    Head '[5/5] OZET'
    foreach ($k in $Summary.Keys) {
        $v = [string]$Summary[$k]
        $color = 'Green'
        if ($v -match 'BASARISIZ|ACILAMADI|KAPALI|BASLATILAMADI|SORUNLU') { $color = 'Red' }
        elseif ($v -match 'ATLANDI') { $color = 'Yellow' }
        Say ("  {0,-16} {1}" -f $k, $v) $color
    }

    $lanUrl = $null
    if ($backendOk -and $webOk) {
        try {
            $cfg = Get-NetIPConfiguration -ErrorAction Stop | Where-Object { $_.IPv4DefaultGateway -and $_.NetAdapter.Status -eq 'Up' } | Select-Object -First 1
            if ($cfg) { $lanUrl = 'http://' + [string]$cfg.IPv4Address[0].IPAddress + ':5173/' }
        } catch { }
        if ($lanUrl) { Say "Telefon (ayni Wi-Fi) adresi: $lanUrl" 'White' }
    }

    [IO.File]::WriteAllLines($ReportPath, $Rep.ToArray(), (New-Object System.Text.UTF8Encoding($true)))
    Write-Host ''
    Write-Host "Rapor yazildi: $ReportPath" -ForegroundColor White
    Write-Host "Claude'a 'bitti' yazin, raporu kendisi okuyacak." -ForegroundColor White

    if ($backendOk -and $webOk) {
        Start-Process "$Web/"
        Write-Host ''
        Write-Host 'Tarayicida PWA acildi. Bir randevu istegi gonderin, sonra BASKA bir pencerede:' -ForegroundColor White
        Write-Host '    cd D:\berber-randevu-sistemi-BACKEND' -ForegroundColor Gray
        Write-Host '    node tools\panel.mjs liste' -ForegroundColor Gray
        Write-Host '    node tools\panel.mjs onayla <id> 60' -ForegroundColor Gray
        Write-Host 'Durum sayfasi en gec 30 saniyede "Randevun onaylandi" olur.' -ForegroundColor White
        if ($lanUrl) {
            Write-Host ''
            Write-Host 'Telefondan denemek icin (ayni Wi-Fi):' -ForegroundColor White
            Write-Host "    $lanUrl" -ForegroundColor Yellow
            Write-Host 'Acilmazsa Windows Guvenlik Duvari engelliyordur: tools\telefon-izni.bat dosyasina cift tiklayin.' -ForegroundColor Gray
        }
    }
    Write-Host ''
    Read-Host 'Sunuculari kapatmak ve cikmak icin Enter'
}
finally {
    foreach ($procId in $Started) { Stop-Tree $procId }
    foreach ($port in 8080, 5173) {
        $c = Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($c) {
            $pr = Get-Process -Id $c.OwningProcess -ErrorAction SilentlyContinue
            if ($pr -and @('java', 'javaw', 'node') -contains $pr.ProcessName) {
                Stop-Process -Id $c.OwningProcess -Force -ErrorAction SilentlyContinue
            }
        }
    }
}
