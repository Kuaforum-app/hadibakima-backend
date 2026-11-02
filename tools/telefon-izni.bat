@echo off
rem 5173 portuna Guvenlik Duvari izni ekler (yonetici onayi ister).
powershell -NoProfile -ExecutionPolicy Bypass -Command "Start-Process powershell -Verb RunAs -ArgumentList '-NoProfile -ExecutionPolicy Bypass -File %~dp0telefon-izni.ps1'"
