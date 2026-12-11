@echo off
chcp 65001 >nul
setlocal
REM Zintonia - descarga la ultima version publicada e instala por ADB (red) en un TV box.
REM No necesita Android Studio: si no hay adb, lo descarga de Google.
REM Uso: doble clic, o  android_instalar_ultima.bat 192.168.1.155
REM Desde el Command Center:  android_instalar_ultima.bat 192.168.1.155 auto  (no pregunta nada ni espera teclas)

set "IP=%~1"
set "AUTO=%~2"
if "%IP%"=="" if /i not "%AUTO%"=="auto" set /p IP=IP del TV box [Enter = 192.168.1.155]: 
if "%IP%"=="" set "IP=192.168.1.155"
set "PAUSA=pause"
if /i "%AUTO%"=="auto" set "PAUSA=rem"
set "DEV=%IP%:5555"
set "WORK=%LOCALAPPDATA%\Zintonia"
if not exist "%WORK%" mkdir "%WORK%"

REM 1) adb: el de Android Studio si existe; si no, el de Google (se descarga una vez).
set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
if not exist "%ADB%" set "ADB=%WORK%\platform-tools\adb.exe"
if not exist "%ADB%" (
  echo Descargando adb de Google...
  curl -L --fail -o "%WORK%\platform-tools.zip" https://dl.google.com/android/repository/platform-tools-latest-windows.zip || goto :error_descarga
  tar -xf "%WORK%\platform-tools.zip" -C "%WORK%" || goto :error_descarga
)

REM 2) La ultima version publicada de Zintonia.
echo Descargando la ultima version de Zintonia...
curl -L --fail -o "%WORK%\Zintonia-android.apk" https://github.com/softmasterscol/zintonia/releases/download/apk-latest/Zintonia-android.apk || goto :error_descarga

REM 3) Conectar al TV box.
echo.
echo En el TV box debe estar activada la Depuracion ADB (Opciones de desarrollador).
"%ADB%" disconnect %DEV% >nul 2>nul
"%ADB%" connect %DEV%
echo.
echo Si en el TV aparece "Permitir depuracion", elige PERMITIR y marca "Siempre".
echo Esperando el permiso (hasta 90 segundos)...
set /a TRIES=0
:esperar
"%ADB%" -s %DEV% get-state 2>nul | find "device" >nul
if not errorlevel 1 goto :conectado
set /a TRIES+=1
if %TRIES% geq 45 goto :sin_conexion
ping -n 3 127.0.0.1 >nul
"%ADB%" connect %DEV% >nul 2>nul
goto :esperar

:sin_conexion
(
  echo.
  echo [ERROR] No hay conexion con %DEV%.
  echo  - Revisa que el TV box y este PC esten en la misma red y que la IP sea la correcta.
  echo  - Revisa que la Depuracion ADB este activada y que aceptaste el permiso en el TV.
  "%ADB%" devices
  %PAUSA%
  exit /b 1
)

:conectado
echo Conectado con %DEV%.

REM 4) Instalar encima (conserva listas y favoritos) y abrir.
echo Instalando... (puede tardar un minuto)
"%ADB%" -s %DEV% install -r "%WORK%\Zintonia-android.apk" > "%WORK%\instalar.log" 2>&1
type "%WORK%\instalar.log"
find "Success" "%WORK%\instalar.log" >nul
if errorlevel 1 (
  find "INSTALL_FAILED_UPDATE_INCOMPATIBLE" "%WORK%\instalar.log" >nul
  if not errorlevel 1 (
    echo.
    echo [ERROR] La Zintonia instalada en ese equipo tiene otra firma y no se puede actualizar encima.
    echo Hay que desinstalarla primero ^(se pierden sus listas y favoritos^):
    echo   "%ADB%" -s %DEV% uninstall com.softmasterscol.zintonia
    echo y luego volver a ejecutar este archivo.
  ) else (
    echo.
    echo [ERROR] Fallo la instalacion. Copia el mensaje de arriba y mandaselo a Claude.
  )
  %PAUSA%
  exit /b 1
)
"%ADB%" -s %DEV% shell monkey -p com.softmasterscol.zintonia -c android.intent.category.LEANBACK_LAUNCHER 1 >nul 2>nul
for /f "tokens=2 delims==" %%v in ('call "%ADB%" -s %DEV% shell dumpsys package com.softmasterscol.zintonia ^| find "versionName"') do echo Version instalada: %%v
echo.
echo Listo. Zintonia deberia abrirse en el TV.
%PAUSA%
exit /b 0

:error_descarga
echo.
echo [ERROR] No se pudo descargar. Revisa el internet de este PC.
%PAUSA%
exit /b 1
