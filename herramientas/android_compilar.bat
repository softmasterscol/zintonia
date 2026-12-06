@echo off
chcp 65001 >nul
REM Zintonia - genera el APK de la app nativa (Kotlin) para Android TV / Fire TV / Onn
cd /d "%~dp0..\android-app"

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

REM Le dice a Gradle donde esta el SDK
set "SDKP=%ANDROID_HOME:\=/%"
> local.properties echo sdk.dir=%SDKP%

echo [..] Compilando el APK ^(la primera vez baja cosas y tarda varios minutos^)...
call "%CD%\gradlew.bat" :app:testReleaseUnitTest :app:assembleRelease
if errorlevel 1 ( echo [ERROR] Fallo la compilacion. Mandame foto de este mensaje. & pause & exit /b 1 )

if not exist "..\dist" mkdir "..\dist"
copy /y "app\build\outputs\apk\release\app-release.apk" "..\dist\Zintonia-android.apk" >nul
echo.
echo LISTO: Zintonia\dist\Zintonia-android.apk
echo Pasalo al TV box con USB o instalalo con android_instalar.bat
pause
