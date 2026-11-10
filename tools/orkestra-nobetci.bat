@echo off
chcp 65001 >nul
title Orkestra nobetcisi
rem Acik kaldigi surece yeni gorevleri kendiliginden calistirir. Bir kez ac, pencereyi kucult.
node "%~dp0orkestra\orkestra.mjs" izle
pause
