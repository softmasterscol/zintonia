@echo off
chcp 65001 >nul
REM Zintonia - instala y abre la app en tu LG (Modo Desarrollador activo)
cd /d "%~dp0.."
echo ANTES: en el TV, app Developer Mode con "Dev Mode Status" ON y "Key Server" ON.
echo        Anota la IP y la Passphrase que muestra en ESE momento (cambian al reiniciar).
echo.
set /p TVIP=IP del TV: 
where ares-setup-device >nul 2>nul
if errorlevel 1 (
  echo No se encontro el CLI de webOS. Instala con: npm install -g @webos-tools/cli
  pause & exit /b 1
)
call ares-setup-device -r tvlg >nul 2>nul
call ares-setup-device -a tvlg -i "host=%TVIP%" -i "port=9922" -i "username=prisoner"
REM Borra la llave vieja para obtener una nueva
del /q "%USERPROFILE%\.ssh\tvlg_webos*" >nul 2>nul
echo.
echo Ahora escribe la Passphrase que muestra la app Modo Desarrollador del TV.
call ares-novacom -d tvlg --getkey
if not exist "%USERPROFILE%\.ssh\tvlg_webos" (
  echo.
  echo [ERROR] No se pudo obtener la llave. En el TV pon Key Server en OFF y otra vez en ON (se apaga solo) y vuelve a intentar.
  pause & exit /b 1
)
if not exist dist mkdir dist
call ares-package . -o dist -e "pruebas" -e "herramientas" -e "tests" -e "android-tv" -e "dist" -e "README.md" -e "softmasters.project.json"
if errorlevel 1 ( echo [ERROR] No se pudo empaquetar. & pause & exit /b 1 )
for %%f in (dist\com.softmasterscol.zintonia_*.ipk) do set IPK=%%f
call ares-install -d tvlg "%IPK%"
if errorlevel 1 ( echo [ERROR] Fallo la instalacion. & pause & exit /b 1 )
call ares-launch -d tvlg com.softmasterscol.zintonia
echo.
echo Listo. Recuerda pulsar "Extender" en Modo Desarrollador cada cierto tiempo.
pause
