@echo off
chcp 65001 >nul
rem Yerel PostgreSQL'i baslatir (Docker gerekmez). Durdurmak icin: veritabani-baslat.bat durdur
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0veritabani-baslat.ps1" %1
if "%~1"=="" pause
