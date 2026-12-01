@echo off
chcp 65001 >nul
REM Zintonia - instala el APK por red en TV box / Fire Stick / Onn (con depuracion ADB activada)
cd /d "%~dp0.."
if not exist dist\Zintonia-android.apk ( echo [ERROR] Primero ejecuta android_compilar.bat & pause & exit /b 1 )
set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
if not exist "%ADB%" ( echo [ERROR] No encuentro adb. En Android Studio instala "Android SDK Platform-Tools". & pause & exit /b 1 )
echo En el equipo: Ajustes - Opciones de desarrollador - Depuracion ADB / ADB por red = ON
set /p DEVIP=IP del equipo Android: 
"%ADB%" connect %DEVIP%:5555
echo Si el equipo muestra "Permitir depuracion USB", acepta y marca "Siempre".
pause
"%ADB%" -s %DEVIP%:5555 install -r dist\Zintonia-android.apk
if errorlevel 1 ( echo [ERROR] Fallo la instalacion. & pause & exit /b 1 )
"%ADB%" -s %DEVIP%:5555 shell monkey -p com.softmasterscol.zintonia -c android.intent.category.LEANBACK_LAUNCHER 1 >nul 2>nul
echo Listo. Zintonia deberia abrirse en el equipo.
pause
