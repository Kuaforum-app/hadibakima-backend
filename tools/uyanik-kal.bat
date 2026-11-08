@echo off
chcp 65001 >nul
rem Onceki uyanik-kal penceresini kapat (varsa), sonra yenisini baslat.
taskkill /FI "WINDOWTITLE eq Uyanik kal*" /F >nul 2>&1
title Uyanik kal - KAPATMA
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0uyanik-kal.ps1"
