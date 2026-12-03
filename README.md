# Zintonia (SoftmastersCol)
Reproductor de listas M3U para TV. La app sale VACIA: el usuario agrega su propia lista.
Diferencial: busqueda tolerante (sin tildes, con errores, cualquier orden; nombre/grupo/numero).

## Estructura
- index.html, appinfo.json, css/, js/, fonts/, img/, icon80.png, icon130.png  -> la app
- js/lib.js (M3U + busqueda), nav.js (control remoto), views.js (pantallas), player.js, main.js
- herramientas/ -> .bat para empaquetar, instalar en el TV y probar en el PC
- tests/test-lib.js -> `node tests/test-lib.js`
- pruebas/lista-prueba.m3u -> lista de ejemplo (NO va dentro de la app)

## Regla importante
Codigo ES5 (sin let/const/flechas/fetch): el navegador de webOS 3 es antiguo.

## Instalar en el TV LG
1. TV: app "Developer Mode" -> ON, Key Server ON, anotar IP.
2. PC: `npm install -g @webos-tools/cli` (una vez).
3. Doble clic en herramientas\instalar_en_tv.bat.

## Android TV / Fire TV / Onn (android-tv/)
- Mismo codigo web envuelto con Capacitor. `herramientas\android_compilar.bat` genera `dist\Zintonia-android.apk`.
- Requiere: Node.js y Android Studio (abrirlo una vez para que instale el SDK).
- `herramientas\android_instalar.bat` lo instala por red (depuracion ADB activada en el equipo) o copia el APK por USB.
- android-tv/android y android-tv/www se regeneran solos: no editar a mano. Cambios de TV en android-tv/overrides.
- Minimo Android 7 (API 24).
- Reproductor: en Android/Fire TV usa el reproductor nativo `android-tv/overrides/java/ZPlayerPlugin.java`
  (ExoPlayer/Media3, como TiviMate): abre TS y HLS, decodificador por hardware con respaldo por software,
  reconexion automatica (se cae, se congela o se queda cargando), pantalla siempre encendida y
  filtro anti-rayas para canales entrelazados de baja calidad (`DeinterlaceEffect.java`).
  `preparar.js` lo copia y agrega Media3 al proyecto. En LG se usa `<video>` con la misma reconexion (js/player.js).
- La lista M3U puede traer `#EXTVLCOPT:http-user-agent=`, `#EXTVLCOPT:http-referrer=` o `|User-Agent=...` al final del enlace (estilo Kodi).
- Control remoto en el reproductor: numeros = ir al canal, OK = lista (o reintentar si fallo), Atras = cerrar lista o salir. La lista se cierra sola a los 8 s.
- Firma: siempre `android-tv/firma/debug.keystore` (en GitHub y en el PC), para que los equipos actualicen encima sin desinstalar.
- versionCode = minutos desde 1970 (siempre sube); versionName = `android-tv/package.json`.
- `android-tv/seed/seed.js` precarga una lista publica de prueba en equipos nuevos.

## Descarga del APK Android (Downloader)

- Código de Downloader: **2557242** (aftv.news/2557242)
- Apunta a: https://github.com/softmasterscol/zintonia/releases/download/apk-latest/Zintonia-android.apk
- El enlace es fijo: cada push a `main` recompila y reemplaza el APK.
