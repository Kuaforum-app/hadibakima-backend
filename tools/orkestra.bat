@echo off
chcp 65001 >nul
rem Orkestra: DeepSeek + GLM iscileri.
rem Cift tik: ilk sefer kurulum, sonra bekleyen gorevleri calistirir.
rem Elle: orkestra kur ^| orkestra calistir ^| orkestra durum
node "%~dp0orkestra\orkestra.mjs" %*
if "%~1"=="" pause
