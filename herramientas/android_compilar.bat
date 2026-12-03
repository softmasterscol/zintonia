@echo off
chcp 65001 >nul
REM Zintonia - genera el APK para Android TV / Fire TV / Onn
cd /d "%~dp0..\android-tv"
where node >nul 2>nul
if errorlevel 1 ( echo [ERROR] Falta Node.js. Instalalo desde nodejs.org y vuelve a abrir. & pause & exit /b 1 )

REM Java 21: primero el de la carpeta Android del usuario, si no el que trae Android Studio
if not defined JAVA_HOME (
  if exist "%LOCALAPPDATA%\Android\jdk-21\bin\java.exe" set "JAVA_HOME=%LOCALAPPDATA%\Android\jdk-21"
)
if not defined JAVA_HOME (
  if exist "%ProgramFiles%\Android\Android Studio\jbr\bin\java.exe" set "JAVA_HOME=%ProgramFiles%\Android\Android Studio\jbr"
)
if not defined JAVA_HOME ( echo [ERROR] No encuentro Java. Instala Android Studio ^(developer.android.com/studio^) y abrelo una vez. & pause & exit /b 1 )

REM Java falla si su carpeta temporal tiene espacios (ej. "Inge Geo"): usamos una sin espacios
if not defined JAVA_TOOL_OPTIONS set "JAVA_TOOL_OPTIONS=-Djdk.net.unixdomain.tmpdir=%PUBLIC%"

REM SDK de Android
if not defined ANDROID_HOME (
  if exist "%LOCALAPPDATA%\Android\Sdk" set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
)
if not defined ANDROID_HOME ( echo [ERROR] No encuentro el SDK de Android. Abre Android Studio una vez y deja que termine de instalar. & pause & exit /b 1 )

echo [..] Preparando el proyecto...
call node preparar.js
if errorlevel 1 ( pause & exit /b 1 )

REM Le dice a Gradle donde esta el SDK
set "SDKP=%ANDROID_HOME:\=/%"
> android\local.properties echo sdk.dir=%SDKP%

echo [..] Compilando el APK ^(la primera vez baja cosas y tarda varios minutos^)...
cd android
call "%CD%\gradlew.bat" assembleDebug
if errorlevel 1 ( echo [ERROR] Fallo la compilacion. Mandame foto de este mensaje. & pause & exit /b 1 )
cd ..

if not exist "..\dist" mkdir "..\dist"
copy /y "android\app\build\outputs\apk\debug\app-debug.apk" "..\dist\Zintonia-android.apk" >nul
echo.
echo LISTO: Zintonia\dist\Zintonia-android.apk
echo Pasalo al TV box con USB o instalalo con android_instalar.bat
pause
