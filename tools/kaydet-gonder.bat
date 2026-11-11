@echo off
chcp 65001 >nul
rem Degisiklikleri git'e kaydeder (commit) ve GitHub'a gonderir (push).
rem Cift tikla. Bitince pencere acik kalir, sonucu okuyabilirsin.
cd /d "%~dp0.."

echo.
echo === 1/3 Degisiklikler ekleniyor ===
git add src/ pom.xml .gitignore API.md tools/dogrula.ps1 tools/dogrula.bat tools/kaydet-gonder.bat tools/calistir-hepsi.bat tools/calistir-hepsi.ps1 tools/durdur-hepsi.bat tools/orkestra-nobetci.bat tools/orkestra/
git add -u tools/ deploy/
if errorlevel 1 goto hata

echo.
echo === 2/3 Kaydediliyor (commit) ===
git commit -m "Mantik denetimi M1 M3 M4 M5 M6 M7 M9: ayrilan calisan, randevu kilidi, sifre degisince oturum kapatma, IP bazli giris kilidi, calisan saati isletme saati icinde, 210 test, duman 31 adim"
if errorlevel 1 goto hata

echo.
echo === 3/3 GitHub'a gonderiliyor (push) ===
git push
if errorlevel 1 goto hata

echo.
echo ==========================================
echo   TAMAM: kaydedildi ve GitHub'a gonderildi
echo ==========================================
pause
exit /b 0

:hata
echo.
echo !!! Bir adimda hata oldu. Bu pencerenin ekran goruntusunu Claude'a at.
pause
exit /b 1
