@echo off
chcp 65001 >nul
REM Zintonia - genera el instalador .ipk para LG webOS
cd /d "%~dp0.."
where ares-package >nul 2>nul
if errorlevel 1 (
  echo No se encontro ares-package. Instala el CLI con: npm install -g @webos-tools/cli
  pause & exit /b 1
)
if not exist dist mkdir dist
ares-package . -o dist --no-minify -e "pruebas" -e "herramientas" -e "tests" -e "android-tv" -e "dist" -e "README.md" -e "softmasters.project.json"
echo.
echo Listo. El instalador esta en la carpeta dist\
pause
