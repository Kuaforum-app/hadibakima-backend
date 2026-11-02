@echo off
rem Eski projelerden kalan kullanilmayan dosyalari siler (once sorar).
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0temizle.ps1"
