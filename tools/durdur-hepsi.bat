@echo off
chcp 65001 >nul
rem Backend, PWA ve Metro yu durdurur. PostgreSQL servisi calismaya devam eder.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0calistir-hepsi.ps1" -Durdur
