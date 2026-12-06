# Zintonia (SoftmastersCol)
Reproductor de listas M3U para TV. La app sale VACIA: el usuario agrega su propia lista.
Diferencial: busqueda tolerante (sin tildes, con errores, cualquier orden; nombre/grupo/numero).

## Estructura
- index.html, appinfo.json, css/, js/, fonts/, img/, icon80.png, icon130.png  -> la app
- js/lib.js (M3U + busqueda), nav.js (control remoto), views.js (pantallas), live.js (TV en vivo), player.js, main.js

## Diseño (0.4.0)
- Menú lateral flotante solo con íconos (Buscar, Inicio, TV en vivo, Favoritos, Mis listas); el nombre aparece al enfocar.
- Barra superior con la lista activa, la hora y la fecha.
- Inicio: banner con el último canal visto y filas "Continuar viendo", "Canales favoritos" y "Grupos".
- TV en vivo: grupos | canales | vista previa. Al moverse por la lista, el canal se ve en el recuadro;
  OK lo pasa a pantalla completa sin recargar y Atrás vuelve al recuadro.
- Colores de marca: fondo #0C0A1A, morado #7C3AED, foco verde lima #A3E635. Fuente Inter.
- herramientas/ -> .bat para empaquetar, instalar en el TV y probar en el PC
- tests/test-lib.js -> `node tests/test-lib.js`
- pruebas/lista-prueba.m3u -> lista de ejemplo (NO va dentro de la app)

## Regla importante
Codigo ES5 (sin let/const/flechas/fetch): el navegador de webOS 3 es antiguo.

## Instalar en el TV LG
1. TV: app "Developer Mode" -> ON, Key Server ON, anotar IP.
2. PC: `npm install -g @webos-tools/cli` (una vez).
3. Doble clic en herramientas\instalar_en_tv.bat.

## Android TV / Fire TV / Onn: app nativa en Kotlin (android-app/) — desde 1.0.0
- App nativa con Jetpack Compose y Media3/ExoPlayer: el mismo diseño y las mismas funciones de la versión web,
  pero más rápida (sin WebView) y con un solo reproductor para la vista previa y la pantalla completa.
- `herramientas\android_compilar.bat` corre las pruebas y genera `dist\Zintonia-android.apk` (necesita Android Studio
  abierto una vez para que instale Java y el SDK). `herramientas\android_instalar.bat` lo instala por red.
- Mismo applicationId (`com.softmasterscol.zintonia`) y misma firma (`android-tv/firma/debug.keystore`):
  instala encima de la versión web sin desinstalar. versionCode = minutos desde 1970 (siempre sube); versionName en
  `android-app/app/build.gradle.kts` (`zVersion`).
- Datos del usuario: al abrir por primera vez, `data/WebMigration.kt` lee lo que guardó la versión web
  (listas, canales, favoritos, recientes, formato) y lo pasa a la app nativa. Se hace una sola vez.
- Listas precargadas (iptv-org, canales abiertos): "Español (prueba)" en equipos nuevos y "Colombia"
  (`countries/co.m3u`, canales nacionales) en todos los equipos. Cada una se agrega una sola vez: si el usuario la quita, no vuelve.
- Código:
  - `data/` M3U (`M3u.kt`, con `#EXTVLCOPT` y `|User-Agent=` estilo Kodi), búsqueda tolerante (`Search.kt`),
    listas/favoritos/recientes guardados en el equipo (`Repo.kt`), textos (`Text.kt`).
  - `player/ZPlayer.kt`: ExoPlayer con TS y HLS, decodificador por hardware con respaldo por software,
    reconexión automática, vigilancia de imagen congelada (posición y cuadros decodificados) y de carga eterna.
    Sin filtros de video por GPU (el filtro anti-rayas de la versión web era la causa más probable de los canales congelados).
  - `ui/` pantallas en Compose. Todo se diseña a 1280 x 720 y se escala a la pantalla.
- Control remoto en pantalla completa: ▲▼ o CH+/CH- = cambiar canal, OK o ▶ = lista de canales (o reintentar si falló),
  ◀ = formato (original, llenar, estirar), números = ir al canal, amarillo = favorito, Atrás = volver a la vista previa o salir.
- Pruebas: `cd android-app && gradlew :app:testReleaseUnitTest` (las mismas de `tests/test-lib.js`).
  Capturas de todas las pantallas sin TV: `gradlew :app:testDebugUnitTest -Pcapturas` (quedan en `android-app/capturas/`).
- La carpeta `android-tv/` (Capacitor) queda solo como referencia; ya no se publica.

## Descarga del APK Android (Downloader)

- Código de Downloader: **2557242** (aftv.news/2557242)
- Apunta a: https://github.com/softmasterscol/zintonia/releases/download/apk-latest/Zintonia-android.apk
- El enlace es fijo: cada push a `main` corre las pruebas, recompila la app nativa y reemplaza el APK.
