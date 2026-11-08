@echo off
rem PostgreSQL i Windows servisi olarak kaydeder. YONETICI olarak calistirin.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0veritabani-servis-kur.ps1" %*
