@echo off
chcp 65001 >nul
REM Zintonia - instala por red (ADB) en TV box / Fire Stick / Onn.
REM Desde 1.5.0 usa la ultima version publicada en GitHub: no necesita Android Studio ni compilar.
REM (El boton "Android: instalar por red" del Command Center llama a este archivo.)
call "%~dp0android_instalar_ultima.bat" %*
